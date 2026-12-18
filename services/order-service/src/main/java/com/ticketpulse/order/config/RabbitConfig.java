package com.ticketpulse.order.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    public static final String EVENTS_EXCHANGE = "ticketpulse.events";
    public static final String DEAD_LETTER_EXCHANGE = "ticketpulse.dlx";
    public static final String TICKET_ISSUE_QUEUE = "ticket.issue.queue";
    public static final String TICKET_ISSUE_DLQ = "ticket.issue.dlq";
    public static final String ORDER_PAID_ROUTING_KEY = "order.paid";

    @Bean
    TopicExchange eventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE, true, false);
    }

    @Bean
    DirectExchange deadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    Queue ticketIssueQueue() {
        return QueueBuilder.durable(TICKET_ISSUE_QUEUE)
                .deadLetterExchange(DEAD_LETTER_EXCHANGE)
                .deadLetterRoutingKey(TICKET_ISSUE_DLQ)
                .build();
    }

    @Bean
    Queue ticketIssueDeadLetterQueue() {
        return QueueBuilder.durable(TICKET_ISSUE_DLQ).build();
    }

    @Bean
    Binding ticketIssueBinding() {
        return BindingBuilder.bind(ticketIssueQueue()).to(eventsExchange()).with(ORDER_PAID_ROUTING_KEY);
    }

    @Bean
    Binding ticketIssueDeadLetterBinding() {
        return BindingBuilder.bind(ticketIssueDeadLetterQueue()).to(deadLetterExchange()).with(TICKET_ISSUE_DLQ);
    }

    @Bean
    MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    /** RabbitAdmin declares lazily on first connection; force it at startup so the topology always exists. */
    @Bean
    ApplicationRunner declareRabbitTopology(AmqpAdmin amqpAdmin) {
        return args -> ((RabbitAdmin) amqpAdmin).initialize();
    }
}
