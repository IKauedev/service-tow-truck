package com.queuesystem.service;

import com.queuesystem.domain.Call;
import com.queuesystem.domain.Location;
import com.queuesystem.redis.DisplayBoard;
import com.queuesystem.redis.WaitingLine;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

@Service
public class DisplayService {

    private final DisplayBoard display;
    private final WaitingLine waitingLine;
    private final LocationService locations;

    public DisplayService(DisplayBoard display, WaitingLine waitingLine, LocationService locations) {
        this.display = display;
        this.waitingLine = waitingLine;
        this.locations = locations;
    }

    /** State of a location's board; sent first on every SSE/WebSocket connection. */
    public record DisplaySnapshot(String locationId, String locationName, List<Call> latestCalls, Map<String, Long> queueSizes) {}

    public DisplaySnapshot snapshot(String locationId) {
        Location location = locations.get(locationId);
        return new DisplaySnapshot(location.id(), location.name(), display.latest(locationId),
                waitingLine.sizes(locationId, location.queueCodes()));
    }
}
