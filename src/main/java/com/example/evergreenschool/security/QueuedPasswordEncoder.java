package com.example.evergreenschool.security;

import com.example.evergreenschool.exception.TooManyRequestsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Checking a password keeps one processor busy for about a quarter of a second, on
 * purpose. When a whole school logs in at the same moment, the logins wait here for
 * each other, and do not slow down everybody else.
 */
public class QueuedPasswordEncoder implements PasswordEncoder {

    private static final int RETRY_AFTER_SECONDS = 5;

    private final PasswordEncoder encoder;

    private final Semaphore places;

    private final int maxWaitSeconds;

    public QueuedPasswordEncoder(PasswordEncoder encoder, int parallel, int maxWaitSeconds) {
        this.encoder = encoder;
        this.places = new Semaphore(parallel, true);
        this.maxWaitSeconds = maxWaitSeconds;
    }

    @Override
    public String encode(CharSequence rawPassword) {
        return inQueue(() -> encoder.encode(rawPassword));
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        return inQueue(() -> encoder.matches(rawPassword, encodedPassword));
    }

    private <T> T inQueue(Supplier<T> work) {

        try {

            if (!places.tryAcquire(maxWaitSeconds, TimeUnit.SECONDS)) {
                throw busy();
            }

        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw busy();
        }

        try {
            return work.get();
        } finally {
            places.release();
        }
    }

    private static TooManyRequestsException busy() {
        return new TooManyRequestsException(
                "Many people are logging in right now.", RETRY_AFTER_SECONDS);
    }
}
