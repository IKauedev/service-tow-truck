package com.queuesystem.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * A queue (service type) a customer can pick at the kiosk.
 *
 * @param code ticket prefix: 1–3 upper-case letters, e.g. {@code P}
 * @param name name shown on screens, e.g. {@code Preferencial}
 */
public record QueueDefinition(
        @NotBlank @Pattern(regexp = "[A-Z]{1,3}") String code,
        @NotBlank @Size(max = 60) String name) {}
