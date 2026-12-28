package com.example.evergreenschool.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Runs after JwtAuthenticationFilter. Limits every call that did not turn out to
 * be from a logged-in user, also one with an invalid token.
 */
@RequiredArgsConstructor
public class AnonymousRateLimitFilter
        extends OncePerRequestFilter {

    private final ApiRateLimiter rateLimiter;


    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        if (SecurityContextHolder.getContext().getAuthentication() != null
                || rateLimiter.allowAnonymous(request, response)) {

            filterChain.doFilter(request, response);
        }
    }
}
