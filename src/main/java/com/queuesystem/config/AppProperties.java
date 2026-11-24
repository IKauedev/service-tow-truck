package com.queuesystem.config;

import com.queuesystem.domain.QueueDefinition;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings under {@code queue-system.*}.
 *
 * @param displayHistory       calls kept on each display board
 * @param defaultServiceTime   service time assumed before there are real samples
 * @param serviceTimeSamples   recent service times kept per queue for estimates
 * @param statsRetention       how long daily statistics stay in Redis
 * @param publicBaseUrl        base URL encoded in ticket QR codes; empty = taken from the request
 * @param bootstrap            created on first start when Redis is empty
 */
@Validated
@ConfigurationProperties("queue-system")
public record AppProperties(
        @Min(1) int displayHistory,
        @NotNull Duration defaultServiceTime,
        @Min(1) int serviceTimeSamples,
        @NotNull Duration statsRetention,
        String publicBaseUrl,
        @NotNull @Valid Bootstrap bootstrap) {

    public record Bootstrap(@NotNull @Valid BootstrapLocation location, @NotNull @Valid BootstrapAdmin admin) {}

    public record BootstrapLocation(
            @NotBlank String id, @NotBlank String name, @NotNull ZoneId zone, @NotEmpty List<@Valid QueueDefinition> queues) {}

    /** Empty password = a random one is generated and printed once in the log. */
    public record BootstrapAdmin(@NotBlank String username, String password) {}
}
