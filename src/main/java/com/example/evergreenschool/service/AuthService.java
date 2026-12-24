package com.example.evergreenschool.service;

import com.example.evergreenschool.domain.UserStatus;
import com.example.evergreenschool.dto.*;
import com.example.evergreenschool.entity.User;
import com.example.evergreenschool.repository.UserRepository;
import com.example.evergreenschool.security.JwtService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;

@Service
public class AuthService {

    private final UserRepository userRepository;

    private final PasswordEncoder passwordEncoder;

    private final JwtService jwtService;

    private final RefreshTokenService refreshTokenService;

    private final String bootstrapSecret;

    private final String dummyPasswordHash;


    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,

            @Value("${app.auth.bootstrap-secret}")
            String bootstrapSecret) {

        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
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
                userRepository.findByUsername(username)
                        .orElseThrow()
        );
    }


    // LOGIN

    @Transactional
    public AuthResult login(LoginRequest request, String ipAddress) {

        validatePasswordLength(request.password());

        String username = request.username().trim();

        // DB Call 1: Fetch and lock active user
        Optional<User> optionalUser = userRepository.findActiveUserByUsernameForUpdate(username);

        String storedHash = optionalUser.map(User::getPasswordHash).orElse(dummyPasswordHash);

        boolean passwordMatches = passwordEncoder.matches(
                request.password(),
                storedHash
        );

        if (optionalUser.isEmpty() || !passwordMatches) {
            throw invalidCredentials();
        }

        User user = optionalUser.get();

        LocalDateTime lastLogin = LocalDateTime.now()
                .truncatedTo(ChronoUnit.MICROS);

        // DB Call 2: Update last login
        int updatedRows = userRepository.updateLastLogin(
                user.getId(),
                lastLogin
        );

        if (updatedRows != 1) {
            throw invalidCredentials();
        }

        // DB Call 3: Insert or override refresh token
        RefreshTokenResult refreshToken =
                refreshTokenService.createRefreshToken(
                        user.getId(),
                        ipAddress
                );

        // Build response without another database call
        UserResponse userResponse = new UserResponse(
                user.getId(),
                user.getSchoolId(),
                user.getFirstName(),
                user.getLastName(),
                user.getUsername(),
                user.getEmail(),
                user.getMobile(),
                user.getStatus(),
                lastLogin,
                user.getCreatedBy(),
                user.getModifiedBy(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );

        String accessToken =
                jwtService.generateAccessToken(user);

        LoginResponse loginResponse = new LoginResponse(
                accessToken,
                "Bearer",
                jwtService.getExpirationInSeconds(),
                userResponse
        );

        return new AuthResult(
                loginResponse,
                refreshToken.refreshToken(),
                refreshToken.expiresAt()
        );
    }

    // REFRESH ACCESS TOKEN

    @Transactional
    public AuthResult refresh(
            String rawRefreshToken,
            String ipAddress) {

        RefreshTokenResult rotatedToken =
                refreshTokenService.rotateRefreshToken(
                        rawRefreshToken,
                        ipAddress
                );

        User user = userRepository
                .findActiveRecordById(rotatedToken.userId())
                .orElseThrow(this::invalidCredentials);

        if (user.getStatus() != UserStatus.ACTIVE) {

            throw invalidCredentials();
        }

        return buildAuthResult(user, rotatedToken);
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
    }


    // CURRENT AUTHENTICATED USER

    @Transactional(readOnly = true)
    public UserResponse getCurrentUser(Long userId) {

        User user = userRepository
                .findActiveRecordById(userId)
                .orElseThrow(this::invalidCredentials);

        if (user.getStatus() != UserStatus.ACTIVE) {

            throw invalidCredentials();
        }

        return UserResponse.from(user);
    }


    private AuthResult buildAuthResult(
            User user,
            RefreshTokenResult refreshToken) {

        String accessToken =
                jwtService.generateAccessToken(user);

        LoginResponse loginResponse = new LoginResponse(
                accessToken,
                "Bearer",
                jwtService.getExpirationInSeconds(),
                UserResponse.from(user)
        );

        return new AuthResult(
                loginResponse,
                refreshToken.refreshToken(),
                refreshToken.expiresAt()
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