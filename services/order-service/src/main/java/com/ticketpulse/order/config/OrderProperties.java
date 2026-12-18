package com.ticketpulse.order.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param reservationTtl how long a PENDING order holds its seats
 * @param lockTtl        expiry of the per-event Redis lock (guards against a crashed holder)
 * @param lockWait       how long a request waits for the lock before giving up with 503
 */
@ConfigurationProperties(prefix = "ticketpulse.orders")
public record OrderProperties(Duration reservationTtl, Duration lockTtl, Duration lockWait) {
}
