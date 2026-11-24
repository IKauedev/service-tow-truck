package com.queuesystem.web;

import com.queuesystem.domain.ErrorCode;
import com.queuesystem.domain.QueueException;
import jakarta.validation.ConstraintViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Errors as RFC 9457 problem details with two extra fields: {@code code} (a stable
 * {@link ErrorCode} that clients translate) and {@code args} (values for the message).
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(QueueException.class)
    ResponseEntity<ProblemDetail> queue(QueueException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(e.code().status(), e.getMessage());
        problem.setTitle(e.code().name());
        problem.setProperty("code", e.code().name());
        problem.setProperty("args", e.args());
        return ResponseEntity.status(e.code().status()).body(problem);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> authentication(AuthenticationException e) {
        return queue(new QueueException(ErrorCode.INVALID_CREDENTIALS, "Invalid username or password"));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> constraint(ConstraintViolationException e) {
        return queue(new QueueException(ErrorCode.INVALID_REQUEST, e.getMessage()));
    }

    /** Adds {@code code: INVALID_REQUEST} to Spring's own 400 responses (bad JSON, validation). */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, @Nullable Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, status, request);
        if (response != null
                && response.getBody() instanceof ProblemDetail problem
                && status.value() == HttpStatus.BAD_REQUEST.value()) {
            problem.setProperty("code", ErrorCode.INVALID_REQUEST.name());
        }
        return response;
    }
}
