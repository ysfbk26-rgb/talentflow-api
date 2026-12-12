package com.talentflow_api.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

class ProblemResponsesTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void buildsProblemDetailWithRequestAndCorrelationId() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/employees");
        MDC.put(ProblemResponses.CORRELATION_MDC_KEY, "corr-1");

        ProblemDetail problem = ProblemResponses.of(HttpStatus.NOT_FOUND, "resource-not-found", "gone", request);

        assertThat(problem.getStatus()).isEqualTo(404);
        assertThat(problem.getTitle()).isEqualTo("Not Found");
        assertThat(problem.getDetail()).isEqualTo("gone");
        assertThat(problem.getType()).hasToString("https://talentflow-api/problems/resource-not-found");
        assertThat(problem.getInstance()).hasToString("/api/employees");
        assertThat(problem.getProperties())
                .containsEntry("code", "resource-not-found")
                .containsEntry("correlationId", "corr-1");
    }

    @Test
    void omitsInstanceAndCorrelationWhenAbsent() {
        ProblemDetail problem = ProblemResponses.of(HttpStatus.BAD_REQUEST, "validation-failed", "bad", null);

        assertThat(problem.getInstance()).isNull();
        assertThat(problem.getProperties()).doesNotContainKey("correlationId");
    }

    @Test
    void exceptionHandlerMapsDomainValidationAndUnexpectedErrors() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/x");

        ProblemDetail domain = handler.domain(
                new com.talentflow_api.common.error.DomainException("not-allowed", HttpStatus.FORBIDDEN, "no"),
                request);
        assertThat(domain.getStatus()).isEqualTo(403);
        assertThat(domain.getProperties()).containsEntry("code", "not-allowed");

        BindingResult binding = mock(BindingResult.class);
        when(binding.getFieldErrors()).thenReturn(java.util.List.of(new FieldError("body", "email", "required")));
        MethodArgumentNotValidException invalid = mock(MethodArgumentNotValidException.class);
        when(invalid.getBindingResult()).thenReturn(binding);
        ProblemDetail body = handler.invalidBody(invalid, request);
        assertThat(body.getProperties().get("errors")).isNotNull();

        ConstraintViolation<?> violation = mock(ConstraintViolation.class);
        Path path = mock(Path.class);
        when(path.toString()).thenReturn("page");
        when(violation.getPropertyPath()).thenReturn(path);
        when(violation.getMessage()).thenReturn("must be positive");
        ProblemDetail param = handler.invalidParameter(new ConstraintViolationException(Set.of(violation)), request);
        assertThat(param.getDetail()).contains("failed validation");

        ProblemDetail unreadable = handler.unreadable(
                new HttpMessageNotReadableException("broken", mock(HttpInputMessage.class)), request);
        assertThat(unreadable.getProperties()).containsEntry("code", "malformed-request");

        ProblemDetail denied = handler.denied(new AccessDeniedException("no"), request);
        assertThat(denied.getStatus()).isEqualTo(403);

        ProblemDetail unexpected = handler.unexpected(new IllegalStateException("boom"), request);
        assertThat(unexpected.getStatus()).isEqualTo(500);
        assertThat(unexpected.getProperties()).containsEntry("code", "internal-error");
    }
}
