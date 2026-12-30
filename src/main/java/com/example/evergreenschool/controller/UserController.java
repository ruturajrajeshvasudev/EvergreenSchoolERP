package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.Map;

@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
public class UserController {

    private static final String CAN_MANAGE_USERS = "hasAnyAuthority('IT_ADMIN', 'MODULE:USER_MANAGEMENT')";

    // HR needs the staff list, but must not give out roles by editing users
    private static final String CAN_VIEW_USERS =
            "hasAnyAuthority('IT_ADMIN', 'MODULE:USER_MANAGEMENT', 'MODULE:HRMS')";

    private final UserService userService;


    // CREATE USER (201), OR REACTIVATE A DELETED ONE (200)

    @PostMapping
    @PreAuthorize(CAN_MANAGE_USERS)
    public ResponseEntity<UserDetailsResponse> createUser(
            @Valid @RequestBody UserRegistrationRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {

        UserRegistrationResult result = userService.createUser(request, actor);

        if (result.reactivated()) {
            return ResponseEntity.ok(result.user());
        }

        return ResponseEntity.created(
                ServletUriComponentsBuilder.fromCurrentRequest()
                        .path("/{id}")
                        .buildAndExpand(result.user().id())
                        .toUri()
        ).body(result.user());
    }


    // MY PROFILE: name, roles and modules of the logged-in user

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getMyProfile(
            @AuthenticationPrincipal AuthenticatedUser actor) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(userService.getMyProfile(actor));
    }


    // GET USER BY ID

    @GetMapping("/{id}")
    @PreAuthorize(CAN_VIEW_USERS)
    public ResponseEntity<UserDetailsResponse> getUserById(
            @PathVariable @Min(1) Long id,
            @AuthenticationPrincipal AuthenticatedUser actor) {

        return ResponseEntity.ok(userService.getUserById(id, actor));
    }


    // GET ALL USERS OF A SCHOOL

    @GetMapping("/school/{schoolId}")
    @PreAuthorize(CAN_VIEW_USERS)
    public ResponseEntity<Page<UserSummaryResponse>> getUsersBySchoolId(
            @PathVariable Long schoolId,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @AuthenticationPrincipal AuthenticatedUser actor) {

        return ResponseEntity.ok(userService.getUsersBySchoolId(
                schoolId, PageRequest.of(page, size), actor));
    }


    // UPDATE USER AND ROLES

    @PutMapping("/{id}")
    @PreAuthorize(CAN_MANAGE_USERS)
    public ResponseEntity<UserDetailsResponse> updateUser(
            @PathVariable @Min(1) Long id,
            @Valid @RequestBody UserUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {

        return ResponseEntity.ok(userService.updateUser(id, request, actor));
    }


    // CHANGE OWN PASSWORD. Every logged-in user may do this.

    @PutMapping("/me/password")
    public ResponseEntity<Map<String, String>> changePassword(
            @Valid @RequestBody PasswordUpdateRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {

        userService.changePassword(request, actor);

        return message("Password changed successfully. Please log in again.");
    }


    // SET THE PASSWORD OF SOMEBODY ELSE, for example when it was forgotten

    @PutMapping("/{id}/password")
    @PreAuthorize(CAN_MANAGE_USERS)
    public ResponseEntity<Map<String, String>> resetPassword(
            @PathVariable @Min(1) Long id,
            @Valid @RequestBody PasswordResetRequest request,
            @AuthenticationPrincipal AuthenticatedUser actor) {

        userService.resetPassword(id, request, actor);

        return message("Password set successfully.");
    }


    // BLOCK USER

    @PatchMapping("/{id}/block")
    @PreAuthorize(CAN_MANAGE_USERS)
    public ResponseEntity<Map<String, String>> blockUser(
            @PathVariable @Min(1) Long id,
            @AuthenticationPrincipal AuthenticatedUser actor) {

        userService.blockUser(id, actor);

        return message("User blocked successfully.");
    }


    // UNBLOCK USER

    @PatchMapping("/{id}/unblock")
    @PreAuthorize(CAN_MANAGE_USERS)
    public ResponseEntity<Map<String, String>> unblockUser(
            @PathVariable @Min(1) Long id,
            @AuthenticationPrincipal AuthenticatedUser actor) {

        userService.unblockUser(id, actor);

        return message("User unblocked successfully.");
    }


    // DELETE USER (SOFT DELETE)

    @DeleteMapping("/{id}")
    @PreAuthorize(CAN_MANAGE_USERS)
    public ResponseEntity<Void> deleteUser(
            @PathVariable @Min(1) Long id,
            @AuthenticationPrincipal AuthenticatedUser actor) {

        userService.deleteUser(id, actor);

        return ResponseEntity.noContent().build();
    }


    private ResponseEntity<Map<String, String>> message(String message) {
        return ResponseEntity.ok(Map.of("message", message));
    }
}
