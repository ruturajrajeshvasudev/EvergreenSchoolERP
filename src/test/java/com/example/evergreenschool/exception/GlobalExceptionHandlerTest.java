package com.example.evergreenschool.exception;

import com.example.evergreenschool.service.CommonExceptionCaptureService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    private final CommonExceptionCaptureService exceptionCapture =
            mock(CommonExceptionCaptureService.class);

    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new FailingController())
            .setControllerAdvice(new GlobalExceptionHandler(exceptionCapture))
            .build();

    @Test
    void keepsTheStatusAndMessageOfTheService() throws Exception {
        mvc.perform(get("/fail/duplicate-role"))
                .andExpect(status().isConflict())
                .andExpect(content().string(
                        org.hamcrest.Matchers.containsString("Role already exists")));
    }

    @Test
    void mapsDatabaseErrors() throws Exception {
        mvc.perform(get("/fail/constraint")).andExpect(status().isConflict());
        mvc.perform(get("/fail/deadlock")).andExpect(status().isConflict());
        mvc.perform(get("/fail/database-down")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void doesNotShowInternalDetailsForUnexpectedErrors() throws Exception {
        mvc.perform(get("/fail/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("secret detail"))));
    }

    @Test
    void leavesAccessDeniedToSpringSecurity() {
        Exception ex = assertThrows(Exception.class,
                () -> mvc.perform(get("/fail/denied")));
        assertInstanceOf(AccessDeniedException.class, ex.getCause());
    }

    @Test
    void savesOnlyUnexpectedExceptions() throws Exception {

        mvc.perform(get("/fail/duplicate-role"));
        verifyNoInteractions(exceptionCapture);

        mvc.perform(get("/fail/unexpected"));
        verify(exceptionCapture).capture(
                isA(IllegalStateException.class), any(HttpServletRequest.class));

        mvc.perform(get("/fail/constraint"));
        verify(exceptionCapture).capture(
                isA(DataIntegrityViolationException.class), any(HttpServletRequest.class));
    }

    @RestController
    static class FailingController {

        @GetMapping("/fail/{type}")
        String fail(@PathVariable String type) {
            throw switch (type) {
                case "duplicate-role" -> new ResponseStatusException(
                        HttpStatus.CONFLICT, "Role already exists");
                case "constraint" -> new DataIntegrityViolationException("x");
                case "deadlock" -> new CannotAcquireLockException("x");
                case "database-down" -> new CannotCreateTransactionException("x");
                case "denied" -> new AccessDeniedException("x");
                default -> new IllegalStateException("secret detail");
            };
        }
    }
}
