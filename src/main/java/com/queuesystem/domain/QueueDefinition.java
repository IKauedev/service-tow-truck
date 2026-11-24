package com.queuesystem.domain;

/**
 * A queue (service type) a customer can pick at the kiosk.
 *
 * @param code   short code used as the ticket prefix, e.g. {@code P}
 * @param name   human-readable name, e.g. {@code Priority}
 */
public record QueueDefinition(String code, String name) {}
