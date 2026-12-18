package com.ticketpulse.order.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ticketpulse.order.common.ConflictException;
import com.ticketpulse.order.config.OrderProperties;
import com.ticketpulse.order.event.Event;
import com.ticketpulse.order.event.EventRepository;
import com.ticketpulse.order.event.TestEvents;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReservationServiceTest {

    @Mock
    private EventRepository events;
    @Mock
    private OrderRepository orders;

    private ReservationService service;

    @BeforeEach
    void setUp() {
        var properties = new OrderProperties(Duration.ofMinutes(5), Duration.ofSeconds(5), Duration.ofSeconds(5));
        service = new ReservationService(events, orders, properties);
    }

    @Test
    void reservesTicketsAndCreatesPendingOrderWithHold() {
        Event event = TestEvents.event("Saigon Tech Summit 2026", 100, 100, 50_000);
        when(orders.findByIdempotencyKey("k1")).thenReturn(Optional.empty());
        when(events.findById(event.getId())).thenReturn(Optional.of(event));

        var result = service.reserve("k1", new CreateOrderRequest(event.getId(), "a@example.com", 3));

        assertThat(result.created()).isTrue();
        assertThat(event.getAvailableTickets()).isEqualTo(97);
        Order order = result.order();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
        assertThat(order.getTotalCents()).isEqualTo(150_000);
        assertThat(order.getReservedUntil()).isBetween(Instant.now().plus(Duration.ofMinutes(4)),
                Instant.now().plus(Duration.ofMinutes(5)));
        verify(orders).saveAndFlush(order);
    }

    @Test
    void rejectsWithConflictWhenNotEnoughTicketsLeft() {
        Event event = TestEvents.event("Indie Rock Live Night", 50, 3, 30_000);
        when(orders.findByIdempotencyKey("k2")).thenReturn(Optional.empty());
        when(events.findById(event.getId())).thenReturn(Optional.of(event));

        assertThatThrownBy(() -> service.reserve("k2", new CreateOrderRequest(event.getId(), "a@example.com", 5)))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("requested 5, available 3");
        assertThat(event.getAvailableTickets()).isEqualTo(3);
        verify(orders, never()).saveAndFlush(any());
    }

    @Test
    void returnsOrderCommittedByConcurrentDuplicateWhileWaitingForLock() {
        Event event = TestEvents.event("Indie Rock Live Night", 50, 50, 30_000);
        Order existing = TestOrders.pending(event, 1, Duration.ofMinutes(5));
        when(orders.findByIdempotencyKey("k3")).thenReturn(Optional.of(existing));

        var result = service.reserve("k3", new CreateOrderRequest(event.getId(), "a@example.com", 1));

        assertThat(result.created()).isFalse();
        assertThat(result.order()).isSameAs(existing);
        verify(events, never()).findById(any());
    }
}
