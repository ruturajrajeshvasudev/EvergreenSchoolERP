package com.example.evergreenschool.service;

import com.example.evergreenschool.dto.LoginRequest;
import com.example.evergreenschool.repository.RefreshTokenRepository;
import com.example.evergreenschool.repository.UserRepository;
import com.example.evergreenschool.security.DeviceCookieService;
import com.example.evergreenschool.security.JwtService;
import com.example.evergreenschool.security.PasswordAttemptLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RefreshTokenTest {

    private static final String TOKEN = "a".repeat(43);

    private final UserRepository users = mock(UserRepository.class);
    private final RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final RefreshTokenService tokenService = new RefreshTokenService(tokens, 1000);

    private final AuthService service = new AuthService(
            users, mock(PasswordEncoder.class), mock(JwtService.class), tokenService,
            mock(PasswordAttemptLimiter.class), mock(DeviceCookieService.class), transactions, "");

    @Test
    void aTokenThatWasAlreadyExchangedEndsTheSession() {
        assertRefused(TOKEN);
        verify(tokens).revokeReusedToken(tokenService.hashToken(TOKEN));

        // The exchange was over before, so its rollback cannot undo this
        verify(transactions, never()).rollback(any());
    }

    @Test
    void theExchangeIsUndoneForAnInactiveUserOrSchool() {
        when(tokens.rotateToken(eq(tokenService.hashToken(TOKEN)), any(), any())).thenReturn(1);
        when(users.findSessionAccount(any())).thenReturn(Optional.empty());
        assertRefused(TOKEN);
        verify(transactions).rollback(any());
        verify(tokens, never()).revokeReusedToken(any());
    }

    @Test
    void aBrokenTokenNeverReachesTheDatabase() {
        assertRefused(null);
        assertRefused("short");
        verifyNoInteractions(tokens, users);
    }

    @Test
    void passwordsAreNeverPartOfALog() {
        assertFalse(new LoginRequest("asha", "my secret").toString().contains("secret"));
    }

    private void assertRefused(String token) {
        assertEquals(401, assertThrows(ResponseStatusException.class,
                () -> service.refresh(token, "127.0.0.1")).getStatusCode().value());
    }
}
