package com.example.evergreenschool.security;

import com.example.evergreenschool.config.RateLimitProperties;
import com.example.evergreenschool.exception.TooManyRequestsException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Limits wrong passwords. An attempt is counted before the password is checked,
 * because the check is slow and many parallel guesses would pass otherwise. A
 * correct password takes it back.
 *
 * A browser that logged in to the account before has its own count. So other
 * people's wrong passwords cannot lock the owner out there.
 */
@Slf4j
@Component
public class PasswordAttemptLimiter {

    private static final String LOGIN = "Too many login attempts.";

    private final RateLimiter wrongPassword;

    private final RateLimiter wrongPasswordAccount;

    private final RateLimiter wrongPasswordIp;


    public PasswordAttemptLimiter(RateLimitProperties properties) {

        this.wrongPassword = new RateLimiter(properties.wrongPassword());
        this.wrongPasswordAccount = new RateLimiter(properties.wrongPasswordAccount());
        this.wrongPasswordIp = new RateLimiter(properties.wrongPasswordIp());
    }


    /**
     * @param account  the user, or the typed name when there is no such user, so
     *                 that both are limited in the same way
     * @param deviceId from DeviceCookieService, null for an unknown browser
     * @throws TooManyRequestsException when the limit is reached
     */
    public Attempt startLogin(String account, String ipAddress, String deviceId) {

        if (deviceId != null) {
            return start(LOGIN, "device:" + deviceId, Map.of());
        }

        String ip = ClientAddress.key(ipAddress);

        return start(LOGIN, "login:" + ip + ":" + account, Map.of(
                wrongPasswordAccount, account,
                wrongPasswordIp, ip
        ));
    }


    /** For the current password, which a stolen login could be used to guess. */
    public Attempt startPasswordChange(Long userId) {

        return start("Too many wrong passwords.", "change:" + userId, Map.of());
    }


    private Attempt start(String reason, String ownKey, Map<RateLimiter, String> shared) {

        // First, so that a caller who is refused here adds nothing to the others
        require(wrongPassword.tryAcquire(ownKey), reason);

        List<Runnable> undo = new ArrayList<>();
        undo.add(() -> wrongPassword.release(ownKey));

        shared.forEach((limiter, key) -> {

            RateLimiter.Result result = limiter.tryAcquire(key);

            if (!result.allowed()) {

                if (result.firstRefusal()) {
                    log.warn("Many wrong passwords. limit={}",
                            limiter == wrongPasswordAccount
                                    ? "wrong-password-account" : "wrong-password-ip");
                }

                undo.forEach(Runnable::run);
                require(result, reason);
            }

            undo.add(() -> limiter.release(key));
        });

        return new Attempt(undo, () -> wrongPassword.reset(ownKey));
    }


    private static void require(RateLimiter.Result result, String reason) {

        if (!result.allowed()) {
            throw new TooManyRequestsException(reason, result.retryAfterSeconds());
        }
    }


    /** Counts as a wrong password unless succeeded() or notChecked() is called. */
    public static final class Attempt {

        private final List<Runnable> undo;

        private final Runnable forgetEarlier;

        private Attempt(List<Runnable> undo, Runnable forgetEarlier) {
            this.undo = undo;
            this.forgetEarlier = forgetEarlier;
        }

        /** The password was correct. Earlier wrong ones of this caller are forgotten. */
        public void succeeded() {
            undo.forEach(Runnable::run);
            forgetEarlier.run();
        }

        /** The server was too busy to check the password. */
        public void notChecked() {
            undo.forEach(Runnable::run);
        }
    }
}
