package com.ticketpulse.order.order;

import com.ticketpulse.order.ticket.TicketResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        UUID eventId,
        String userEmail,
        int quantity,
        int totalCents,
        OrderStatus status,
        Instant reservedUntil,
        Instant createdAt,
        Instant updatedAt,
        List<TicketResponse> tickets) {

    static OrderResponse from(Order order, List<TicketResponse> tickets) {
        return new OrderResponse(order.getId(), order.getEventId(), order.getUserEmail(), order.getQuantity(),
                order.getTotalCents(), order.getStatus(), order.getReservedUntil(), order.getCreatedAt(),
                order.getUpdatedAt(), tickets);
    }
}
