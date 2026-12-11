package com.talentflow_api.common.web;

import com.talentflow_api.common.error.DomainException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(DomainException.class)
    ProblemDetail domain(DomainException exception, HttpServletRequest request) {
        return ProblemResponses.of(exception.getStatus(), exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidBody(MethodArgumentNotValidException exception, HttpServletRequest request) {
        ProblemDetail problem = ProblemResponses.of(
                HttpStatus.BAD_REQUEST, "validation-failed", "The request body failed validation", request);
        problem.setProperty(
                "errors",
                exception.getBindingResult().getFieldErrors().stream()
                        .map(error -> new FieldErrorBody(error.getField(), error.getDefaultMessage()))
                        .toList());
        return problem;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ProblemDetail invalidParameter(ConstraintViolationException exception, HttpServletRequest request) {
        ProblemDetail problem = ProblemResponses.of(
                HttpStatus.BAD_REQUEST, "validation-failed", "The request failed validation", request);
        List<FieldErrorBody> errors = exception.getConstraintViolations().stream()
                .map(violation -> new FieldErrorBody(violation.getPropertyPath().toString(), violation.getMessage()))
                .toList();
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable(HttpMessageNotReadableException exception, HttpServletRequest request) {
        return ProblemResponses.of(
                HttpStatus.BAD_REQUEST, "malformed-request", "The request body could not be read", request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail denied(AccessDeniedException exception, HttpServletRequest request) {
        return ProblemResponses.of(
                HttpStatus.FORBIDDEN, "access-denied", "You do not have access to this resource", request);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception exception, HttpServletRequest request) {
        return ProblemResponses.of(
                HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "The request could not be completed", request);
    }

    public record FieldErrorBody(String field, String message) {}
}
