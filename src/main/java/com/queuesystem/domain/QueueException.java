package com.queuesystem.domain;

import java.util.Map;

/**
 * Every business error. Carries a stable {@link ErrorCode} and the values a client
 * needs to build its own message (e.g. {@code ticket=N001}).
 */
public class QueueException extends RuntimeException {

    private final ErrorCode code;
    private final Map<String, String> args;

    public QueueException(ErrorCode code, String message, Map<String, String> args) {
        super(message);
        this.code = code;
        this.args = Map.copyOf(args);
    }

    public QueueException(ErrorCode code, String message) {
        this(code, message, Map.of());
    }

    public static QueueException notFound(ErrorCode code, String id) {
        return new QueueException(code, code.name().toLowerCase().replace('_', ' ') + ": " + id, Map.of("id", id));
    }

    public ErrorCode code() {
        return code;
    }

    public Map<String, String> args() {
        return args;
    }
}
