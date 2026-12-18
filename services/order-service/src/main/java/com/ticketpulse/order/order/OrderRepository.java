package com.ticketpulse.order.order;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    Optional<Order> findByIdempotencyKey(String idempotencyKey);

    /** SELECT ... FOR UPDATE: serialises webhook retries and the expiration job on one order. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") UUID id);

    /** SKIP LOCKED lets several instances sweep in parallel without touching the same rows. */
    @Query(value = """
            select * from orders
            where status = 'PENDING' and reserved_until < now()
            order by reserved_until
            limit :limit
            for update skip locked
            """, nativeQuery = true)
    List<Order> lockExpiredPending(@Param("limit") int limit);
}
