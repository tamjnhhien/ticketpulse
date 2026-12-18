package com.ticketpulse.order.event;

import com.ticketpulse.order.common.ConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "events")
public class Event {

    @Id
    private UUID id;

    private String name;

    private String venue;

    private Instant eventDate;

    private int totalTickets;

    private int availableTickets;

    private int priceCents;

    /** Optimistic lock: a concurrent change to this row makes the second writer fail instead of overwrite. */
    @Version
    private int version;

    @Column(insertable = false, updatable = false)
    private Instant createdAt;

    protected Event() {
    }

    public void reserve(int quantity) {
        if (availableTickets < quantity) {
            throw new ConflictException(
                    "Not enough tickets for event %s: requested %d, available %d".formatted(id, quantity, availableTickets));
        }
        availableTickets -= quantity;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getVenue() {
        return venue;
    }

    public Instant getEventDate() {
        return eventDate;
    }

    public int getTotalTickets() {
        return totalTickets;
    }

    public int getAvailableTickets() {
        return availableTickets;
    }

    public int getPriceCents() {
        return priceCents;
    }
}
