package com.queuesystem.domain;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A branch/unit with its own queues, counters, numbering and display board.
 *
 * @param zone time zone used to restart ticket numbers at local midnight
 */
public record Location(String id, String name, ZoneId zone, List<QueueDefinition> queues) {

    public static final String ID_PATTERN = "[a-z0-9-]{1,40}";

    public Location {
        queues = List.copyOf(queues);
    }

    public Optional<QueueDefinition> findQueue(String code) {
        return queues.stream().filter(q -> q.code().equalsIgnoreCase(code)).findFirst();
    }

    public QueueDefinition requireQueue(String code) {
        return findQueue(code).orElseThrow(() -> new QueueException(
                ErrorCode.QUEUE_NOT_FOUND, "Unknown queue " + code + " in location " + id,
                Map.of("queue", String.valueOf(code), "location", id)));
    }

    public List<String> queueCodes() {
        return queues.stream().map(QueueDefinition::code).toList();
    }
}
