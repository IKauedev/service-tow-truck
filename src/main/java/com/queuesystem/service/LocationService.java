package com.queuesystem.service;

import com.queuesystem.domain.ErrorCode;
import com.queuesystem.domain.Location;
import com.queuesystem.domain.QueueDefinition;
import com.queuesystem.domain.QueueException;
import com.queuesystem.redis.CounterRepository;
import com.queuesystem.redis.LocationRepository;
import com.queuesystem.redis.WaitingLine;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

@Service
public class LocationService {

    private final LocationRepository locations;
    private final CounterRepository counters;
    private final WaitingLine waitingLine;

    public LocationService(LocationRepository locations, CounterRepository counters, WaitingLine waitingLine) {
        this.locations = locations;
        this.counters = counters;
        this.waitingLine = waitingLine;
    }

    public List<Location> list() {
        return locations.findAll();
    }

    public Location get(String id) {
        return locations.findById(id).orElseThrow(() -> QueueException.notFound(ErrorCode.LOCATION_NOT_FOUND, id));
    }

    public boolean exists(String id) {
        return locations.findById(id).isPresent();
    }

    /**
     * Creates or updates a location. A queue can only be removed when nobody is waiting
     * in it and no counter serves it.
     */
    public Location save(String id, String name, ZoneId zone, List<QueueDefinition> queues) {
        Set<String> codes = new HashSet<>();
        for (QueueDefinition q : queues) {
            if (!codes.add(q.code())) {
                throw new QueueException(ErrorCode.INVALID_REQUEST, "Duplicated queue code " + q.code(),
                        Map.of("queue", q.code()));
            }
        }
        locations.findById(id).ifPresent(existing -> existing.queueCodes().stream()
                .filter(code -> !codes.contains(code))
                .forEach(removed -> ensureQueueUnused(id, removed)));
        Location location = new Location(id, name, zone, queues);
        locations.save(location);
        return location;
    }

    public void delete(String id) {
        Location location = get(id);
        if (!counters.findAll(id).isEmpty()
                || waitingLine.sizes(id, location.queueCodes()).values().stream().anyMatch(n -> n > 0)) {
            throw new QueueException(ErrorCode.LOCATION_IN_USE,
                    "Location " + id + " still has counters or waiting tickets", Map.of("location", id));
        }
        locations.delete(id);
    }

    private void ensureQueueUnused(String locationId, String queue) {
        boolean served = counters.findAll(locationId).stream().anyMatch(c -> c.serves(queue));
        if (served || waitingLine.size(locationId, queue) > 0) {
            throw new QueueException(ErrorCode.QUEUE_IN_USE,
                    "Queue " + queue + " still has waiting tickets or counters", Map.of("queue", queue));
        }
    }
}
