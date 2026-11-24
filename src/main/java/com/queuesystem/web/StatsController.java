package com.queuesystem.web;

import com.queuesystem.domain.Location;
import com.queuesystem.service.LocationService;
import com.queuesystem.service.StatsService;
import com.queuesystem.service.StatsService.LocationReport;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/locations/{locationId}/stats")
public class StatsController {

    private final StatsService stats;
    private final LocationService locations;
    private final Clock clock;

    public StatsController(StatsService stats, LocationService locations, Clock clock) {
        this.stats = stats;
        this.locations = locations;
        this.clock = clock;
    }

    /** Daily report of a location; {@code date} defaults to today in the location's zone. */
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public LocationReport report(
            @PathVariable String locationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        Location location = locations.get(locationId);
        return stats.report(location, date != null ? date : LocalDate.ofInstant(clock.instant(), location.zone()));
    }
}
