package com.queuesystem.web;

import com.queuesystem.domain.Counter;
import com.queuesystem.domain.Ticket;
import com.queuesystem.service.CounterService;
import com.queuesystem.web.Dtos.CounterView;
import com.queuesystem.web.Dtos.SaveCounterRequest;
import com.queuesystem.web.Dtos.TransferRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Counter operations. Staff of the location only; create/update/delete need ADMIN. */
@RestController
@RequestMapping("/api/locations/{locationId}/counters")
@PreAuthorize("@locationAccess.canWork(authentication, #locationId)")
public class CounterController {

    private final CounterService counters;

    public CounterController(CounterService counters) {
        this.counters = counters;
    }

    @GetMapping
    public List<CounterView> list(@PathVariable String locationId) {
        return counters.list(locationId).stream().map(this::view).toList();
    }

    @GetMapping("/{id}")
    public CounterView get(@PathVariable String locationId, @PathVariable String id) {
        return view(counters.get(locationId, id));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    public CounterView save(
            @PathVariable String locationId,
            @PathVariable @Pattern(regexp = Counter.ID_PATTERN) String id,
            @Valid @RequestBody SaveCounterRequest request) {
        return view(counters.save(locationId, id, request.name(), request.queues(), request.strategy()));
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String locationId, @PathVariable String id) {
        counters.delete(locationId, id);
        return ResponseEntity.noContent().build();
    }

    /** 200 with the called ticket, or 204 when nobody is waiting. */
    @PostMapping("/{id}/call-next")
    public ResponseEntity<Ticket> callNext(@PathVariable String locationId, @PathVariable String id) {
        return counters.callNext(locationId, id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{id}/recall")
    public Ticket recall(@PathVariable String locationId, @PathVariable String id) {
        return counters.recall(locationId, id);
    }

    @PostMapping("/{id}/start")
    public Ticket start(@PathVariable String locationId, @PathVariable String id) {
        return counters.start(locationId, id);
    }

    @PostMapping("/{id}/finish")
    public Ticket finish(@PathVariable String locationId, @PathVariable String id) {
        return counters.finish(locationId, id);
    }

    @PostMapping("/{id}/no-show")
    public Ticket noShow(@PathVariable String locationId, @PathVariable String id) {
        return counters.noShow(locationId, id);
    }

    @PostMapping("/{id}/transfer")
    public Ticket transfer(@PathVariable String locationId, @PathVariable String id, @RequestBody TransferRequest request) {
        return counters.transfer(locationId, id, blankToNull(request.toQueue()), blankToNull(request.toCounter()));
    }

    @PostMapping("/{id}/pause")
    public CounterView pause(@PathVariable String locationId, @PathVariable String id) {
        return view(counters.pause(locationId, id));
    }

    @PostMapping("/{id}/resume")
    public CounterView resume(@PathVariable String locationId, @PathVariable String id) {
        return view(counters.resume(locationId, id));
    }

    private CounterView view(Counter counter) {
        return new CounterView(counter, counters.currentTicket(counter).orElse(null), counters.transfersWaiting(counter));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
