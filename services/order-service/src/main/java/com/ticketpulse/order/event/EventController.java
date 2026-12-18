package com.ticketpulse.order.event;

import com.ticketpulse.order.common.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/events")
public class EventController {

    private final EventRepository events;

    public EventController(EventRepository events) {
        this.events = events;
    }

    @GetMapping
    public List<EventResponse> list() {
        return events.findAll(Sort.by("eventDate")).stream().map(EventResponse::from).toList();
    }

    @GetMapping("/{id}")
    public EventResponse get(@PathVariable UUID id) {
        return events.findById(id).map(EventResponse::from)
                .orElseThrow(() -> new NotFoundException("Event %s not found".formatted(id)));
    }
}
