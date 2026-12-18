package com.ticketpulse.order.order;

import com.ticketpulse.order.event.Event;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    private UUID eventId;

    private String userEmail;

    private int quantity;

    private int totalCents;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    private String idempotencyKey;

    private Instant reservedUntil;

    private Instant createdAt;

    private Instant updatedAt;

    protected Order() {
    }

    static Order pending(Event event, String idempotencyKey, String userEmail, int quantity, Instant reservedUntil) {
        Order order = new Order();
        order.eventId = event.getId();
        order.userEmail = userEmail;
        order.quantity = quantity;
        order.totalCents = Math.multiplyExact(event.getPriceCents(), quantity);
        order.status = OrderStatus.PENDING;
        order.idempotencyKey = idempotencyKey;
        order.reservedUntil = reservedUntil;
        order.createdAt = Instant.now();
        order.updatedAt = order.createdAt;
        return order;
    }

    public boolean isHoldExpired(Instant now) {
        return reservedUntil.isBefore(now);
    }

    public void markPaid(Instant now) {
        transition(OrderStatus.PAID, now);
    }

    public void markFailed(Instant now) {
        transition(OrderStatus.FAILED, now);
    }

    public void markExpired(Instant now) {
        transition(OrderStatus.EXPIRED, now);
    }

    private void transition(OrderStatus target, Instant now) {
        if (status != OrderStatus.PENDING) {
            throw new IllegalStateException("Order %s is %s, cannot move to %s".formatted(id, status, target));
        }
        status = target;
        updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public String getUserEmail() {
        return userEmail;
    }

    public int getQuantity() {
        return quantity;
    }

    public int getTotalCents() {
        return totalCents;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Instant getReservedUntil() {
        return reservedUntil;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
