package com.example.evergreenschool.config;

import com.example.evergreenschool.repository.UserRepository;
import com.example.evergreenschool.security.AnonymousRateLimitFilter;
import com.example.evergreenschool.security.ApiRateLimiter;
import com.example.evergreenschool.security.ExceptionCaptureFilter;
import com.example.evergreenschool.security.JwtAuthenticationFilter;
import com.example.evergreenschool.security.JwtService;
import com.example.evergreenschool.service.CommonExceptionCaptureService;
import jakarta.servlet.DispatcherType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;
import java.util.Set;

@Slf4j
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Value("${app.cors.allowed-origin}")
    private String allowedOrigin;

    @Value("${app.auth.cookie-secure}")
    private boolean cookieSecure;


    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtService jwtService,
            UserRepository userRepository,
            CommonExceptionCaptureService exceptionCapture,
            ApiRateLimiter rateLimiter) throws Exception {

        JwtAuthenticationFilter jwtFilter =
                new JwtAuthenticationFilter(
                        jwtService,
                        userRepository,
                        exceptionCapture,
                        rateLimiter
                );

        CookieCsrfTokenRepository csrfRepository =
                CookieCsrfTokenRepository.withHttpOnlyFalse();

        csrfRepository.setCookieCustomizer(cookie ->
                cookie.secure(cookieSecure)
                        .sameSite("Strict")
                        .path("/")
        );

        http

                .cors(cors ->
                        cors.configurationSource(
                                corsConfigurationSource()
                        )
                )

                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfRepository)
                        .csrfTokenRequestHandler(
                                new CsrfTokenRequestAttributeHandler()
                        )
                        .requireCsrfProtectionMatcher(request ->
                                "POST".equalsIgnoreCase(request.getMethod())
                                        && Set.of(
                                        "/api/auth/login",
                                        "/api/auth/logout",
                                        "/api/auth/refresh"
                                ).contains(request.getServletPath())
                        )
                )

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .formLogin(AbstractHttpConfigurer::disable)

                .httpBasic(AbstractHttpConfigurer::disable)

                .logout(AbstractHttpConfigurer::disable)

                .requestCache(AbstractHttpConfigurer::disable)

                .authorizeHttpRequests(auth -> auth

                        // The original request was already checked. Without
                        // this, every error would turn into a 401.
                        .dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()

                        .requestMatchers(
                                HttpMethod.OPTIONS, "/**"
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/auth/csrf"
                        ).permitAll()

                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/auth/register",
                                "/api/auth/login",
                                "/api/auth/refresh",
                                "/api/auth/logout"
                        ).permitAll()

                        .requestMatchers(
                                "/api/auth/me",
                                "/api/auth/logout-all"
                        ).authenticated()

                        .anyRequest().authenticated()
                )

                .exceptionHandling(exception -> exception

                        .authenticationEntryPoint(
                                (request, response, ex) -> {
                                    log.debug("Not logged in. method={}, path={}",
                                            request.getMethod(),
                                            request.getRequestURI());
                                    response.setStatus(401);
                                    response.setContentType(
                                            "application/json"
                                    );
                                    response.getWriter().write(
                                            """
                                                    {"message":"Unauthorized"}
                                                    """
                                    );
                                }
                        )

                        .accessDeniedHandler(
                                (request, response, ex) -> {
                                    log.warn("Access denied. method={}, path={}, reason={}",
                                            request.getMethod(),
                                            request.getRequestURI(),
                                            ex.getClass().getSimpleName());
                                    response.setStatus(403);
                                    response.setContentType(
                                            "application/json"
                                    );
                                    response.getWriter().write(
                                            ex instanceof CsrfException
                                                    ? """
                                                    {"message":"Missing or invalid CSRF token"}
                                                    """
                                                    : """
                                                    {"message":"Access denied"}
                                                    """
                                    );
                                }
                        )
                )

                // After SecurityContextHolderFilter, so that the user is still known
                .addFilterAfter(
                        new ExceptionCaptureFilter(exceptionCapture),
                        SecurityContextHolderFilter.class
                )

                .addFilterBefore(
                        jwtFilter,
                        UsernamePasswordAuthenticationFilter.class
                )

                // After the login check, to know which calls have no login
                .addFilterAfter(
                        new AnonymousRateLimitFilter(rateLimiter),
                        JwtAuthenticationFilter.class
                );

        return http.build();
    }


    @Bean
    public CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration config =
                new CorsConfiguration();

        config.setAllowedOrigins(
                List.of(allowedOrigin)
        );

        config.setAllowedMethods(
                List.of(
                        "GET",
                        "POST",
                        "PUT",
                        "PATCH",
                        "DELETE",
                        "OPTIONS"
                )
        );

        config.setAllowedHeaders(
                List.of(
                        "Authorization",
                        "Content-Type",
                        "X-XSRF-TOKEN",
                        "X-Bootstrap-Secret"
                )
        );

        // So that the UI can show how long to wait
        config.setExposedHeaders(
                List.of(HttpHeaders.RETRY_AFTER)
        );

        config.setAllowCredentials(true);

        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", config);

        return source;
    }
}