package com.ticketpulse.order.order;

import com.ticketpulse.order.event.Event;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.test.util.ReflectionTestUtils;

/** Builds Order entities for unit tests, with the id Hibernate would normally generate. */
public final class TestOrders {

    private TestOrders() {
    }

    public static Order pending(Event event, int quantity, Duration holdRemaining) {
        Order order = Order.pending(event, "key-" + UUID.randomUUID(), "buyer@example.com", quantity,
                Instant.now().plus(holdRemaining));
        ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
        return order;
    }

    public static Order withStatus(Event event, int quantity, OrderStatus status) {
        Order order = pending(event, quantity, Duration.ofMinutes(5));
        ReflectionTestUtils.setField(order, "status", status);
        return order;
    }
}
