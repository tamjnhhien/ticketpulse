package com.ticketpulse.order.order;

import com.ticketpulse.order.event.EventRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Releases seats held by orders that were never paid within their reservation window. */
@Component
public class OrderExpirationJob {

    private static final Logger log = LoggerFactory.getLogger(OrderExpirationJob.class);
    private static final int BATCH_SIZE = 100;

    private final OrderRepository orders;
    private final EventRepository events;

    OrderExpirationJob(OrderRepository orders, EventRepository events) {
        this.orders = orders;
        this.events = events;
    }

    @Scheduled(fixedDelay = 30_000)
    @Transactional
    public void expireStaleOrders() {
        var stale = orders.lockExpiredPending(BATCH_SIZE);
        if (stale.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        for (Order order : stale) {
            order.markExpired(now);
            events.releaseTickets(order.getEventId(), order.getQuantity());
        }
        log.info("Expired {} unpaid orders and released their tickets", stale.size());
    }
}
