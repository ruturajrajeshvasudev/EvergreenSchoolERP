package com.example.evergreenschool.api.support;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Writes down which status codes the tests really got from every API. The result is in
 * target/api-endpoint-coverage.tsv after the run.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class EndpointRecorder extends OncePerRequestFilter {

    private static final Map<String, Map<Integer, AtomicInteger>> CALLS = new ConcurrentHashMap<>();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(EndpointRecorder::write));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        chain.doFilter(request, response);
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (pattern != null) {
            record(request.getMethod() + " " + pattern, response.getStatus());
        }
    }

    /** For a call that was stopped before Spring knew which API it is, for example a 401. */
    public static void record(String endpoint, int status) {
        CALLS.computeIfAbsent(endpoint, key -> new ConcurrentHashMap<>())
                .computeIfAbsent(status, key -> new AtomicInteger()).incrementAndGet();
    }

    private static void write() {
        StringBuilder text = new StringBuilder("endpoint\tstatus\tcalls\n");
        new TreeMap<>(CALLS).forEach((endpoint, statuses) -> new TreeMap<>(statuses)
                .forEach((status, calls) -> text.append(endpoint).append('\t')
                        .append(status).append('\t').append(calls).append('\n')));
        try {
            Files.writeString(Path.of("target", "api-endpoint-coverage.tsv"), text);
        } catch (IOException ex) {
            System.err.println("The list of tested APIs could not be written: " + ex);
        }
    }
}
