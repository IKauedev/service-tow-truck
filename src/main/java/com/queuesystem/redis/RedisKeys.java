package com.queuesystem.redis;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Every Redis key used by the application lives here.
 *
 * <ul>
 *   <li>{@code qs:seq:{queue}:{yyyyMMdd}} – STRING, daily ticket counter (INCR)</li>
 *   <li>{@code qs:ticket:{id}} – HASH, ticket fields</li>
 *   <li>{@code qs:waiting:{queue}} – ZSET, waiting ticket ids scored by issue time (FIFO)</li>
 *   <li>{@code qs:counter:{id}} – HASH, counter fields</li>
 *   <li>{@code qs:counters} – SET, ids of all counters</li>
 *   <li>{@code qs:display:calls} – LIST, latest calls as JSON (newest first)</li>
 *   <li>{@code qs:events} – pub/sub channel for {@code QueueEvent}</li>
 * </ul>
 */
public final class RedisKeys {

    public static final String PREFIX = "qs:";
    public static final String COUNTERS = PREFIX + "counters";
    public static final String DISPLAY_CALLS = PREFIX + "display:calls";
    public static final String EVENTS_CHANNEL = PREFIX + "events";

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private RedisKeys() {}

    public static String sequence(String queue, LocalDate day) {
        return PREFIX + "seq:" + queue + ":" + DAY.format(day);
    }

    public static String ticket(String id) {
        return PREFIX + "ticket:" + id;
    }

    public static String waiting(String queue) {
        return PREFIX + "waiting:" + queue;
    }

    public static String counter(String id) {
        return PREFIX + "counter:" + id;
    }

    public static String dayPrefix(LocalDate day) {
        return DAY.format(day);
    }
}
