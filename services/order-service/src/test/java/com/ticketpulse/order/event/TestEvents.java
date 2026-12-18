package com.ticketpulse.order.event;

import java.time.Instant;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;

/** Builds Event entities for unit tests; production code only loads them from the database. */
public final class TestEvents {

    private TestEvents() {
    }

    public static Event event(String name, int total, int available, int priceCents) {
        Event event = new Event();
        ReflectionTestUtils.setField(event, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(event, "name", name);
        ReflectionTestUtils.setField(event, "venue", "Test Hall");
        ReflectionTestUtils.setField(event, "eventDate", Instant.parse("2027-01-15T13:00:00Z"));
        ReflectionTestUtils.setField(event, "totalTickets", total);
        ReflectionTestUtils.setField(event, "availableTickets", available);
        ReflectionTestUtils.setField(event, "priceCents", priceCents);
        return event;
    }
}
