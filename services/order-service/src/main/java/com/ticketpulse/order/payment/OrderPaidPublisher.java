package com.ticketpulse.order.payment;

import com.ticketpulse.order.config.RabbitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class OrderPaidPublisher {

    private static final Logger log = LoggerFactory.getLogger(OrderPaidPublisher.class);

    private final RabbitTemplate rabbit;

    OrderPaidPublisher(RabbitTemplate rabbit) {
        this.rabbit = rabbit;
    }

    /**
     * Publishes once the surrounding transaction commits, so a rolled-back payment never emits an event.
     * A broker failure after commit is logged, not retried: closing that gap needs a transactional outbox.
     */
    public void publishAfterCommit(OrderPaidMessage message) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    rabbit.convertAndSend(RabbitConfig.EVENTS_EXCHANGE, RabbitConfig.ORDER_PAID_ROUTING_KEY, message, m -> {
                        m.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                        m.getMessageProperties().setMessageId(message.orderId().toString());
                        return m;
                    });
                    log.info("Published order.paid for order {}", message.orderId());
                } catch (AmqpException e) {
                    log.error("Failed to publish order.paid for order {}; ticket issuance needs manual replay",
                            message.orderId(), e);
                }
            }
        });
    }
}
