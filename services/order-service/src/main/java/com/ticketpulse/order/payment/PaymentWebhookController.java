package com.ticketpulse.order.payment;

import com.ticketpulse.order.common.ConflictException;
import com.ticketpulse.order.order.OrderStatus;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/webhooks")
public class PaymentWebhookController {

    private final PaymentService paymentService;

    public PaymentWebhookController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/payment")
    public PaymentWebhookResponse payment(@Valid @RequestBody PaymentWebhookRequest request) {
        PaymentWebhookResponse response = paymentService.handle(request);
        if (response.status() == OrderStatus.EXPIRED) {
            throw new ConflictException("Order %s reservation expired before payment".formatted(request.orderId()));
        }
        return response;
    }
}
