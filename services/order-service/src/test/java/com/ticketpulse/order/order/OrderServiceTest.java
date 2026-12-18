package com.ticketpulse.order.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ticketpulse.order.common.ConflictException;
import com.ticketpulse.order.common.RedisLock;
import com.ticketpulse.order.common.ServiceBusyException;
import com.ticketpulse.order.config.OrderProperties;
import com.ticketpulse.order.event.Event;
import com.ticketpulse.order.event.TestEvents;
import com.ticketpulse.order.ticket.TicketRepository;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final String KEY = "idem-123";

    @Mock
    private OrderRepository orders;
    @Mock
    private TicketRepository tickets;
    @Mock
    private ReservationService reservations;
    @Mock
    private RedisLock lock;

    private OrderService service;
    private Event event;
    private CreateOrderRequest request;
    private String lockKey;

    @BeforeEach
    void setUp() {
        var properties = new OrderProperties(Duration.ofMinutes(5), Duration.ofSeconds(5), Duration.ofSeconds(5));
        service = new OrderService(orders, tickets, reservations, lock, properties);
        event = TestEvents.event("Indie Rock Live Night", 50, 50, 30_000);
        request = new CreateOrderRequest(event.getId(), "buyer@example.com", 2);
        lockKey = "lock:event:" + event.getId();
    }

    @Test
    void createsOrderUnderEventLockAndReleasesIt() {
        Order order = TestOrders.pending(event, 2, Duration.ofMinutes(5));
        when(orders.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(lock.tryAcquire(eq(lockKey), any(), any())).thenReturn(Optional.of("token-1"));
        when(reservations.reserve(KEY, request)).thenReturn(new OrderService.Result(order, true));

        var result = service.create(KEY, request);

        assertThat(result.created()).isTrue();
        assertThat(result.order()).isSameAs(order);
        verify(lock).release(lockKey, "token-1");
    }

    @Test
    void returnsExistingOrderForRepeatedIdempotencyKeyWithoutLockingOrReserving() {
        Order existing = TestOrders.pending(event, 2, Duration.ofMinutes(5));
        when(orders.findByIdempotencyKey(KEY)).thenReturn(Optional.of(existing));

        var result = service.create(KEY, request);

        assertThat(result.created()).isFalse();
        assertThat(result.order()).isSameAs(existing);
        verifyNoInteractions(lock, reservations);
    }

    @Test
    void soldOutPropagatesConflictAndStillReleasesLock() {
        when(orders.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(lock.tryAcquire(eq(lockKey), any(), any())).thenReturn(Optional.of("token-1"));
        when(reservations.reserve(KEY, request)).thenThrow(new ConflictException("Not enough tickets"));

        assertThatThrownBy(() -> service.create(KEY, request)).isInstanceOf(ConflictException.class);
        verify(lock).release(lockKey, "token-1");
    }

    @Test
    void retriesOnOptimisticLockConflict() {
        Order order = TestOrders.pending(event, 2, Duration.ofMinutes(5));
        when(orders.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(lock.tryAcquire(eq(lockKey), any(), any())).thenReturn(Optional.of("token-1"));
        when(reservations.reserve(KEY, request))
                .thenThrow(new ObjectOptimisticLockingFailureException(Event.class, event.getId()))
                .thenReturn(new OrderService.Result(order, true));

        var result = service.create(KEY, request);

        assertThat(result.created()).isTrue();
        verify(reservations, times(2)).reserve(KEY, request);
    }

    @Test
    void returns503WhenLockCannotBeAcquired() {
        when(orders.findByIdempotencyKey(KEY)).thenReturn(Optional.empty());
        when(lock.tryAcquire(eq(lockKey), any(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(KEY, request)).isInstanceOf(ServiceBusyException.class);
        verifyNoInteractions(reservations);
        verify(lock, never()).release(anyString(), anyString());
    }
}
