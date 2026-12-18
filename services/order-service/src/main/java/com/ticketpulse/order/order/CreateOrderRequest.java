package com.ticketpulse.order.order;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateOrderRequest(
        @NotNull UUID eventId,
        @NotBlank @Email @Size(max = 255) String userEmail,
        @NotNull @Min(1) @Max(10) Integer quantity) {
}
