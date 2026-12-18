package com.ticketpulse.order.order;

import com.ticketpulse.order.common.NotFoundException;
import com.ticketpulse.order.config.OrderProperties;
import com.ticketpulse.order.event.Event;
import com.ticketpulse.order.event.EventRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The transactional part of placing an order; callers must hold the event's Redis lock. */
@Service
class ReservationService {

    private final EventRepository events;
    private final OrderRepository orders;
    private final OrderProperties properties;

    ReservationService(EventRepository events, OrderRepository orders, OrderProperties properties) {
        this.events = events;
        this.orders = orders;
        this.properties = properties;
    }

    @Transactional
    public OrderService.Result reserve(String idempotencyKey, CreateOrderRequest request) {
        // Re-check under the lock: a concurrent duplicate may have committed since the caller's lookup.
        var existing = orders.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return new OrderService.Result(existing.get(), false);
        }
        Event event = events.findById(request.eventId())
                .orElseThrow(() -> new NotFoundException("Event %s not found".formatted(request.eventId())));
        event.reserve(request.quantity());

        Instant reservedUntil = Instant.now().plus(properties.reservationTtl());
        Order order = Order.pending(event, idempotencyKey, request.userEmail(), request.quantity(), reservedUntil);
        // Flush now so a version conflict or duplicate key surfaces here, inside the caller's retry handling.
        orders.saveAndFlush(order);
        return new OrderService.Result(order, true);
    }
}
