package com.example.evergreenschool.service;

import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.entity.User;
import com.example.evergreenschool.repository.SchoolRepository;
import com.example.evergreenschool.repository.UserRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final SchoolRepository schoolRepository;
    private final PasswordEncoder passwordEncoder;



    @Transactional
    public UserResponse createUser(
            UserRegistrationRequest request,
            Long createdBy) {

        User actor = getUserEntity(createdBy);

        validateSchoolAccess(actor, request.schoolId());

        if (request.schoolId() != null
                && !schoolRepository.existsBySchoolId(
                request.schoolId())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid school ID"
            );
        }

        String username = request.username().trim();

        Optional<User> existingUser =
                userRepository.findByUsernameIncludingDeleted(username);

        if (existingUser.isPresent()) {

            User user = existingUser.get();

            // Prevent cross-school account reactivation
            if (!Objects.equals(
                    user.getSchoolId(), request.schoolId())) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Username is unavailable"
                );
            }

            if (user.getStatus() == UserStatus.DELETED) {

                checkAffectedRows(userRepository.reactivateUser(
                        user.getId(),
                        request.firstName().trim(),
                        request.lastName().trim(),
                        request.email(),
                        request.mobile(),
                        encodePassword(request.password()),
                        createdBy
                ));

                return UserResponse.from(
                        getUserEntity(user.getId())
                );
            }

            if (user.getStatus() == UserStatus.BLOCKED) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "User is blocked. Please unblock the user."
                );
            }

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Username already exists"
            );
        }

        try {

            userRepository.createUser(
                    request.schoolId(),
                    request.firstName().trim(),
                    request.lastName().trim(),
                    username,
                    request.email(),
                    request.mobile(),
                    encodePassword(request.password()),
                    createdBy
            );

        } catch (DataIntegrityViolationException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "User could not be created due to a data conflict"
            );
        }

        return UserResponse.from(
                userRepository.findByUsername(username)
                        .orElseThrow()
        );
    }

    public UserResponse getUserById(Long id, Long actorId) {

        return UserResponse.from(getAccessibleUser(id, actorId));
    }


    public UserResponse getUserByUsername(
            String username, Long actorId) {

        User actor = getUserEntity(actorId);

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));

        validateSchoolAccess(actor, user.getSchoolId());

        return UserResponse.from(user);
    }


    public Page<UserResponse> getAllUsers(
            Pageable pageable, Long actorId) {

        User actor = getUserEntity(actorId);

        validateSchoolAccess(actor, null);

        return userRepository.findAllUsers(pageable)
                .map(UserResponse::from);
    }


    public Page<UserResponse> getUsersBySchoolId(
            String schoolId,
            Pageable pageable,
            Long actorId) {

        User actor = getUserEntity(actorId);

        validateSchoolAccess(actor, schoolId);

        return userRepository
                .findUsersBySchoolId(schoolId, pageable)
                .map(UserResponse::from);
    }


    @Transactional
    public UserResponse updateUser(
            Long id,
            UserUpdateRequest request,
            Long modifiedBy) {

        getAccessibleUser(id, modifiedBy);

        checkAffectedRows(userRepository.updateUser(
                id,
                request.firstName().trim(),
                request.lastName().trim(),
                request.email(),
                request.mobile(),
                modifiedBy
        ));

        return UserResponse.from(getUserEntity(id));
    }


    @Transactional
    public void updatePassword(
            Long authenticatedUserId,
            PasswordUpdateRequest request) {

        User user = getUserEntity(authenticatedUserId);

        if (user.getStatus() != UserStatus.ACTIVE) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Account is not active"
            );
        }

        if (!passwordEncoder.matches(
                request.currentPassword(),
                user.getPasswordHash())) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Current password is incorrect"
            );
        }

        checkAffectedRows(userRepository.updatePassword(
                authenticatedUserId,
                encodePassword(request.newPassword()),
                authenticatedUserId
        ));
    }


    @Transactional
    public void blockUser(Long id, Long modifiedBy) {

        getAccessibleUser(id, modifiedBy);
        preventSelfModification(id, modifiedBy);

        checkAffectedRows(userRepository.updateStatus(
                id,
                UserStatus.BLOCKED.name(),
                modifiedBy
        ));
    }


    @Transactional
    public void unblockUser(Long id, Long modifiedBy) {

        getAccessibleUser(id, modifiedBy);

        checkAffectedRows(userRepository.updateStatus(
                id,
                UserStatus.ACTIVE.name(),
                modifiedBy
        ));
    }


    @Transactional
    public void deleteUser(Long id, Long modifiedBy) {

        getAccessibleUser(id, modifiedBy);
        preventSelfModification(id, modifiedBy);

        checkAffectedRows(
                userRepository.softDeleteById(id, modifiedBy)
        );
    }


    private User getUserEntity(Long id) {

        return userRepository.findActiveRecordById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));
    }


    private User getAccessibleUser(Long id, Long actorId) {

        User actor = getUserEntity(actorId);
        User target = getUserEntity(id);

        validateSchoolAccess(actor, target.getSchoolId());

        return target;
    }


    private void validateSchoolAccess(
            User actor, String targetSchoolId) {

        if (actor.getStatus() != UserStatus.ACTIVE) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Account is not active"
            );
        }

        if (actor.getSchoolId() != null
                && !Objects.equals(
                actor.getSchoolId(), targetSchoolId)) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Access denied"
            );
        }
    }


    private String encodePassword(String password) {

        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password exceeds BCrypt's 72-byte limit"
            );
        }

        return passwordEncoder.encode(password);
    }


    private void preventSelfModification(
            Long id, Long actorId) {

        if (Objects.equals(id, actorId)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Cannot block or delete your own account"
            );
        }
    }


    private void checkAffectedRows(int rows) {

        if (rows == 0) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "User not found"
            );
        }
    }
}