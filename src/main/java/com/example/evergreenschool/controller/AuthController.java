package com.example.evergreenschool.controller;

import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.security.DeviceCookieService;
import com.example.evergreenschool.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    private final DeviceCookieService deviceCookieService;

    @Value("${app.auth.cookie-name}")
    private String cookieName;

    @Value("${app.auth.cookie-secure}")
    private boolean cookieSecure;


    // CSRF TOKEN

    @GetMapping("/csrf")
    public ResponseEntity<CsrfToken> csrf(CsrfToken token) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(token);
    }


    // INITIAL ADMIN REGISTRATION

    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(
            @Valid @RequestBody AdminRegistrationRequest request,

            @RequestHeader(
                    value = "X-Bootstrap-Secret",
                    required = false
            ) String bootstrapSecret) {

        UserResponse response =
                authService.registerAdmin(
                        request,
                        bootstrapSecret
                );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(response);
    }


    // LOGIN

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,

            @CookieValue(
                    name = DeviceCookieService.COOKIE_NAME,
                    required = false
            ) String deviceCookie,

            HttpServletRequest httpRequest) {

        AuthResult result = authService.login(
                request,
                httpRequest.getRemoteAddr(),
                deviceCookie
        );

        return buildAuthResponse(
                result,
                deviceCookieService.create(result.response().user().id())
        );
    }


    // REFRESH ACCESS TOKEN

    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(
            @CookieValue(
                    name = "${app.auth.cookie-name}",
                    required = false
            ) String refreshToken,

            HttpServletRequest request) {

        AuthResult result = authService.refresh(
                refreshToken,
                request.getRemoteAddr()
        );

        return buildAuthResponse(result);
    }


    // LOGOUT

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(
                    name = "${app.auth.cookie-name}",
                    required = false
            ) String refreshToken) {

        authService.logout(refreshToken);

        return ResponseEntity.noContent()
                .header(
                        HttpHeaders.SET_COOKIE,
                        clearRefreshCookie().toString()
                )
                .cacheControl(CacheControl.noStore())
                .build();
    }


    // REVOKE CURRENT USER SESSION

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(
            @AuthenticationPrincipal
            AuthenticatedUser user) {

        authService.logoutByUserId(user.userId());

        return ResponseEntity.noContent()
                .header(
                        HttpHeaders.SET_COOKIE,
                        clearRefreshCookie().toString()
                )
                .cacheControl(CacheControl.noStore())
                .build();
    }


    // CURRENT USER DETAILS

    @GetMapping("/me")
    public ResponseEntity<UserResponse> getCurrentUser(
            @AuthenticationPrincipal
            AuthenticatedUser user) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        authService.getCurrentUser(
                                user.userId()
                        )
                );
    }


    private ResponseEntity<LoginResponse> buildAuthResponse(
            AuthResult result,
            ResponseCookie... otherCookies) {

        ResponseCookie cookie = createRefreshCookie(
                result.refreshToken(),
                result.refreshTokenExpiresAt()
        );

        HttpHeaders cookies = new HttpHeaders();
        cookies.add(HttpHeaders.SET_COOKIE, cookie.toString());

        for (ResponseCookie other : otherCookies) {
            cookies.add(HttpHeaders.SET_COOKIE, other.toString());
        }

        return ResponseEntity.ok()
                .headers(cookies)
                .cacheControl(CacheControl.noStore())
                .body(result.response());
    }


    private ResponseCookie createRefreshCookie(
            String refreshToken,
            LocalDateTime expiresAt) {

        long remainingSeconds = Math.max(
                0,
                Duration.between(
                        LocalDateTime.now(),
                        expiresAt
                ).toSeconds()
        );

        return ResponseCookie
                .from(cookieName, refreshToken)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api/auth")
                .maxAge(Duration.ofSeconds(remainingSeconds))
                .build();
    }


    private ResponseCookie clearRefreshCookie() {

        return ResponseCookie
                .from(cookieName, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/api/auth")
                .maxAge(Duration.ZERO)
                .build();
    }
}