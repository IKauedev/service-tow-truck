package com.queuesystem.web;

import com.queuesystem.domain.Counter;
import com.queuesystem.domain.Ticket;
import com.queuesystem.service.CounterService;
import com.queuesystem.web.Dtos.CounterView;
import com.queuesystem.web.Dtos.SaveCounterRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/counters")
public class CounterController {

    private final CounterService counters;

    public CounterController(CounterService counters) {
        this.counters = counters;
    }

    @GetMapping
    public List<CounterView> list() {
        return counters.list().stream().map(this::view).toList();
    }

    @GetMapping("/{id}")
    public CounterView get(@PathVariable String id) {
        return view(counters.get(id));
    }

    @PutMapping("/{id}")
    public CounterView save(
            @PathVariable @Pattern(regexp = Dtos.COUNTER_ID) String id,
            @Valid @RequestBody SaveCounterRequest request) {
        return view(counters.save(id, request.name(), request.queues()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        counters.delete(id);
        return ResponseEntity.noContent().build();
    }

    /** 200 with the called ticket, or 204 when nobody is waiting. */
    @PostMapping("/{id}/call-next")
    public ResponseEntity<Ticket> callNext(@PathVariable String id) {
        return counters.callNext(id).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{id}/recall")
    public Ticket recall(@PathVariable String id) {
        return counters.recall(id);
    }

    @PostMapping("/{id}/start")
    public Ticket start(@PathVariable String id) {
        return counters.start(id);
    }

    @PostMapping("/{id}/finish")
    public Ticket finish(@PathVariable String id) {
        return counters.finish(id);
    }

    @PostMapping("/{id}/no-show")
    public Ticket noShow(@PathVariable String id) {
        return counters.noShow(id);
    }

    private CounterView view(Counter counter) {
        return new CounterView(counter, counters.currentTicket(counter).orElse(null));
    }
}
