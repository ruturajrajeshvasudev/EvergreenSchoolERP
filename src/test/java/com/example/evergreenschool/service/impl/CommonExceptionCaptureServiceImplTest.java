package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.repository.CommonExceptionCaptureRepository;
import com.example.evergreenschool.security.AuthenticatedUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class CommonExceptionCaptureServiceImplTest {

    private final CommonExceptionCaptureRepository repository =
            mock(CommonExceptionCaptureRepository.class);

    private final CommonExceptionCaptureServiceImpl service =
            new CommonExceptionCaptureServiceImpl(repository);

    private final MockHttpServletRequest request =
            new MockHttpServletRequest("GET", "/api/v1/modules");

    @AfterEach
    void logOut() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void savesTheUserTheApiAndTheRealException() throws Exception {

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        new AuthenticatedUser(7L, "asha", 1L, false), null, List.of()));
        request.setQueryString("token=secret");

        service.capture(new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR, "Try again",
                new IllegalStateException("real reason")), request);
        service.finish();

        verify(repository).insert(
                eq(7L), eq("GET /api/v1/modules"),
                eq("java.lang.IllegalStateException"),
                contains("Caused by: java.lang.IllegalStateException: real reason"), any());
    }

    @Test
    void savesWithoutAUserWhenNobodyIsLoggedIn() throws Exception {
        service.capture(new IllegalStateException(), request);
        service.finish();
        verify(repository).insert(isNull(), any(), any(), any(), any());
    }

    @Test
    void ignoresAClosedConnection() throws Exception {
        service.capture(new IOException("Broken pipe"), request);
        service.finish();
        verifyNoInteractions(repository);
    }

    @Test
    void aFailedSaveBreaksNothing() throws Exception {
        doThrow(new DataAccessResourceFailureException("down")).doNothing()
                .when(repository).insert(any(), any(), any(), any(), any());

        service.capture(new IllegalStateException(), request);
        service.capture(new IllegalStateException(), request);
        service.finish();

        verify(repository, times(2)).insert(any(), any(), any(), any(), any());
    }

    @Test
    void aSlowDatabaseNeverHoldsTheCaller() throws Exception {

        CountDownLatch databaseAnswers = new CountDownLatch(1);
        doAnswer(call -> {
            databaseAnswers.await();
            return null;
        }).when(repository).insert(any(), any(), any(), any(), any());

        // Would hang here if capture waited
        for (int i = 0; i < 1000; i++) {
            service.capture(new IllegalStateException(), request);
        }

        databaseAnswers.countDown();
        service.finish();

        verify(repository, times(CommonExceptionCaptureServiceImpl.MAX_PER_MINUTE))
                .insert(any(), any(), any(), any(), any());
    }

    @Test
    void cutsLongValuesButKeepsTheCause() {

        StackTraceElement[] frames = new StackTraceElement[1000];
        java.util.Arrays.fill(frames, new StackTraceElement("some.long.ClassName", "method", "File.java", 1));
        Exception exception = new IllegalStateException("outer", new IllegalArgumentException("inner"));
        exception.setStackTrace(frames);

        String trace = CommonExceptionCaptureServiceImpl.stackTrace(exception);

        assertTrue(trace.length() <= CommonExceptionCaptureServiceImpl.MAX_TRACE_LENGTH);
        assertTrue(trace.startsWith("java.lang.IllegalStateException: outer"));
        assertTrue(trace.contains("Caused by: java.lang.IllegalArgumentException: inner"));
    }

    @Test
    void hidesTokensPasswordHashesAndDuplicateValues() {

        String trace = CommonExceptionCaptureServiceImpl.stackTrace(new IllegalStateException(
                "eyJhbGciOi.eyJzdWIi.abc-_1 "
                        + "$2a$12$" + "a".repeat(53)
                        + " Duplicate entry 'o'neil@x.com' for key 'users.email'"));

        assertEquals("java.lang.IllegalStateException: <hidden> <hidden> "
                + "Duplicate entry '<hidden>' for key 'users.email'", trace.lines().findFirst().orElseThrow());
        assertFalse(trace.contains("o'neil"));
    }
}
