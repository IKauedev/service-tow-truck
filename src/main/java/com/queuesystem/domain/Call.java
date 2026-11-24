package com.queuesystem.domain;

import java.time.Instant;

/** One entry on the display board: a ticket called to a counter. */
public record Call(String ticketCode, String queue, String counterId, String counterName, Instant calledAt, boolean recall) {}
