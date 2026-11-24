package com.queuesystem.redis;

import com.queuesystem.config.AppProperties;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

/**
 * Daily per-queue counters (shared by all instances) and recent service times.
 *
 * <p>Stats hash fields are {@code {metric}:{queue}}, e.g. {@code issued:P},
 * {@code waitMs:P}. See {@link Metric}.
 */
@Repository
public class StatsRepository {

    public enum Metric {
        ISSUED("issued"),
        CALLED("called"),
        FINISHED("finished"),
        NO_SHOW("noShow"),
        CANCELLED("cancelled"),
        TRANSFERRED("transferred"),
        WAIT_MS("waitMs"),
        SERVICE_MS("serviceMs");

        final String field;

        Metric(String field) {
            this.field = field;
        }

        public String field(String queue) {
            return field + ":" + queue;
        }
    }

    private final StringRedisTemplate redis;
    private final AppProperties props;

    public StatsRepository(StringRedisTemplate redis, AppProperties props) {
        this.redis = redis;
        this.props = props;
    }

    public void increment(String locationId, LocalDate day, String queue, Metric metric, long by) {
        String key = RedisKeys.stats(locationId, day);
        redis.opsForHash().increment(key, metric.field(queue), by);
        redis.expire(key, props.statsRetention());
    }

    public Map<Object, Object> day(String locationId, LocalDate day) {
        return redis.opsForHash().entries(RedisKeys.stats(locationId, day));
    }

    public void addServiceTime(String locationId, String queue, Duration duration) {
        String key = RedisKeys.serviceTimes(locationId, queue);
        redis.opsForList().leftPush(key, Long.toString(duration.toMillis()));
        redis.opsForList().trim(key, 0, props.serviceTimeSamples() - 1L);
    }

    public List<Duration> recentServiceTimes(String locationId, String queue) {
        List<String> raw = redis.opsForList().range(RedisKeys.serviceTimes(locationId, queue), 0, -1);
        return raw == null ? List.of() : raw.stream().map(v -> Duration.ofMillis(Long.parseLong(v))).toList();
    }
}
