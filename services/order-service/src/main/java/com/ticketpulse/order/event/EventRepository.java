package com.ticketpulse.order.event;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventRepository extends JpaRepository<Event, UUID> {

    /**
     * Atomically returns seats to stock. Bumping the version makes any in-flight optimistic
     * reservation on the same event fail and retry against the fresh count.
     */
    @Modifying(flushAutomatically = true)
    @Query("update Event e set e.availableTickets = e.availableTickets + :quantity, e.version = e.version + 1 where e.id = :id")
    int releaseTickets(@Param("id") UUID id, @Param("quantity") int quantity);
}
