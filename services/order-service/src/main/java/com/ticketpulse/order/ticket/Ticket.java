package com.ticketpulse.order.ticket;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Issued by ticket-worker; read-only from this service. */
@Entity
@Table(name = "tickets")
public class Ticket {

    @Id
    private UUID id;

    private UUID orderId;

    private String ticketCode;

    private String pdfObjectKey;

    @Enumerated(EnumType.STRING)
    private TicketStatus status;

    private Instant createdAt;

    protected Ticket() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public String getTicketCode() {
        return ticketCode;
    }

    public String getPdfObjectKey() {
        return pdfObjectKey;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
