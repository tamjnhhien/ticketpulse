package com.ticketpulse.order.payment;

import com.ticketpulse.order.order.OrderStatus;
import java.util.UUID;

/** @param duplicate true when this webhook repeated one already applied (no side effects) */
public record PaymentWebhookResponse(UUID orderId, OrderStatus status, boolean duplicate) {
}
