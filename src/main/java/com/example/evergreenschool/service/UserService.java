package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.security.AuthenticatedUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface UserService {

    UserRegistrationResult createUser(UserRegistrationRequest request, AuthenticatedUser actor);

    UserProfileResponse getMyProfile(AuthenticatedUser actor);

    UserDetailsResponse getUserById(Long id, AuthenticatedUser actor);

    Page<UserSummaryResponse> getUsersBySchoolId(
            Long schoolId, Pageable pageable, AuthenticatedUser actor);

    UserDetailsResponse updateUser(Long id, UserUpdateRequest request, AuthenticatedUser actor);

    void changePassword(PasswordUpdateRequest request, AuthenticatedUser actor);

    void resetPassword(Long id, PasswordResetRequest request, AuthenticatedUser actor);

    void blockUser(Long id, AuthenticatedUser actor);

    void unblockUser(Long id, AuthenticatedUser actor);

    void deleteUser(Long id, AuthenticatedUser actor);
}
