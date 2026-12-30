package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.EmploymentStatus;
import com.example.evergreenschool.domain.FixedRole;
import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.entity.User;
import com.example.evergreenschool.exception.DatabaseErrors;
import com.example.evergreenschool.repository.ModuleRepository;
import com.example.evergreenschool.repository.SchoolRepository;
import com.example.evergreenschool.repository.UserRepository;
import com.example.evergreenschool.repository.UserRoleMappingRepository;
import com.example.evergreenschool.repository.projection.AssignableRoleProjection;
import com.example.evergreenschool.repository.projection.ManagerCheckProjection;
import com.example.evergreenschool.repository.projection.UserProfileProjection;
import com.example.evergreenschool.repository.projection.UserRoleProjection;
import com.example.evergreenschool.repository.projection.UsernameOwnerProjection;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.PasswordAttemptLimiter;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.RefreshTokenService;
import com.example.evergreenschool.service.UserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Users of a school. The caller's school always comes from the login. The IT
 * admin has no school and may work in every school.
 */
@Slf4j
@Service
public class UserServiceImpl implements UserService {

    // SQL does not allow an empty IN list, and no role or user has ID 0
    private static final Long NO_ID = 0L;

    private final UserRepository userRepository;
    private final UserRoleMappingRepository userRoleRepository;
    private final SchoolRepository schoolRepository;
    private final ModuleRepository moduleRepository;
    private final RefreshTokenService refreshTokenService;
    private final SchoolAccessGuard schoolAccessGuard;
    private final PasswordEncoder passwordEncoder;
    private final PasswordAttemptLimiter attemptLimiter;
    private final TransactionTemplate transactionTemplate;
    private final JsonMapper jsonMapper;

    public UserServiceImpl(
            UserRepository userRepository,
            UserRoleMappingRepository userRoleRepository,
            SchoolRepository schoolRepository,
            ModuleRepository moduleRepository,
            RefreshTokenService refreshTokenService,
            SchoolAccessGuard schoolAccessGuard,
            PasswordEncoder passwordEncoder,
            PasswordAttemptLimiter attemptLimiter,
            PlatformTransactionManager transactionManager,
            JsonMapper jsonMapper) {

        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.schoolRepository = schoolRepository;
        this.moduleRepository = moduleRepository;
        this.refreshTokenService = refreshTokenService;
        this.schoolAccessGuard = schoolAccessGuard;
        this.passwordEncoder = passwordEncoder;
        this.attemptLimiter = attemptLimiter;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.jsonMapper = jsonMapper;
    }


    // CREATE OR REACTIVATE

    // Hashing the password is slow on purpose, so it runs before the
    // transaction, without holding a database connection

    @Override
    public UserRegistrationResult createUser(
            UserRegistrationRequest request, AuthenticatedUser actor) {

        Long schoolId = selectSchool(request.schoolId(), actor);

        validatePasswordLength(request.password());

        String username = request.username().strip();

        Optional<UsernameOwnerProjection> owner =
                userRepository.findUsernameOwner(username);

        owner.ifPresent(user -> requireReusable(user, schoolId));

        String passwordHash = passwordEncoder.encode(request.password());

        try {

            UserDetailsResponse saved = transactionTemplate.execute(status ->
                    owner.isPresent()
                            ? reactivate(owner.get().getId(), schoolId, passwordHash, request, actor)
                            : insert(username, schoolId, passwordHash, request, actor)
            );

            log.info("User {}. userId={}, schoolId={}, by={}",
                    owner.isPresent() ? "reactivated" : "created",
                    saved.id(), schoolId, actor.userId());

            return new UserRegistrationResult(saved, owner.isPresent());

        } catch (DataIntegrityViolationException ex) {

            // Another request took the username meanwhile
            if (DatabaseErrors.isDuplicateEntry(ex)) {
                throw error(HttpStatus.CONFLICT, "Username already exists.");
            }

            throw ex;
        }
    }

    private UserDetailsResponse insert(
            String username, Long schoolId, String passwordHash,
            UserRegistrationRequest request, AuthenticatedUser actor) {

        User user = new User();
        user.setUsername(username);
        user.setSchoolId(schoolId);
        user.setCreatedBy(actor.userId());
        user.setCreatedAt(now());

        return activate(user, passwordHash, request, actor);
    }

    private UserDetailsResponse reactivate(
            Long id, Long schoolId, String passwordHash,
            UserRegistrationRequest request, AuthenticatedUser actor) {

        User user = userRepository.findDeletedSchoolUserForUpdate(id, schoolId)
                .orElseThrow(() -> error(HttpStatus.CONFLICT, "Username already exists."));

        user.setLastLogin(null);

        UserDetailsResponse response = activate(user, passwordHash, request, actor);

        refreshTokenService.revokeByUserId(id);

        return response;
    }

    private UserDetailsResponse activate(
            User user, String passwordHash,
            UserRegistrationRequest request, AuthenticatedUser actor) {

        Long userId = user.getId() == null ? NO_ID : user.getId();
        Set<Long> roleIds = request.roleIds() == null ? Set.of() : request.roleIds();

        // A returning user starts again with only the roles of this request
        if (user.getId() != null) {
            userRoleRepository.deactivateOtherRoles(userId, Set.of(NO_ID), actor.userId());
        }

        List<AssignableRoleProjection> roles =
                validateRoles(user.getSchoolId(), userId, roleIds);

        boolean superAdmin = givesSuperAdmin(roles);

        if (superAdmin) {
            requireItAdminForSuperAdmin(actor);
        }

        Long supervisorId = request.reportingManagerId();

        if (superAdmin) {
            requireNoSupervisor(supervisorId);
        } else if (supervisorId != null) {
            validateManager(supervisorId, user.getSchoolId(), userId);
        } else {
            supervisorId = userRepository
                    .findSuperAdminId(user.getSchoolId(), actor.userId())
                    .orElseThrow(() -> error(HttpStatus.CONFLICT,
                            "This school has no active Super Admin user yet. Please create "
                                    + "the Super Admin first, or select a supervisor."));
        }

        applyProfile(user, request);
        user.setReportingManagerId(supervisorId);
        user.setEmploymentStatus(Objects.requireNonNullElse(
                request.employmentStatus(), EmploymentStatus.ACTIVE));
        user.setPasswordHash(passwordHash);
        user.setMustChangePassword(true);
        user.setStatus(UserStatus.ACTIVE);
        user.setModifiedBy(actor.userId());
        user.setUpdatedAt(now());

        User saved = userRepository.saveAndFlush(user);

        if (!roleIds.isEmpty()) {
            userRoleRepository.assignRoles(
                    saved.getId(), saved.getSchoolId(), roleIds, actor.userId());
        }

        return UserDetailsResponse.from(saved, toRoleResponses(roles));
    }

    private void requireReusable(UsernameOwnerProjection owner, Long schoolId) {

        // Never tell one school about the users of another
        if (!schoolId.equals(owner.getSchoolId())) {
            throw error(HttpStatus.CONFLICT, "Username is unavailable.");
        }

        if (owner.getStatus() == UserStatus.BLOCKED) {
            throw error(HttpStatus.CONFLICT,
                    "This user already exists and is blocked. Please unblock the user.");
        }

        if (owner.getStatus() == UserStatus.ACTIVE) {
            throw error(HttpStatus.CONFLICT, "Username already exists.");
        }
    }


    // MY PROFILE

    @Override
    public UserProfileResponse getMyProfile(AuthenticatedUser actor) {

        List<UserProfileProjection> rows = userRepository.findProfile(actor.userId());

        if (rows.isEmpty()) {
            throw userNotFound();
        }

        UserProfileProjection user = rows.get(0);

        List<UserProfileResponse.Role> roles = rows.stream()
                .filter(row -> row.getRoleId() != null)
                .map(row -> new UserProfileResponse.Role(row.getRoleId(), row.getRoleName()))
                .distinct()
                .toList();

        List<ClassTeacherOfResponse> classes = readClasses(user.getClassTeacherOf());

        return new UserProfileResponse(
                user.getId(),
                user.getUsername(),
                user.getFirstName(),
                user.getLastName(),
                user.getEmail(),
                user.getMobile(),
                user.getSchoolId(),
                user.getSchoolName(),
                actor.itAdmin(),
                user.getMustChangePassword() != 0,
                user.getManager() != 0,
                user.getHrmsEnabled() != 0,
                user.getAttendanceEnabled() != 0,
                user.getTimetableEnabled() != 0,
                user.getExaminationEnabled() != 0,
                !classes.isEmpty(),
                classes,
                supervisorOf(user),
                roles,
                actor.itAdmin() ? allModules() : modulesOf(rows)
        );
    }

    private UserProfileResponse.Supervisor supervisorOf(UserProfileProjection user) {

        return user.getSupervisorId() == null ? null : new UserProfileResponse.Supervisor(
                user.getSupervisorId(),
                user.getSupervisorEmployeeCode(),
                user.getSupervisorFirstName(),
                user.getSupervisorLastName(),
                user.getSupervisorDepartment(),
                user.getSupervisorDesignation()
        );
    }

    private List<ClassTeacherOfResponse> readClasses(String json) {
        return json == null ? List.of() : Arrays.stream(
                        jsonMapper.readValue(json, ClassTeacherOfResponse[].class))
                .sorted(Comparator.comparing(ClassTeacherOfResponse::classId))
                .toList();
    }

    // A module that comes from two roles is listed once

    private List<UserProfileResponse.Module> modulesOf(List<UserProfileProjection> rows) {

        return rows.stream()
                .filter(row -> row.getModuleKey() != null)
                .map(row -> new UserProfileResponse.Module(
                        row.getModuleKey(), row.getModuleName()))
                .distinct()
                .sorted(Comparator.comparing(UserProfileResponse.Module::moduleName))
                .toList();
    }

    // The IT admin has no role and may use every module

    private List<UserProfileResponse.Module> allModules() {

        return moduleRepository.findAllModules().stream()
                .filter(module -> "ACTIVE".equals(module.getStatus()))
                .map(module -> new UserProfileResponse.Module(
                        module.getModuleKey(), module.getModuleName()))
                .toList();
    }


    // GET BY ID

    @Override
    public UserDetailsResponse getUserById(Long id, AuthenticatedUser actor) {

        return userRepository.findUserDetails(id, schoolScope(actor))
                .map(user -> UserDetailsResponse.from(user, readRoles(user.getRoles())))
                .orElseThrow(this::userNotFound);
    }


    // GET ALL OF A SCHOOL

    @Override
    public Page<UserSummaryResponse> getUsersBySchoolId(
            Long schoolId, Pageable pageable, AuthenticatedUser actor) {

        schoolAccessGuard.requireSchool(actor, schoolId);

        return userRepository.findUsersBySchoolId(schoolId, pageable)
                .map(user -> UserSummaryResponse.from(user, readRoles(user.getRoles())));
    }


    // UPDATE

    // READ_COMMITTED: with MySQL's default, saving two new users at the same moment
    // can lock each other out, and one of them fails

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UserDetailsResponse updateUser(
            Long id, UserUpdateRequest request, AuthenticatedUser actor) {

        // The lock makes two updates of the same user wait for each other
        User user = userRepository.findSchoolUserForUpdate(id, schoolScope(actor))
                .orElseThrow(this::userNotFound);

        requireMayChange(user, actor);

        List<UserRoleResponse> roles = updateRoles(user, request.roleIds(), actor);

        Long supervisorId = selectSupervisor(
                user, request.reportingManagerId(), holdsSuperAdmin(roles), actor);

        applyProfile(user, request);
        user.setReportingManagerId(supervisorId);
        if (request.employmentStatus() != null) {
            user.setEmploymentStatus(request.employmentStatus());
        }
        user.setModifiedBy(actor.userId());
        user.setUpdatedAt(now());

        userRepository.saveAndFlush(user);

        log.info("User updated. userId={}, schoolId={}, by={}",
                id, user.getSchoolId(), actor.userId());

        return UserDetailsResponse.from(user, roles);
    }

    private List<UserRoleResponse> updateRoles(
            User user, Set<Long> roleIds, AuthenticatedUser actor) {

        if (roleIds == null) {
            return findRoles(user.getId());
        }

        // Nobody can give themselves more access
        if (user.getId().equals(actor.userId())) {

            List<UserRoleResponse> current = findRoles(user.getId());

            if (!roleIds.equals(current.stream()
                    .map(UserRoleResponse::id).collect(Collectors.toSet()))) {

                log.warn("User tried to change their own roles. userId={}", actor.userId());
                throw error(HttpStatus.FORBIDDEN, "You cannot change your own roles.");
            }

            return current;
        }

        List<AssignableRoleProjection> roles =
                validateRoles(user.getSchoolId(), user.getId(), roleIds);

        // Taking the role away was already refused in updateUser
        if (givesSuperAdmin(roles)) {
            requireItAdminForSuperAdmin(actor);
        }

        userRoleRepository.deactivateOtherRoles(
                user.getId(),
                roleIds.isEmpty() ? Set.of(NO_ID) : roleIds,
                actor.userId()
        );

        Set<Long> newRoleIds = roles.stream()
                .filter(role -> role.getMappingId() == null)
                .map(AssignableRoleProjection::getId)
                .collect(Collectors.toSet());

        if (!newRoleIds.isEmpty()) {
            userRoleRepository.assignRoles(
                    user.getId(), user.getSchoolId(), newRoleIds, actor.userId());
        }

        return toRoleResponses(roles);
    }


    // CHANGE OWN PASSWORD

    @Override
    public void changePassword(PasswordUpdateRequest request, AuthenticatedUser actor) {

        validatePasswordLength(request.newPassword());

        Long userId = actor.userId();

        String currentHash = userRepository.findActivePasswordHash(userId)
                .orElseThrow(this::userNotFound);

        PasswordAttemptLimiter.Attempt attempt = attemptLimiter.startPasswordChange(userId);

        if (!passwordEncoder.matches(request.currentPassword(), currentHash)) {

            log.warn("Password change refused: wrong current password. userId={}", userId);
            throw error(HttpStatus.BAD_REQUEST, "Current password is incorrect.");
        }

        attempt.succeeded();

        if (request.currentPassword().equals(request.newPassword())) {
            throw error(HttpStatus.BAD_REQUEST,
                    "The new password must be different from the current password.");
        }

        String newHash = passwordEncoder.encode(request.newPassword());

        transactionTemplate.executeWithoutResult(status -> {

            if (userRepository.changePassword(userId, currentHash, newHash) == 0) {
                throw error(HttpStatus.CONFLICT,
                        "The account was changed meanwhile. Please try again.");
            }

            refreshTokenService.revokeByUserId(userId);
        });

        log.info("Password changed. userId={}", userId);
    }


    // SET THE PASSWORD OF SOMEBODY ELSE

    @Override
    public void resetPassword(Long id, PasswordResetRequest request, AuthenticatedUser actor) {

        // Otherwise somebody at an unlocked computer could take over the account
        if (id.equals(actor.userId())) {
            throw error(HttpStatus.BAD_REQUEST,
                    "Please use your current password to change your own password.");
        }

        validatePasswordLength(request.newPassword());

        requireMayChange(
                userRepository.findSchoolUser(id, schoolScope(actor))
                        .orElseThrow(this::userNotFound),
                actor);

        String newHash = passwordEncoder.encode(request.newPassword());

        transactionTemplate.executeWithoutResult(status -> {

            if (userRepository.resetPassword(id, newHash, actor.userId()) == 0) {
                throw userNotFound();
            }

            refreshTokenService.revokeByUserId(id);
        });

        log.info("Password set by somebody else. userId={}, by={}", id, actor.userId());
    }


    // BLOCK, UNBLOCK, DELETE

    @Override
    @Transactional
    public void blockUser(Long id, AuthenticatedUser actor) {

        preventSelfModification(id, actor);
        changeStatus(id, Set.of(UserStatus.ACTIVE), UserStatus.BLOCKED, actor);
        refreshTokenService.revokeByUserId(id);

        log.info("User blocked. userId={}, by={}", id, actor.userId());
    }

    @Override
    @Transactional
    public void unblockUser(Long id, AuthenticatedUser actor) {

        changeStatus(id, Set.of(UserStatus.BLOCKED), UserStatus.ACTIVE, actor);

        log.info("User unblocked. userId={}, by={}", id, actor.userId());
    }

    @Override
    @Transactional
    public void deleteUser(Long id, AuthenticatedUser actor) {

        preventSelfModification(id, actor);
        changeStatus(id, Set.of(UserStatus.ACTIVE, UserStatus.BLOCKED),
                UserStatus.DELETED, actor);
        userRoleRepository.deactivateOtherRoles(id, Set.of(NO_ID), actor.userId());
        refreshTokenService.revokeByUserId(id);

        log.info("User deleted. userId={}, by={}", id, actor.userId());
    }

    private void changeStatus(
            Long id, Set<UserStatus> from, UserStatus to, AuthenticatedUser actor) {

        Long schoolId = schoolScope(actor);

        int updated = userRepository.changeStatus(
                id, schoolId,
                from.stream().map(UserStatus::name).toList(),
                to.name(), actor.userId()
        );

        // Extra query only to explain why nothing changed
        if (updated == 0) {

            UserStatus current = userRepository.findSchoolUser(id, schoolId)
                    .map(User::getStatus)
                    .orElseThrow(this::userNotFound);

            if (from.contains(current)) {

                log.warn("Change of a Super Admin refused. userId={}, by={}", id, actor.userId());
                throw error(HttpStatus.FORBIDDEN,
                        "Only the IT admin can block, unblock or delete the Super Admin.");
            }

            throw error(HttpStatus.CONFLICT,
                    "User is already " + current.name().toLowerCase() + ".");
        }
    }

    private void preventSelfModification(Long id, AuthenticatedUser actor) {

        if (id.equals(actor.userId())) {
            throw error(HttpStatus.BAD_REQUEST,
                    "You cannot block or delete your own account.");
        }
    }


    // SCHOOL OF THE REQUEST

    private Long selectSchool(Long requested, AuthenticatedUser actor) {

        if (actor.itAdmin()) {

            if (requested == null) {
                throw error(HttpStatus.BAD_REQUEST, "Please select a school.");
            }

            schoolAccessGuard.requireSchool(actor, requested);

            return requested;
        }

        Long schoolId = requested == null ? actor.schoolId() : requested;

        schoolAccessGuard.requireSchool(actor, schoolId);

        return schoolId;
    }

    // Null means every school, so only the IT admin may get it

    private Long schoolScope(AuthenticatedUser actor) {

        if (!actor.itAdmin() && actor.schoolId() == null) {
            throw new AccessDeniedException("Access denied");
        }

        return actor.itAdmin() ? null : actor.schoolId();
    }


    // ROLES

    private List<AssignableRoleProjection> validateRoles(
            Long schoolId, Long userId, Set<Long> roleIds) {

        if (roleIds.isEmpty()) {
            return List.of();
        }

        List<AssignableRoleProjection> roles =
                userRoleRepository.findAssignableRoles(schoolId, userId, roleIds);

        if (roles.size() != roleIds.size()) {

            log.warn("Invalid role assignment. schoolId={}, requested={}, valid={}",
                    schoolId, roleIds.size(), roles.size());

            throw error(HttpStatus.BAD_REQUEST,
                    "One or more selected roles are inactive or do not belong to this school.");
        }

        return roles;
    }

    private List<UserRoleResponse> findRoles(Long userId) {

        return userRoleRepository.findActiveRoles(userId)
                .stream().map(this::toRoleResponse).toList();
    }

    // The roles come along with the user as one JSON list, see UserRepository.ROLES

    private List<UserRoleResponse> readRoles(String json) {
        return json == null ? List.of() : Arrays.stream(
                        jsonMapper.readValue(json, UserRoleResponse[].class))
                .sorted(Comparator.comparing(
                        UserRoleResponse::roleName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private UserRoleResponse toRoleResponse(UserRoleProjection role) {
        return new UserRoleResponse(role.getId(), role.getRoleName(), role.getStatus());
    }

    private List<UserRoleResponse> toRoleResponses(List<AssignableRoleProjection> roles) {
        return roles.stream()
                .map(role -> new UserRoleResponse(
                        role.getId(), role.getRoleName(), role.getStatus()))
                .toList();
    }


    // SUPER ADMIN

    // Without this, anybody who manages users could make themselves an ally with
    // full access, or remove the head of the school

    private void requireItAdminForSuperAdmin(AuthenticatedUser actor) {

        if (!actor.itAdmin()) {

            log.warn("Change of the Super Admin role refused. by={}", actor.userId());
            throw error(HttpStatus.FORBIDDEN,
                    "Only the IT admin can give or remove the Super Admin role.");
        }
    }

    // The head of a school can only be changed by the IT admin. Only a user without a
    // supervisor can be the head, so everybody else needs no extra query.

    private void requireMayChange(User user, AuthenticatedUser actor) {

        if (!actor.itAdmin()
                && user.getReportingManagerId() == null
                && holdsSuperAdmin(findRoles(user.getId()))) {

            log.warn("Change of a Super Admin refused. userId={}, by={}",
                    user.getId(), actor.userId());
            throw error(HttpStatus.FORBIDDEN, "Only the IT admin can change the Super Admin.");
        }
    }

    // True if the user gets the role now. False if they already hold it.

    private boolean givesSuperAdmin(List<AssignableRoleProjection> roles) {

        return roles.stream().anyMatch(role -> role.getMappingId() == null
                && FixedRole.isSuperAdmin(role.getRoleName()));
    }

    private boolean holdsSuperAdmin(List<UserRoleResponse> roles) {
        return roles.stream().anyMatch(role -> FixedRole.isSuperAdmin(role.roleName()));
    }


    // SUPERVISOR (users.reporting_manager_id)

    // For an update. A supervisor that was left out stays as it is, so that a form
    // without the field never moves somebody to another supervisor.

    private Long selectSupervisor(
            User user, Long requested, boolean superAdmin, AuthenticatedUser actor) {

        if (superAdmin) {
            requireNoSupervisor(requested);
            return null;
        }

        Long current = user.getReportingManagerId();

        // An unchanged supervisor may have left since, so only a new one is checked
        if (requested != null && !requested.equals(current)) {

            // Without the lock, two people saved at the same moment could each become
            // the supervisor of the other
            schoolRepository.lockSchool(user.getSchoolId());
            validateManager(requested, user.getSchoolId(), user.getId());
            return requested;
        }

        if (current != null) {
            return current;
        }

        return userRepository.findSuperAdminId(user.getSchoolId(), actor.userId())
                .orElse(null);
    }

    private void requireNoSupervisor(Long requested) {

        if (requested != null) {
            throw error(HttpStatus.BAD_REQUEST, "The Super Admin cannot have a supervisor.");
        }
    }

    private void validateManager(Long managerId, Long schoolId, Long userId) {

        ManagerCheckProjection check =
                userRepository.checkManager(managerId, schoolId, userId);

        if (check.getValid() == 0) {
            throw error(HttpStatus.BAD_REQUEST,
                    "The reporting manager must be an active user of this school.");
        }

        if (check.getCircular() != 0) {
            throw error(HttpStatus.BAD_REQUEST,
                    "A user cannot report to themselves or to someone who reports to them.");
        }
    }


    // HELPERS

    private void applyProfile(User user, UserProfileRequest request) {

        user.setFirstName(request.firstName().strip());
        user.setLastName(request.lastName().strip());
        user.setGender(request.gender());
        user.setMobile(request.mobile().strip());
        user.setEmail(trimToNull(request.email()));
        user.setDateOfBirth(request.dateOfBirth());
        user.setAddress(trimToNull(request.address()));
        user.setEmployeeCode(trimToNull(request.employeeCode()));
        user.setDepartment(trimToNull(request.department()));
        user.setDesignation(trimToNull(request.designation()));
        user.setStaffType(request.staffType());
        user.setEmploymentType(request.employmentType());
        user.setJoiningDate(request.joiningDate());
        user.setRelievingDate(request.relievingDate());
        user.setEmergencyContactName(trimToNull(request.emergencyContactName()));
        user.setEmergencyContactNumber(trimToNull(request.emergencyContactNumber()));
    }

    private void validatePasswordLength(String password) {

        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw error(HttpStatus.BAD_REQUEST, "Password exceeds BCrypt's 72-byte limit.");
        }
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
    }

    private ResponseStatusException userNotFound() {
        return error(HttpStatus.NOT_FOUND, "User not found.");
    }

    private static ResponseStatusException error(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}
