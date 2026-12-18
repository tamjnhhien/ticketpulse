package com.ticketpulse.order.payment;

import java.time.Instant;
import java.util.UUID;

/** Payload published to ticketpulse.events with routing key order.paid; consumed by ticket-worker. */
public record OrderPaidMessage(
        UUID orderId,
        UUID eventId,
        String eventName,
        String userEmail,
        int quantity,
        int totalCents,
        Instant paidAt) {
}
