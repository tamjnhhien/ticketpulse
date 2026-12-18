package com.ticketpulse.order.ticket;

import java.time.Instant;
import java.util.UUID;

public record TicketResponse(UUID id, String ticketCode, String pdfObjectKey, TicketStatus status, Instant createdAt) {

    public static TicketResponse from(Ticket ticket) {
        return new TicketResponse(ticket.getId(), ticket.getTicketCode(), ticket.getPdfObjectKey(),
                ticket.getStatus(), ticket.getCreatedAt());
    }
}
