package com.example.evergreenschool.service.impl;

import com.example.evergreenschool.repository.CommonExceptionCaptureRepository;
import com.example.evergreenschool.security.AuthenticatedUser;
import com.example.evergreenschool.service.CommonExceptionCaptureService;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.DisconnectedClientHelper;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Saves exceptions on one background thread. The answer to the user never waits
 * for it, and it does not share the transaction that failed.
 *
 * When very many errors happen at once, for example because of a broken query,
 * the ones over the limits are only written to the log file. This protects the
 * database and its disk.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CommonExceptionCaptureServiceImpl
        implements CommonExceptionCaptureService {

    static final int MAX_WAITING = 100;
    static final int MAX_PER_MINUTE = 20;
    static final int MAX_API_LENGTH = 300;
    static final int MAX_NAME_LENGTH = 255;

    // Always fits into the TEXT column, also with 4 bytes per character
    static final int MAX_TRACE_LENGTH = 16_000;

    // Login tokens, password hashes, and the value in MySQL's "Duplicate entry"
    // message, which can be an email address or a token
    private static final Pattern PRIVATE_VALUES = Pattern.compile(
            "eyJ[\\w-]+\\.[\\w-]+\\.[\\w-]*"
                    + "|\\$2[aby]\\$\\d\\d\\$[./\\w]{53}"
                    + "|(?<=Duplicate entry ').*(?=' for key)");

    private final CommonExceptionCaptureRepository repository;

    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(
            1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(MAX_WAITING),
            Thread.ofPlatform().name("exception-capture").daemon().factory());

    // Used only by the writer thread
    private long minuteStart = System.nanoTime();
    private int savedThisMinute;


    @Override
    public void capture(Throwable exception, HttpServletRequest request) {

        // The person closed the page before the answer was sent. Not an error.
        if (DisconnectedClientHelper.isClientDisconnectedException(exception)) {
            return;
        }

        // Without the query string and the body, which can hold private data
        capture(exception,
                request.getMethod() + " " + request.getRequestURI(),
                loggedInUserId());
    }


    @Override
    public void capture(Throwable exception, String source, Long userId) {

        LocalDateTime occurredAt =
                LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);

        try {
            writer.execute(() -> save(exception, source, userId, occurredAt));
        } catch (RejectedExecutionException ex) {
            log.warn("Exception not saved, too many are waiting. api={}", source);
        }
    }


    private void save(
            Throwable exception, String source, Long userId, LocalDateTime occurredAt) {

        try {

            if (limitReached()) {
                log.warn("Exception not saved, more than {} in a minute. api={}",
                        MAX_PER_MINUTE, source);
                return;
            }

            repository.insert(
                    userId,
                    cut(source, MAX_API_LENGTH),
                    cut(exceptionName(exception), MAX_NAME_LENGTH),
                    stackTrace(exception),
                    occurredAt
            );

        } catch (Exception | StackOverflowError ex) {

            // For example, the database is down. The original exception is in the
            // log file already.
            log.warn("Exception could not be saved. api={}, reason={}",
                    source, ex.toString());
        }
    }


    private boolean limitReached() {

        long now = System.nanoTime();

        if (now - minuteStart >= Duration.ofMinutes(1).toNanos()) {
            minuteStart = now;
            savedThisMinute = 0;
        }

        return ++savedThisMinute > MAX_PER_MINUTE;
    }


    private static Long loggedInUserId() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        return authentication != null
                && authentication.getPrincipal() instanceof AuthenticatedUser user
                ? user.userId()
                : null;
    }


    // These two only wrap the real exception, so their name says nothing

    private static String exceptionName(Throwable exception) {

        boolean wrapper = exception instanceof ResponseStatusException
                || exception instanceof ServletException;

        return wrapper && exception.getCause() != null
                ? exception.getCause().getClass().getName()
                : exception.getClass().getName();
    }


    // A long one keeps two parts: the start, which says what failed, and the last
    // "Caused by", which says why

    static String stackTrace(Throwable exception) {

        StringWriter text = new StringWriter();
        exception.printStackTrace(new PrintWriter(text, true));

        String trace = PRIVATE_VALUES.matcher(text.toString()).replaceAll("<hidden>");

        if (trace.length() <= MAX_TRACE_LENGTH) {
            return trace;
        }

        String gap = "\n\t... part removed ...\n";
        int half = (MAX_TRACE_LENGTH - gap.length()) / 2;

        int secondPart = trace.length() - half;
        int lastCause = trace.lastIndexOf("\nCaused by: ") + 1;

        if (lastCause > half) {
            secondPart = Math.min(secondPart, lastCause);
        }

        return trace.substring(0, half) + gap
                + trace.substring(secondPart, secondPart + half);
    }


    private static String cut(String text, int maxLength) {
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }


    // Saves the waiting ones before the application stops

    @PreDestroy
    void finish() throws InterruptedException {
        writer.shutdown();
        if (!writer.awaitTermination(5, TimeUnit.SECONDS)) {
            log.warn("Stopped with {} exceptions not saved", writer.getQueue().size());
        }
    }
}
