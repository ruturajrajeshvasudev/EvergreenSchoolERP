package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.domain.Gender;
import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.dto.UserRegistrationRequest;
import com.example.evergreenschool.dto.UserRoleResponse;
import com.example.evergreenschool.dto.UserUpdateRequest;
import com.example.evergreenschool.entity.User;
import com.example.evergreenschool.repository.ModuleRepository;
import com.example.evergreenschool.repository.SchoolRepository;
import com.example.evergreenschool.repository.UserRepository;
import com.example.evergreenschool.repository.UserRoleMappingRepository;
import com.example.evergreenschool.repository.projection.AssignableRoleProjection;
import com.example.evergreenschool.repository.projection.ManagerCheckProjection;
import com.example.evergreenschool.repository.projection.UserDetailsProjection;
import com.example.evergreenschool.repository.projection.UsernameOwnerProjection;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.PasswordAttemptLimiter;
import com.example.evergreenschool.security.SchoolAccessGuard;
import com.example.evergreenschool.service.RefreshTokenService;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UserServiceImplTest {

    private static final AuthenticatedUser SCHOOL_USER = new AuthenticatedUser(5L, "principal", 1L, false);
    private static final AuthenticatedUser NO_SCHOOL = new AuthenticatedUser(6L, "someone", null, false);
    private static final AuthenticatedUser IT_ADMIN = new AuthenticatedUser(1L, "root", null, true);

    private final UserRepository users = mock(UserRepository.class);
    private final UserRoleMappingRepository userRoles = mock(UserRoleMappingRepository.class);
    private final SchoolRepository schools = mock(SchoolRepository.class);
    private final RefreshTokenService sessions = mock(RefreshTokenService.class);

    private final UserServiceImpl service = new UserServiceImpl(
            users, userRoles, schools, mock(ModuleRepository.class), sessions, 
            new SchoolAccessGuard(schools),
            mock(PasswordEncoder.class), mock(PasswordAttemptLimiter.class),
            mock(PlatformTransactionManager.class),
            JsonMapper.builder().build());

    @Test
    void schoolUserCannotCreateInAnotherSchool() {
        assertThrows(AccessDeniedException.class,
                () -> service.createUser(request(2L, 9L), SCHOOL_USER));
        verifyNoInteractions(users);
    }

    @Test
    void userWithoutSchoolNeverSearchesAllSchools() {
        assertThrows(AccessDeniedException.class, () -> service.getUserById(9L, NO_SCHOOL));
        assertThrows(AccessDeniedException.class, () -> service.deleteUser(9L, NO_SCHOOL));
        verifyNoInteractions(users);
    }

    @Test
    void schoolUserOnlySearchesTheirOwnSchool() {
        when(users.findUserDetails(9L, 1L)).thenReturn(Optional.empty());
        assertStatus(404, () -> service.getUserById(9L, SCHOOL_USER));
        verify(users).findUserDetails(9L, 1L);
    }

    @Test
    void usernameOfAnotherSchoolIsRefusedEvenWhenDeleted() {
        UsernameOwnerProjection owner = owner(2L, UserStatus.DELETED);
        when(users.findUsernameOwner("new.user")).thenReturn(Optional.of(owner));
        assertStatus(409, () -> service.createUser(request(null, 9L), SCHOOL_USER));
    }

    @Test
    void onlyTheItAdminCanGiveTheSuperAdminRole() {
        superAdminRoleIs(3L);
        assertStatus(403, () -> service.createUser(request(null, null, 3L), SCHOOL_USER));
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void superAdminHasNoSupervisor() {
        when(schools.existsById(1L)).thenReturn(true);
        when(users.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        superAdminRoleIs(3L);
        assertStatus(400, () -> service.createUser(request(1L, 9L, 3L), IT_ADMIN));
        assertNull(service.createUser(request(1L, null, 3L), IT_ADMIN).user().reportingManagerId());
        verify(users, never()).findSuperAdminId(any(), any());
    }

    @Test
    void superAdminIsTheSupervisorWhenNoneIsSent() {
        when(users.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
        when(users.findSuperAdminId(1L, 5L)).thenReturn(Optional.of(8L));
        assertEquals(8L, service.createUser(request(null, null), SCHOOL_USER)
                .user().reportingManagerId());
    }

    @Test
    void aUserNeedsASupervisorOrASuperAdmin() {
        when(users.findSuperAdminId(1L, 5L)).thenReturn(Optional.empty());
        assertStatus(409, () -> service.createUser(request(null, null), SCHOOL_USER));
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void rolesComeWithTheUserInOneQuery() {
        UserDetailsProjection user = mock(UserDetailsProjection.class);
        when(user.getRoles()).thenReturn("""
                [{"id":4,"roleName":"teacher","status":"ACTIVE"},
                 {"id":3,"roleName":"Clerk","status":"INACTIVE"}]""");
        when(users.findUserDetails(9L, 1L)).thenReturn(Optional.of(user));
        assertEquals(List.of(
                        new UserRoleResponse(3L, "Clerk", "INACTIVE"),
                        new UserRoleResponse(4L, "teacher", "ACTIVE")),
                service.getUserById(9L, SCHOOL_USER).roles());
        verifyNoInteractions(userRoles);
    }

    // Otherwise two people saved at the same moment can become each other's supervisor

    @Test
    void aNewSupervisorIsCheckedOnlyAfterTheSchoolIsLocked() {
        User user = new User();
        user.setId(9L);
        user.setSchoolId(1L);
        user.setReportingManagerId(7L);
        when(users.findSchoolUserForUpdate(9L, 1L)).thenReturn(Optional.of(user));
        ManagerCheckProjection check = mock(ManagerCheckProjection.class);
        when(check.getValid()).thenReturn(1);
        when(check.getCircular()).thenReturn(1);
        when(users.checkManager(8L, 1L, 9L)).thenReturn(check);
        UserUpdateRequest request = mock(UserUpdateRequest.class);
        when(request.reportingManagerId()).thenReturn(8L);

        assertStatus(400, () -> service.updateUser(9L, request, SCHOOL_USER));

        InOrder order = inOrder(schools, users);
        order.verify(schools).lockSchool(1L);
        order.verify(users).checkManager(8L, 1L, 9L);
    }

    @Test
    void nobodyCanBlockOrDeleteThemselves() {
        assertStatus(400, () -> service.blockUser(5L, SCHOOL_USER));
        assertStatus(400, () -> service.deleteUser(5L, SCHOOL_USER));
        verify(sessions, never()).revokeByUserId(anyLong());
    }

    private static void assertStatus(int status, org.junit.jupiter.api.function.Executable action) {
        assertEquals(status, assertThrows(ResponseStatusException.class, action)
                .getStatusCode().value());
    }

    private void superAdminRoleIs(Long id) {
        AssignableRoleProjection role = mock(AssignableRoleProjection.class);
        when(role.getId()).thenReturn(id);
        when(role.getRoleName()).thenReturn("Super Admin");
        when(role.getMappingId()).thenReturn(null);
        when(userRoles.findAssignableRoles(any(), any(), any())).thenReturn(List.of(role));
    }

    private static UsernameOwnerProjection owner(Long schoolId, UserStatus status) {
        return new UsernameOwnerProjection() {
            public Long getId() { return 7L; }
            public Long getSchoolId() { return schoolId; }
            public UserStatus getStatus() { return status; }
        };
    }

    private static UserRegistrationRequest request(
            Long schoolId, Long managerId, Long... roleIds) {

        return new UserRegistrationRequest(
                schoolId, "New", "User", "new.user", "Password@12345",
                Gender.FEMALE, "9876543210", null, null, null, null, null, null,
                null, null, null, null, managerId, null, null, null, Set.of(roleIds));
    }
}
