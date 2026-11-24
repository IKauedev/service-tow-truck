package com.queuesystem.redis;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Every Redis key used by the application.
 *
 * <p>Keys of a location share the hash tag {@code {locationId}}, so they live in the
 * same Redis Cluster slot and Lua scripts can touch several of them atomically.
 *
 * <pre>
 * qs:locations                              SET     location ids
 * qs:{loc}:location                         STRING  location JSON
 * qs:{loc}:seq:{queue}:{yyyyMMdd}           STRING  daily ticket counter (INCR)
 * qs:{loc}:ticket:{id}                      HASH    ticket
 * qs:{loc}:waiting:{queue}                  ZSET    waiting ticket ids, score = issue time
 * qs:{loc}:waiting-counter:{counter}        ZSET    tickets transferred to one counter
 * qs:{loc}:counters                         SET     counter ids
 * qs:{loc}:counter:{id}                     HASH    counter
 * qs:{loc}:counter:{id}:wrr                 HASH    weighted round-robin state
 * qs:{loc}:counter:{id}:lock                STRING  short operation lock
 * qs:{loc}:display                          LIST    latest calls (JSON), newest first
 * qs:{loc}:service-times:{queue}            LIST    recent service times in ms
 * qs:{loc}:stats:{yyyyMMdd}                 HASH    daily counters per queue
 * qs:token:{token}                          STRING  "loc/ticketId" for the public page
 * qs:users                                  SET     usernames
 * qs:user:{username}                        STRING  user JSON
 * qs:events                                 PUBSUB  QueueEvent JSON
 * qs:session:*                              Spring Session
 * </pre>
 */
public final class RedisKeys {

    public static final String PREFIX = "qs:";
    public static final String LOCATIONS = PREFIX + "locations";
    public static final String USERS = PREFIX + "users";
    public static final String EVENTS_CHANNEL = PREFIX + "events";

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;

    private RedisKeys() {}

    private static String loc(String locationId) {
        return PREFIX + "{" + locationId + "}:";
    }

    public static String location(String locationId) {
        return loc(locationId) + "location";
    }

    public static String sequence(String locationId, String queue, LocalDate day) {
        return loc(locationId) + "seq:" + queue + ":" + DAY.format(day);
    }

    public static String ticket(String locationId, String id) {
        return loc(locationId) + "ticket:" + id;
    }

    public static String waiting(String locationId, String queue) {
        return loc(locationId) + "waiting:" + queue;
    }

    public static String waitingForCounter(String locationId, String counterId) {
        return loc(locationId) + "waiting-counter:" + counterId;
    }

    public static String counters(String locationId) {
        return loc(locationId) + "counters";
    }

    public static String counter(String locationId, String id) {
        return loc(locationId) + "counter:" + id;
    }

    public static String counterRoundRobin(String locationId, String id) {
        return counter(locationId, id) + ":wrr";
    }

    public static String counterLock(String locationId, String id) {
        return counter(locationId, id) + ":lock";
    }

    public static String display(String locationId) {
        return loc(locationId) + "display";
    }

    public static String serviceTimes(String locationId, String queue) {
        return loc(locationId) + "service-times:" + queue;
    }

    public static String stats(String locationId, LocalDate day) {
        return loc(locationId) + "stats:" + DAY.format(day);
    }

    public static String token(String token) {
        return PREFIX + "token:" + token;
    }

    public static String user(String username) {
        return PREFIX + "user:" + username;
    }

    public static String day(LocalDate day) {
        return DAY.format(day);
    }
}
