package com.github.ketanbage282.stampede_demo;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.github.ketanbage282.stampede_demo.EventService.Event;

@RestController
public class EventController {

    private final EventService service;

    public EventController(EventService service) {
        this.service = service;
    }

    @GetMapping("/events/{id}/unguarded")
    public Event unguarded(@PathVariable("id") String id) {
        return service.findUnguarded(id);
    }

    @GetMapping("/events/{id}")
    public Event guarded(@PathVariable("id") String id) {
        return service.findGuarded(id);
    }

    @PostMapping("/events/{id}/evict")
    public Map<String, String> evict(@PathVariable("id") String id) {
        service.evictGuarded(id);
        service.evictUnguarded(id);
        return Map.of("evicted", id);
    }

    @GetMapping("/stats")
    public Map<String, Long> stats() {
        return Map.of("databaseQueries", service.databaseQueries());
    }

    @PostMapping("/stats/reset")
    public Map<String, Long> reset() {
        service.resetQueryCounter();
        return Map.of("databaseQueries", 0L);
    }
}