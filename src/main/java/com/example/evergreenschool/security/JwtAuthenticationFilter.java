package com.example.evergreenschool.security;

import com.example.evergreenschool.repository.UserRepository;
import com.example.evergreenschool.repository.projection.AuthenticatedUserProjection;
import com.example.evergreenschool.service.CommonExceptionCaptureService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@RequiredArgsConstructor
public class JwtAuthenticationFilter
        extends OncePerRequestFilter {

    // All that somebody with a temporary password can do. Login, logout and refresh do
    // not come here.
    private static final Set<String> ALLOWED_WITH_TEMPORARY_PASSWORD = Set.of(
            "GET /api/v1/users/me",
            "PUT /api/v1/users/me/password",
            "GET /api/auth/me",
            "POST /api/auth/logout-all"
    );

    private final JwtService jwtService;

    private final UserRepository userRepository;

    private final CommonExceptionCaptureService exceptionCapture;

    private final ApiRateLimiter rateLimiter;


    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String authorization =
                request.getHeader("Authorization");

        if (authorization == null
                || !authorization.startsWith("Bearer ")
                || SecurityContextHolder.getContext()
                .getAuthentication() != null) {

            filterChain.doFilter(request, response);
            return;
        }

        String token = authorization.substring(7);

        JwtService.AccessToken accessToken;

        try {

            accessToken = jwtService.readAccessToken(token);

        } catch (JwtException | IllegalArgumentException ex) {

            log.debug("Invalid or expired token. reason={}",
                    ex.getClass().getSimpleName());

            SecurityContextHolder.clearContext();

            filterChain.doFilter(request, response);
            return;
        }

        // Before the DB call, so that a flood of calls does not reach the database
        if (!rateLimiter.allowUser(accessToken, request, response)) {
            return;
        }

        Long userId = accessToken.userId();

        // Only one DB call
        List<AuthenticatedUserProjection> rows;

        try {

            rows = userRepository.findAuthenticatedUser(
                    userId, accessToken.sessionVersion());

        } catch (DataAccessException | TransactionException ex) {

            log.error("Could not check the user. userId={}", userId, ex);

            exceptionCapture.capture(
                    ex,
                    request.getMethod() + " " + request.getRequestURI(),
                    userId
            );

            response.setStatus(503);
            response.setContentType("application/json");
            response.getWriter().write(
                    "{\"message\":\"The service is temporarily unavailable. "
                            + "Please try again later.\"}"
            );
            return;
        }

        if (!rows.isEmpty()) {

            AuthenticatedUserProjection user =
                    rows.get(0);

            if (user.getMustChangePassword() != 0
                    && !ALLOWED_WITH_TEMPORARY_PASSWORD.contains(
                    request.getMethod() + " " + request.getServletPath())) {

                log.info("Refused until the password is changed. userId={}", userId);

                response.setStatus(403);
                response.setContentType("application/json");
                response.getWriter().write(
                        "{\"message\":\"Please choose your own password first.\"}"
                );
                return;
            }

            boolean itAdmin = AuthenticatedUser.isItAdmin(
                    user.getUsername(),
                    user.getSchoolId()
            );

            AuthenticatedUser principal =
                    new AuthenticatedUser(
                            user.getUserId(),
                            user.getUsername(),
                            user.getSchoolId(),
                            itAdmin
                    );

            var authorities = itAdmin
                    ? Set.of(new SimpleGrantedAuthority("IT_ADMIN"))
                    : moduleAuthorities(rows);

            var authentication =
                    new UsernamePasswordAuthenticationToken(
                            principal,
                            null,
                            authorities
                    );

            var context =
                    SecurityContextHolder.createEmptyContext();

            context.setAuthentication(authentication);

            SecurityContextHolder.setContext(context);

        } else {

            log.info("Token refused: logged out, inactive user or inactive school. userId={}",
                    userId);
        }

        filterChain.doFilter(request, response);
    }


    // MODULE:<key> for every module of the user's roles. The prefix keeps a module
    // key from ever being read as IT_ADMIN. SCHOOL_HAS:HRMS is for every employee
    // of a school that has purchased HRMS, also without a role, and TIMETABLE_MGMT
    // and EXAMINATION work the same way. SUPER_ADMIN is for the fixed role of that name,
    // whatever its modules are.

    private Set<SimpleGrantedAuthority> moduleAuthorities(
            List<AuthenticatedUserProjection> rows) {

        Set<SimpleGrantedAuthority> authorities = new HashSet<>();

        for (AuthenticatedUserProjection row : rows) {

            if (row.getModuleKey() != null) {

                authorities.add(new SimpleGrantedAuthority(
                        "MODULE:" + row.getModuleKey()
                ));
            }

            if (row.getSuperAdmin() != 0) {
                authorities.add(new SimpleGrantedAuthority("SUPER_ADMIN"));
            }
        }

        if (rows.get(0).getHrmsEnabled() != 0) {
            authorities.add(new SimpleGrantedAuthority("SCHOOL_HAS:HRMS"));
        }

        if (rows.get(0).getTimetableEnabled() != 0) {
            authorities.add(new SimpleGrantedAuthority("SCHOOL_HAS:TIMETABLE_MGMT"));
        }

        if (rows.get(0).getExaminationEnabled() != 0) {
            authorities.add(new SimpleGrantedAuthority("SCHOOL_HAS:EXAMINATION"));
        }

        return authorities;
    }


    @Override
    protected boolean shouldNotFilter(
            HttpServletRequest request) {

        String path = request.getServletPath();

        return switch (path) {
            case "/api/auth/register",
                 "/api/auth/login",
                 "/api/auth/refresh",
                 "/api/auth/logout",
                 "/api/auth/csrf" -> true;

            default -> false;
        };
    }
}