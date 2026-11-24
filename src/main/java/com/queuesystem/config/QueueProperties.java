package com.queuesystem.config;

import com.queuesystem.domain.QueueDefinition;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings under {@code queue-system.*} in application.yml.
 *
 * @param queues         queues offered at the kiosk
 * @param zone           time zone used to reset ticket numbers every day
 * @param displayHistory how many recent calls the display board keeps
 */
@Validated
@ConfigurationProperties("queue-system")
public record QueueProperties(
        @NotEmpty @Valid List<QueueDefinition> queues,
        @NotNull ZoneId zone,
        @Min(1) int displayHistory) {

    public Optional<QueueDefinition> find(String code) {
        return queues.stream().filter(q -> q.code().equalsIgnoreCase(code)).findFirst();
    }

    public List<String> codes() {
        return queues.stream().map(QueueDefinition::code).toList();
    }
}
