package com.ticketpulse.order.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ticketpulse.order.common.ConflictException;
import com.ticketpulse.order.event.Event;
import com.ticketpulse.order.event.EventRepository;
import com.ticketpulse.order.event.TestEvents;
import com.ticketpulse.order.order.Order;
import com.ticketpulse.order.order.OrderRepository;
import com.ticketpulse.order.order.OrderStatus;
import com.ticketpulse.order.order.TestOrders;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private OrderRepository orders;
    @Mock
    private EventRepository events;
    @Mock
    private OrderPaidPublisher publisher;

    private PaymentService service;
    private Event event;

    @BeforeEach
    void setUp() {
        service = new PaymentService(orders, events, publisher);
        event = TestEvents.event("Saigon Tech Summit 2026", 100, 98, 50_000);
    }

    private PaymentWebhookRequest webhook(Order order, PaymentStatus status) {
        when(orders.findByIdForUpdate(order.getId())).thenReturn(Optional.of(order));
        return new PaymentWebhookRequest(order.getId(), status, "tx-1");
    }

    @Test
    void successMarksPendingOrderPaidAndPublishesOrderPaid() {
        Order order = TestOrders.pending(event, 2, Duration.ofMinutes(5));
        when(events.getReferenceById(event.getId())).thenReturn(event);

        var response = service.handle(webhook(order, PaymentStatus.SUCCESS));

        assertThat(response.status()).isEqualTo(OrderStatus.PAID);
        assertThat(response.duplicate()).isFalse();
        var message = ArgumentCaptor.forClass(OrderPaidMessage.class);
        verify(publisher).publishAfterCommit(message.capture());
        assertThat(message.getValue()).satisfies(m -> {
            assertThat(m.orderId()).isEqualTo(order.getId());
            assertThat(m.eventName()).isEqualTo("Saigon Tech Summit 2026");
            assertThat(m.quantity()).isEqualTo(2);
            assertThat(m.totalCents()).isEqualTo(100_000);
            assertThat(m.paidAt()).isNotNull();
        });
    }

    @Test
    void repeatedSuccessIsIdempotentAndDoesNotPublishAgain() {
        Order order = TestOrders.withStatus(event, 2, OrderStatus.PAID);

        var response = service.handle(webhook(order, PaymentStatus.SUCCESS));

        assertThat(response.status()).isEqualTo(OrderStatus.PAID);
        assertThat(response.duplicate()).isTrue();
        verify(publisher, never()).publishAfterCommit(any());
        verify(events, never()).releaseTickets(any(), anyInt());
    }

    @Test
    void failedPaymentMarksOrderFailedAndReleasesTickets() {
        Order order = TestOrders.pending(event, 3, Duration.ofMinutes(5));

        var response = service.handle(webhook(order, PaymentStatus.FAILED));

        assertThat(response.status()).isEqualTo(OrderStatus.FAILED);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.FAILED);
        verify(events).releaseTickets(event.getId(), 3);
        verify(publisher, never()).publishAfterCommit(any());
    }

    @Test
    void successAfterHoldLapsedExpiresOrderAndReleasesTickets() {
        Order order = TestOrders.pending(event, 2, Duration.ofMinutes(-1));

        var response = service.handle(webhook(order, PaymentStatus.SUCCESS));

        assertThat(response.status()).isEqualTo(OrderStatus.EXPIRED);
        verify(events).releaseTickets(event.getId(), 2);
        verify(publisher, never()).publishAfterCommit(any());
    }

    @Test
    void successOnExpiredOrderIsConflict() {
        Order order = TestOrders.withStatus(event, 2, OrderStatus.EXPIRED);
        PaymentWebhookRequest request = webhook(order, PaymentStatus.SUCCESS);

        assertThatThrownBy(() -> service.handle(request)).isInstanceOf(ConflictException.class);
        verify(publisher, never()).publishAfterCommit(any());
    }
}
