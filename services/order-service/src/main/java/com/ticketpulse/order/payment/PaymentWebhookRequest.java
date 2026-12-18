package com.ticketpulse.order.payment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record PaymentWebhookRequest(
        @NotNull UUID orderId,
        @NotNull PaymentStatus paymentStatus,
        @NotBlank @Size(max = 128) String providerTxId) {
}
