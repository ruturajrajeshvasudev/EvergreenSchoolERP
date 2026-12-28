package com.example.evergreenschool.security;

import com.example.evergreenschool.config.RateLimitProperties;
import com.example.evergreenschool.exception.TooManyRequestsException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * The limits that need no knowledge of the API: per logged-in user, and per IP
 * address for calls without a login. Each method answers 429 itself and returns
 * false when the limit is reached.
 */
@Slf4j
@Component
public class ApiRateLimiter {

    private final RateLimiter userLimiter;

    private final RateLimiter anonymousIpLimiter;

    private final RateLimiter loginIpLimiter;


    public ApiRateLimiter(RateLimitProperties properties) {

        this.userLimiter = new RateLimiter(properties.user());
        this.anonymousIpLimiter = new RateLimiter(properties.anonymousIp());
        this.loginIpLimiter = new RateLimiter(properties.loginIp());
    }


    // The session version changes at logout. So somebody who still has an old
    // token cannot use up the calls of the user's new login.

    public boolean allowUser(
            JwtService.AccessToken token,
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {

        return allow(userLimiter, "user",
                token.userId() + ":" + token.sessionVersion(), request, response);
    }


    public boolean allowAnonymous(
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {

        String ip = ClientAddress.key(request.getRemoteAddr());

        return allow(anonymousIpLimiter, "anonymous-ip", ip, request, response)
                && (!"/api/auth/login".equals(request.getServletPath())
                || allow(loginIpLimiter, "login-ip", ip, request, response));
    }


    private boolean allow(
            RateLimiter limiter, String limitName, String key,
            HttpServletRequest request, HttpServletResponse response) throws IOException {

        RateLimiter.Result result = limiter.tryAcquire(key);

        if (result.allowed()) {
            return true;
        }

        if (result.firstRefusal()) {
            log.warn("Rate limit reached. limit={}, key={}, method={}, path={}",
                    limitName, key, request.getMethod(), request.getRequestURI());
        }

        long seconds = result.retryAfterSeconds();

        response.setStatus(429);
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(seconds));
        response.setContentType("application/json");
        response.getWriter().write("{\"message\":\""
                + TooManyRequestsException.message("Too many requests.", seconds)
                + "\"}");

        return false;
    }
}
