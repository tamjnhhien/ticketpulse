package com.ticketpulse.order.order;

import com.ticketpulse.order.common.ConflictException;
import com.ticketpulse.order.common.NotFoundException;
import com.ticketpulse.order.common.RedisLock;
import com.ticketpulse.order.common.ServiceBusyException;
import com.ticketpulse.order.config.OrderProperties;
import com.ticketpulse.order.ticket.TicketRepository;
import com.ticketpulse.order.ticket.TicketResponse;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final int MAX_OPTIMISTIC_ATTEMPTS = 3;

    private final OrderRepository orders;
    private final TicketRepository tickets;
    private final ReservationService reservations;
    private final RedisLock lock;
    private final OrderProperties properties;

    OrderService(OrderRepository orders, TicketRepository tickets, ReservationService reservations, RedisLock lock,
            OrderProperties properties) {
        this.orders = orders;
        this.tickets = tickets;
        this.reservations = reservations;
        this.lock = lock;
        this.properties = properties;
    }

    /** @param created false when the idempotency key matched an existing order */
    public record Result(Order order, boolean created) {
    }

    /**
     * Places an order. The Redis lock serialises buyers of one event so they don't all collide on
     * the optimistic version check; the version check still guards correctness if the lock expires.
     */
    public Result create(String idempotencyKey, CreateOrderRequest request) {
        var existing = orders.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return new Result(existing.get(), false);
        }

        String lockKey = "lock:event:" + request.eventId();
        String token = lock.tryAcquire(lockKey, properties.lockTtl(), properties.lockWait())
                .orElseThrow(() -> new ServiceBusyException("Event is busy, please retry"));
        try {
            for (int attempt = 1; ; attempt++) {
                try {
                    return reservations.reserve(idempotencyKey, request);
                } catch (OptimisticLockingFailureException e) {
                    if (attempt == MAX_OPTIMISTIC_ATTEMPTS) {
                        throw new ConflictException("Event %s is being updated concurrently, please retry"
                                .formatted(request.eventId()));
                    }
                    log.debug("Optimistic lock conflict on event {}, attempt {}", request.eventId(), attempt);
                }
            }
        } catch (DataIntegrityViolationException e) {
            // Same idempotency key raced in from a request for another event (different lock).
            return orders.findByIdempotencyKey(idempotencyKey)
                    .map(order -> new Result(order, false))
                    .orElseThrow(() -> e);
        } finally {
            lock.release(lockKey, token);
        }
    }

    public OrderResponse get(UUID id) {
        Order order = orders.findById(id)
                .orElseThrow(() -> new NotFoundException("Order %s not found".formatted(id)));
        var issued = tickets.findByOrderIdOrderByCreatedAt(id).stream().map(TicketResponse::from).toList();
        return OrderResponse.from(order, issued);
    }
}
