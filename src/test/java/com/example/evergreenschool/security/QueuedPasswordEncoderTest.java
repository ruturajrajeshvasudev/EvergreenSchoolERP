package com.example.evergreenschool.security;

import com.example.evergreenschool.exception.TooManyRequestsException;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class QueuedPasswordEncoderTest {

    @Test
    void whoWaitsTooLongIsAskedToTryAgainAndThePlaceIsGivenBack() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        PasswordEncoder slow = mock(PasswordEncoder.class);
        when(slow.matches(any(), any())).thenAnswer(call -> {
            started.countDown();
            finish.await();
            return true;
        });
        var encoder = new QueuedPasswordEncoder(slow, 1, 0);

        var first = CompletableFuture.supplyAsync(() -> encoder.matches("a", "b"));
        started.await();
        assertThrows(TooManyRequestsException.class, () -> encoder.matches("a", "b"));

        finish.countDown();
        assertTrue(first.get());
        assertTrue(encoder.matches("a", "b"));
    }
}
