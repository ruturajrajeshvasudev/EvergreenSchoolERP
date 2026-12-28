package com.example.evergreenschool.exception;

import com.example.evergreenschool.service.CommonExceptionCaptureService;
import jakarta.validation.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.core.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.InvalidFormatException;

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Turns every exception into the correct status code. The body always has a
 * "message" field, the same as the 401 and 403 answers from SecurityConfig.
 */
@Slf4j
@RequiredArgsConstructor
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private final CommonExceptionCaptureService exceptionCapture;

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Object> handleNotFound(ResourceNotFoundException ex, WebRequest request) {
        return respond(ex, HttpStatus.NOT_FOUND, ex.getMessage(), request);
    }

    @ExceptionHandler(DuplicateResourceException.class)
    public ResponseEntity<Object> handleDuplicate(DuplicateResourceException ex, WebRequest request) {
        return respond(ex, HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<Object> handleTooManyRequests(
            TooManyRequestsException ex, WebRequest request) {

        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()));

        return handleExceptionInternal(
                ex,
                ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage()),
                headers, HttpStatus.TOO_MANY_REQUESTS, request);
    }

    // Spring Security answers these with its own 401 and 403 handlers

    @ExceptionHandler({AccessDeniedException.class, AuthenticationException.class})
    public void leaveToSpringSecurity(RuntimeException ex) {
        throw ex;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Object> handleConstraintViolation(
            ConstraintViolationException ex, WebRequest request) {

        Map<String, String> errors = ex.getConstraintViolations().stream()
                .collect(Collectors.toMap(
                        v -> {
                            String path = v.getPropertyPath().toString();
                            return path.substring(path.lastIndexOf('.') + 1);
                        },
                        v -> v.getMessage(),
                        (a, b) -> a
                ));

        return handleExceptionInternal(
                ex, validationProblem(errors), new HttpHeaders(),
                HttpStatus.BAD_REQUEST, request);
    }

    // For example, sorting by a field that does not exist

    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<Object> handleUnknownProperty(
            PropertyReferenceException ex, WebRequest request) {
        return respond(ex, HttpStatus.BAD_REQUEST,
                "Unknown field: " + ex.getPropertyName(), request);
    }

    // Tomcat cannot read the values in the URL, for example "?search=%ff"
    @ExceptionHandler(InvalidParameterException.class)
    public ResponseEntity<Object> handleUnreadableUrl(
            InvalidParameterException ex, WebRequest request) {

        return respond(ex, HttpStatus.BAD_REQUEST,
                "The address of the request has an invalid value.", request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleDataConflict(
            DataIntegrityViolationException ex, WebRequest request) {
        return respond(ex, HttpStatus.CONFLICT,
                "The data conflicts with an existing record.", request);
    }

    // Two requests changed the same records at the same moment, and MySQL undid this one

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<Object> handleLockConflict(
            PessimisticLockingFailureException ex, WebRequest request) {
        return respond(ex, HttpStatus.CONFLICT,
                "Somebody else was saving the same data. Please try again.", request);
    }

    @ExceptionHandler({
            CannotCreateTransactionException.class,
            DataAccessResourceFailureException.class
    })
    public ResponseEntity<Object> handleDatabaseUnavailable(
            RuntimeException ex, WebRequest request) {
        return respond(ex, HttpStatus.SERVICE_UNAVAILABLE,
                "The service is temporarily unavailable. Please try again later.", request);
    }

    @ExceptionHandler({DataAccessException.class, Exception.class})
    public ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        return respond(ex, HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong. Please try again later.", request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {

        Map<String, String> errors = ex.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(
                        fe -> fe.getField(),
                        fe -> fe.getDefaultMessage() != null ? fe.getDefaultMessage() : "Invalid value",
                        (a, b) -> a
                ));

        return handleExceptionInternal(ex, validationProblem(errors), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {

        return handleExceptionInternal(
                ex, ProblemDetail.forStatusAndDetail(status, unreadableBodyMessage(ex)),
                headers, status, request);
    }

    // Names the field, and the allowed values when it is a fixed list

    private String unreadableBodyMessage(HttpMessageNotReadableException ex) {

        if (!(ex.getCause() instanceof InvalidFormatException cause) || cause.getPath().isEmpty()) {
            return "The request body is missing or has an invalid value.";
        }

        String field = cause.getPath().stream()
                .map(JacksonException.Reference::getPropertyName)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("."));

        Class<?> type = cause.getTargetType();

        return type != null && type.isEnum()
                ? "Invalid value for " + field + ". Allowed values: "
                + Arrays.toString(type.getEnumConstants())
                : "Invalid value for " + field + ".";
    }

    // Every answer passes through here, so the log and "message" are never missed

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {

        ResponseEntity<Object> response =
                super.handleExceptionInternal(ex, body, headers, status, request);

        if (response != null && response.getBody() instanceof ProblemDetail problem) {
            problem.setProperty("message",
                    problem.getDetail() != null ? problem.getDetail() : problem.getTitle());
        }

        String path = request.getDescription(false);

        if (status.is5xxServerError()) {
            log.error("Request failed. status={}, {}", status.value(), path, ex);
        } else {
            log.info("Request rejected. status={}, {}, reason={}",
                    status.value(), path, ex.getClass().getSimpleName());
        }

        // Only what needs a fix in the code or on the server. A wrong input, a
        // missing record or a missing permission is a normal answer.
        if ((status.is5xxServerError() || ex instanceof DataIntegrityViolationException)
                && request instanceof ServletWebRequest webRequest) {
            exceptionCapture.capture(ex, webRequest.getRequest());
        }

        return response;
    }

    private ResponseEntity<Object> respond(
            Exception ex, HttpStatus status, String message, WebRequest request) {

        return handleExceptionInternal(
                ex, ProblemDetail.forStatusAndDetail(status, message),
                new HttpHeaders(), status, request);
    }

    private ProblemDetail validationProblem(Map<String, String> errors) {

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Please check the values you entered.");
        problem.setTitle("Validation Failed");
        problem.setProperty("errors", errors);
        return problem;
    }
}
