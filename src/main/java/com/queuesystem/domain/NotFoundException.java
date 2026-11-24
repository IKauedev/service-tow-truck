package com.queuesystem.domain;

/** Thrown when a ticket, counter or queue does not exist. Maps to HTTP 404. */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}
