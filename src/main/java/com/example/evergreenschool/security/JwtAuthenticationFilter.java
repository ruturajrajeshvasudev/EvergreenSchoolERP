package com.example.evergreenschool.security;

import com.example.evergreenschool.repository.UserRepository;
import com.example.evergreenschool.repository.projection.AuthenticatedUserProjection;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

@RequiredArgsConstructor
public class JwtAuthenticationFilter
        extends OncePerRequestFilter {

    private final com.example.evergreenschool.security.JwtService jwtService;

    private final UserRepository userRepository;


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

        Long userId;

        try {

            userId = jwtService.extractUserId(token);

        } catch (JwtException | IllegalArgumentException ex) {

            SecurityContextHolder.clearContext();

            filterChain.doFilter(request, response);
            return;
        }

        // Only one DB call
        Optional<AuthenticatedUserProjection> optionalUser =
                userRepository.findAuthenticatedUser(userId);

        if (optionalUser.isPresent()) {

            AuthenticatedUserProjection user =
                    optionalUser.get();

            AuthenticatedUser principal =
                    new AuthenticatedUser(
                            user.getUserId(),
                            user.getUsername(),
                            user.getSchoolId()
                    );

            var authorities =
                    user.getSchoolId() == null
                            && "root".equals(user.getUsername())

                            ? List.of(new SimpleGrantedAuthority("IT_ADMIN"))
                            : List.<SimpleGrantedAuthority>of();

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
        }

        filterChain.doFilter(request, response);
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