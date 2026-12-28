package com.example.evergreenschool.security;

import com.example.evergreenschool.service.CommonExceptionCaptureService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Captures what never reaches GlobalExceptionHandler, for example an error in
 * another filter. The exception itself continues unchanged.
 */
@RequiredArgsConstructor
public class ExceptionCaptureFilter
        extends OncePerRequestFilter {

    private final CommonExceptionCaptureService exceptionCapture;


    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        try {

            filterChain.doFilter(request, response);

        } catch (Exception | Error ex) {

            exceptionCapture.capture(ex, request);
            throw ex;
        }
    }
}
