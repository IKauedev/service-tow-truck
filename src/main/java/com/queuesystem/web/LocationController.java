package com.queuesystem.web;

import com.queuesystem.domain.ErrorCode;
import com.queuesystem.domain.Location;
import com.queuesystem.domain.QueueException;
import com.queuesystem.service.LocationService;
import com.queuesystem.service.WaitTimeService;
import com.queuesystem.redis.WaitingLine;
import com.queuesystem.web.Dtos.QueueView;
import com.queuesystem.web.Dtos.SaveLocationRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/locations")
public class LocationController {

    private final LocationService locations;
    private final WaitingLine waitingLine;
    private final WaitTimeService waitTimes;

    public LocationController(LocationService locations, WaitingLine waitingLine, WaitTimeService waitTimes) {
        this.locations = locations;
        this.waitingLine = waitingLine;
        this.waitTimes = waitTimes;
    }

    @GetMapping
    public List<Location> list() {
        return locations.list();
    }

    @GetMapping("/{locationId}")
    public Location get(@PathVariable String locationId) {
        return locations.get(locationId);
    }

    /** Queues with how many are waiting and the estimated wait for a new ticket. */
    @GetMapping("/{locationId}/queues")
    public List<QueueView> queues(@PathVariable String locationId) {
        Location location = locations.get(locationId);
        return location.queues().stream()
                .map(q -> new QueueView(q, waitingLine.size(locationId, q.code()),
                        waitTimes.estimateForNewTicket(locationId, q.code()).map(Duration::toSeconds).orElse(null)))
                .toList();
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{locationId}")
    public Location save(
            @PathVariable @Pattern(regexp = Location.ID_PATTERN) String locationId,
            @Valid @RequestBody SaveLocationRequest request) {
        return locations.save(locationId, request.name(), zone(request.zone()), request.queues());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{locationId}")
    public ResponseEntity<Void> delete(@PathVariable String locationId) {
        locations.delete(locationId);
        return ResponseEntity.noContent().build();
    }

    private static ZoneId zone(String value) {
        try {
            return ZoneId.of(value);
        } catch (DateTimeException e) {
            throw new QueueException(ErrorCode.INVALID_REQUEST, "Unknown time zone " + value, Map.of("zone", value));
        }
    }
}
