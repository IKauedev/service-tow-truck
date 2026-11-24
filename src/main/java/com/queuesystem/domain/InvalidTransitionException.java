package com.queuesystem.domain;

/** Thrown when an operation is not allowed in the current state. Maps to HTTP 409. */
public class InvalidTransitionException extends RuntimeException {
    public InvalidTransitionException(String message) {
        super(message);
    }
}
