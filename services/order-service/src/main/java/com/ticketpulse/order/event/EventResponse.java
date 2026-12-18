package com.ticketpulse.order.event;

import java.time.Instant;
import java.util.UUID;

public record EventResponse(
        UUID id,
        String name,
        String venue,
        Instant eventDate,
        int totalTickets,
        int availableTickets,
        int priceCents) {

    static EventResponse from(Event event) {
        return new EventResponse(event.getId(), event.getName(), event.getVenue(), event.getEventDate(),
                event.getTotalTickets(), event.getAvailableTickets(), event.getPriceCents());
    }
}
