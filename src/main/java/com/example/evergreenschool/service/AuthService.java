package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.exception.TooManyRequestsException;
import com.example.evergreenschool.repository.UserRepository;
import com.example.evergreenschool.repository.projection.UserAccountProjection;
import com.example.evergreenschool.security.DeviceCookieService;
import com.example.evergreenschool.security.JwtService;
import com.example.evergreenschool.security.PasswordAttemptLimiter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;

@Slf4j
@Service
public class AuthService {

    private final UserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    private final JwtService jwtService;

    private final RefreshTokenService refreshTokenService;

    private final PasswordAttemptLimiter attemptLimiter;

    private final DeviceCookieService deviceCookieService;

    private final TransactionTemplate transactionTemplate;

    private final String bootstrapSecret;

    private final String dummyPasswordHash;


    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,
            PasswordAttemptLimiter attemptLimiter,
            DeviceCookieService deviceCookieService,
            PlatformTransactionManager transactionManager,

            @Value("${app.auth.bootstrap-secret}")
            String bootstrapSecret) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.attemptLimiter = attemptLimiter;
        this.deviceCookieService = deviceCookieService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.bootstrapSecret = bootstrapSecret;

        this.dummyPasswordHash =
                passwordEncoder.encode(
                        java.util.UUID.randomUUID().toString()
                );
    }


    // INITIAL IT ADMIN REGISTRATION

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public UserResponse registerAdmin(
            AdminRegistrationRequest request,
            String providedSecret) {

        validateBootstrapSecret(providedSecret);

        if (userRepository.countGlobalUsers() > 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Initial admin registration already completed"
            );
        }

        String username = request.username().trim();

        if (userRepository.existsByUsername(username) > 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Username already exists"
            );
        }

        validatePasswordLength(request.password());

        String passwordHash =
                passwordEncoder.encode(request.password());

        try {

            userRepository.createUser(
                    null,
                    request.firstName().trim(),
                    request.lastName().trim(),
                    username,
                    null,
                    null,
                    passwordHash,
                    null
            );

        } catch (DataIntegrityViolationException exception) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Registration could not be completed"
            );
        }

        return UserResponse.from(
                userRepository.findAccountByUsername(username)
                        .orElseThrow()
        );
    }


    // LOGIN

    // The password check is slow on purpose, so it runs without holding
    // a database connection or a lock on the user

    public AuthResult login(
            LoginRequest request,
            String ipAddress,
            String deviceCookie) {

        validatePasswordLength(request.password());

        String username = request.username().trim();

        // DB Call 1: Fetch active user of an active school
        Optional<UserAccountProjection> optionalUser =
                userRepository.findLoginAccount(username);

        // The user ID and not the typed name, because MySQL finds the same user
        // for "root", "ROOT" and "röot", and each would get its own attempts
        Long userId = optionalUser.map(UserAccountProjection::getId).orElse(null);

        PasswordAttemptLimiter.Attempt attempt = attemptLimiter.startLogin(
                userId != null
                        ? "user:" + userId
                        : "unknown:" + username.toLowerCase(Locale.ROOT),
                ipAddress,
                userId != null
                        ? deviceCookieService.findDeviceId(deviceCookie, userId)
                        : null
        );

        String storedHash = optionalUser.map(UserAccountProjection::getPasswordHash).orElse(dummyPasswordHash);

        boolean passwordMatches;

        try {

            passwordMatches = passwordEncoder.matches(request.password(), storedHash);

        } catch (TooManyRequestsException ex) {
            attempt.notChecked();
            throw ex;
        }

        if (optionalUser.isEmpty() || !passwordMatches) {

            log.warn("Login failed. userId={}, ip={}",
                    userId, ipAddress);

            throw invalidCredentials();
        }

        attempt.succeeded();

        UserAccountProjection user = optionalUser.get();

        LocalDateTime lastLogin = LocalDateTime.now()
                .truncatedTo(ChronoUnit.MICROS);

        RefreshTokenResult refreshToken = transactionTemplate.execute(status -> {

            // DB Call 2: Update last login
            int updatedRows = userRepository.updateLastLogin(
                    user.getId(),
                    user.getPasswordHash(),
                    lastLogin
            );

            if (updatedRows != 1) {
                throw invalidCredentials();
            }

            // DB Call 3: Insert or override refresh token
            return refreshTokenService.createRefreshToken(
                    user.getId(),
                    ipAddress
            );
        });

        log.info("Login successful. userId={}, schoolId={}, ip={}",
                user.getId(), user.getSchoolId(), ipAddress);

        // Build response without another database call
        UserResponse userResponse = UserResponse.from(user, lastLogin);

        return buildAuthResult(user, userResponse,
                refreshToken.refreshToken(), refreshToken.expiresAt());
    }

    // REFRESH ACCESS TOKEN

    // Not one transaction for all: ending a session because of a reused token must
    // be saved, although the request itself is refused

    public AuthResult refresh(
            String rawRefreshToken,
            String ipAddress) {

        refreshTokenService.validateTokenFormat(rawRefreshToken);

        Optional<AuthResult> result = transactionTemplate.execute(status ->
                refreshTokenService.rotateRefreshToken(rawRefreshToken, ipAddress)
                        .map(this::openSession));

        return result.orElseThrow(() -> {
            refreshTokenService.revokeIfReused(rawRefreshToken);
            return refreshTokenService.invalidTokenException();
        });
    }

    // Undoes the exchange of the token if the user or the school is not active

    private AuthResult openSession(String newRefreshToken) {

        UserAccountProjection user = userRepository
                .findSessionAccount(refreshTokenService.hashToken(newRefreshToken))
                .orElseThrow(refreshTokenService::invalidTokenException);

        return buildAuthResult(user, UserResponse.from(user), newRefreshToken,
                user.getSessionExpiresAt());
    }


    // LOGOUT

    @Transactional
    public void logout(String rawRefreshToken) {

        refreshTokenService.revokeByToken(rawRefreshToken);
    }


    // LOGOUT BY USER ID

    @Transactional
    public void logoutByUserId(Long userId) {

        refreshTokenService.revokeByUserId(userId);

        log.info("Logged out. userId={}", userId);
    }


    // CURRENT AUTHENTICATED USER

    public UserResponse getCurrentUser(Long userId) {

        UserAccountProjection user = userRepository
                .findActiveAccountById(userId)
                .orElseThrow(this::invalidCredentials);

        return UserResponse.from(user);
    }


    private AuthResult buildAuthResult(
            UserAccountProjection user,
            UserResponse userResponse,
            String refreshToken,
            LocalDateTime refreshTokenExpiresAt) {

        LoginResponse loginResponse = new LoginResponse(
                generateAccessToken(user),
                "Bearer",
                jwtService.getExpirationInSeconds(),
                userResponse
        );

        return new AuthResult(loginResponse, refreshToken, refreshTokenExpiresAt);
    }


    private String generateAccessToken(UserAccountProjection user) {

        return jwtService.generateAccessToken(
                user.getId(),
                user.getUsername(),
                user.getSchoolId(),
                user.getSessionVersion()
        );
    }


    private void validateBootstrapSecret(String providedSecret) {

        if (bootstrapSecret == null
                || bootstrapSecret.isBlank()
                || providedSecret == null
                || !MessageDigest.isEqual(
                bootstrapSecret.getBytes(
                        StandardCharsets.UTF_8
                ),
                providedSecret.getBytes(
                        StandardCharsets.UTF_8
                )
        )) {

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Registration is not authorized"
            );
        }
    }


    private void validatePasswordLength(String password) {

        if (password.getBytes(StandardCharsets.UTF_8)
                .length > 72) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password exceeds BCrypt's 72-byte limit"
            );
        }
    }


    private ResponseStatusException invalidCredentials() {

        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid credentials or inactive account"
        );
    }
}