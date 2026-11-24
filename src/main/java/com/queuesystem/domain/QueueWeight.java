package com.queuesystem.domain;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/** A queue served by a counter and its weight (used by {@link SelectionStrategy#WEIGHTED}). */
public record QueueWeight(@NotBlank String queue, @Min(1) @Max(100) int weight) {

    public String serialize() {
        return queue + ":" + weight;
    }

    public static QueueWeight parse(String value) {
        int sep = value.indexOf(':');
        return sep < 0
                ? new QueueWeight(value, 1)
                : new QueueWeight(value.substring(0, sep), Integer.parseInt(value.substring(sep + 1)));
    }
}
