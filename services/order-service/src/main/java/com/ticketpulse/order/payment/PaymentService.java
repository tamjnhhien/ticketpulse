package com.ticketpulse.order.payment;

import com.ticketpulse.order.common.ConflictException;
import com.ticketpulse.order.common.NotFoundException;
import com.ticketpulse.order.event.Event;
import com.ticketpulse.order.event.EventRepository;
import com.ticketpulse.order.order.Order;
import com.ticketpulse.order.order.OrderRepository;
import com.ticketpulse.order.order.OrderStatus;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final OrderRepository orders;
    private final EventRepository events;
    private final OrderPaidPublisher publisher;

    PaymentService(OrderRepository orders, EventRepository events, OrderPaidPublisher publisher) {
        this.orders = orders;
        this.events = events;
        this.publisher = publisher;
    }

    /**
     * Applies a payment provider callback. Safe to call repeatedly: the order row is locked and a
     * replay of an already-applied outcome returns {@code duplicate=true} without side effects.
     * A SUCCESS arriving after the hold lapsed expires the order (committed) and returns status EXPIRED.
     */
    @Transactional
    public PaymentWebhookResponse handle(PaymentWebhookRequest request) {
        Order order = orders.findByIdForUpdate(request.orderId())
                .orElseThrow(() -> new NotFoundException("Order %s not found".formatted(request.orderId())));
        log.info("Payment webhook order={} status={} providerTxId={} currentStatus={}",
                order.getId(), request.paymentStatus(), request.providerTxId(), order.getStatus());

        OrderStatus target = request.paymentStatus() == PaymentStatus.SUCCESS ? OrderStatus.PAID : OrderStatus.FAILED;
        if (order.getStatus() == target) {
            return new PaymentWebhookResponse(order.getId(), order.getStatus(), true);
        }
        if (order.getStatus() != OrderStatus.PENDING) {
            throw new ConflictException("Order %s is %s, cannot apply payment %s"
                    .formatted(order.getId(), order.getStatus(), request.paymentStatus()));
        }

        Instant now = Instant.now();
        if (request.paymentStatus() == PaymentStatus.FAILED) {
            order.markFailed(now);
            events.releaseTickets(order.getEventId(), order.getQuantity());
            return new PaymentWebhookResponse(order.getId(), order.getStatus(), false);
        }
        if (order.isHoldExpired(now)) {
            // The sweeper hasn't run yet; expire here so the seats go back on sale.
            order.markExpired(now);
            events.releaseTickets(order.getEventId(), order.getQuantity());
            return new PaymentWebhookResponse(order.getId(), order.getStatus(), false);
        }

        order.markPaid(now);
        Event event = events.getReferenceById(order.getEventId());
        publisher.publishAfterCommit(new OrderPaidMessage(order.getId(), order.getEventId(), event.getName(),
                order.getUserEmail(), order.getQuantity(), order.getTotalCents(), now));
        return new PaymentWebhookResponse(order.getId(), order.getStatus(), false);
    }
}
