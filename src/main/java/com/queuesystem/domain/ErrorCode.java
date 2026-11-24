package com.queuesystem.domain;

import org.springframework.http.HttpStatus;

/**
 * Stable error codes returned in the {@code code} field of problem responses.
 * Clients translate them; the English message is only for logs and developers.
 */
public enum ErrorCode {
    LOCATION_NOT_FOUND(HttpStatus.NOT_FOUND),
    QUEUE_NOT_FOUND(HttpStatus.NOT_FOUND),
    TICKET_NOT_FOUND(HttpStatus.NOT_FOUND),
    COUNTER_NOT_FOUND(HttpStatus.NOT_FOUND),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND),

    INVALID_TRANSITION(HttpStatus.CONFLICT),
    TICKET_NOT_WAITING(HttpStatus.CONFLICT),
    COUNTER_BUSY(HttpStatus.CONFLICT),
    COUNTER_SERVING(HttpStatus.CONFLICT),
    COUNTER_IDLE(HttpStatus.CONFLICT),
    COUNTER_PAUSED(HttpStatus.CONFLICT),
    COUNTER_HAS_TRANSFERS(HttpStatus.CONFLICT),
    LOCATION_IN_USE(HttpStatus.CONFLICT),
    QUEUE_IN_USE(HttpStatus.CONFLICT),
    LAST_ADMIN(HttpStatus.CONFLICT),

    INVALID_TRANSFER(HttpStatus.BAD_REQUEST),
    INVALID_REQUEST(HttpStatus.BAD_REQUEST),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
