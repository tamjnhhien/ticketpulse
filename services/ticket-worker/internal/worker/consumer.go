package worker

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"sync"
	"time"

	amqp "github.com/rabbitmq/amqp091-go"
)

const (
	eventsExchange     = "ticketpulse.events"
	deadLetterExchange = "ticketpulse.dlx"
	ticketIssueQueue   = "ticket.issue.queue"
	ticketIssueDLQ     = "ticket.issue.dlq"
	orderPaidKey       = "order.paid"
	consumerTag        = "ticket-worker"
	attemptTimeout     = 30 * time.Second
)

// retryBackoff is the wait before each retry of a transient failure (3 retries, then DLQ).
var retryBackoff = []time.Duration{1 * time.Second, 2 * time.Second, 4 * time.Second}

type Consumer struct {
	conn     *amqp.Connection
	ch       *amqp.Channel
	issuer   *Issuer
	prefetch int
	log      *slog.Logger
	wg       sync.WaitGroup
	stopping chan struct{}
}

func NewConsumer(conn *amqp.Connection, issuer *Issuer, prefetch int, log *slog.Logger) *Consumer {
	return &Consumer{conn: conn, issuer: issuer, prefetch: prefetch, log: log, stopping: make(chan struct{})}
}

// Start declares the topology, then runs `prefetch` handlers so every unacked delivery is being worked on.
func (c *Consumer) Start() error {
	ch, err := c.conn.Channel()
	if err != nil {
		return fmt.Errorf("open channel: %w", err)
	}
	c.ch = ch
	if err := declareTopology(ch); err != nil {
		return err
	}
	if err := ch.Qos(c.prefetch, 0, false); err != nil {
		return fmt.Errorf("set prefetch: %w", err)
	}
	deliveries, err := ch.Consume(ticketIssueQueue, consumerTag, false, false, false, false, nil)
	if err != nil {
		return fmt.Errorf("consume %s: %w", ticketIssueQueue, err)
	}
	for range c.prefetch {
		c.wg.Add(1)
		go func() {
			defer c.wg.Done()
			for d := range deliveries {
				c.handle(d)
			}
		}()
	}
	c.log.Info("consuming", "queue", ticketIssueQueue, "prefetch", c.prefetch)
	return nil
}

// Shutdown stops new deliveries, lets in-flight messages finish (a message waiting on a retry
// backoff is requeued instead), then closes the channel.
func (c *Consumer) Shutdown(ctx context.Context) error {
	close(c.stopping)
	if err := c.ch.Cancel(consumerTag, false); err != nil {
		c.log.Warn("cancel consumer", "error", err)
	}
	done := make(chan struct{})
	go func() {
		c.wg.Wait()
		close(done)
	}()
	select {
	case <-done:
	case <-ctx.Done():
		return fmt.Errorf("waiting for in-flight messages: %w", ctx.Err())
	}
	return c.ch.Close()
}

func (c *Consumer) handle(d amqp.Delivery) {
	start := time.Now()
	msg, err := ParseOrderPaid(d.Body)
	if err != nil {
		issueErrors.WithLabelValues("invalid_message").Inc()
		c.deadLetter(d, start, "invalid_message", err)
		return
	}
	log := c.log.With("orderId", msg.OrderID, "deliveryTag", d.DeliveryTag, "redelivered", d.Redelivered)

	for attempt := 0; ; attempt++ {
		ctx, cancel := context.WithTimeout(context.Background(), attemptTimeout)
		err = c.issuer.Issue(ctx, msg)
		cancel()
		if err == nil {
			if ackErr := d.Ack(false); ackErr != nil {
				log.Error("ack failed; message will be redelivered", "error", ackErr)
			}
			issueDuration.WithLabelValues("issued").Observe(time.Since(start).Seconds())
			log.Info("order tickets issued", "quantity", msg.Quantity, "attempts", attempt+1)
			return
		}
		if isPermanent(err) {
			issueErrors.WithLabelValues("permanent").Inc()
			c.deadLetter(d, start, "permanent_error", err)
			return
		}
		issueErrors.WithLabelValues("transient").Inc()
		if attempt == len(retryBackoff) {
			c.deadLetter(d, start, "retries_exhausted", err)
			return
		}
		log.Warn("issue failed, will retry", "error", err, "attempt", attempt+1, "backoff", retryBackoff[attempt].String())
		select {
		case <-time.After(retryBackoff[attempt]):
		case <-c.stopping:
			log.Info("shutting down during backoff, requeueing")
			if nackErr := d.Nack(false, true); nackErr != nil {
				log.Error("requeue failed", "error", nackErr)
			}
			return
		}
	}
}

// deadLetter rejects without requeue; the queue's x-dead-letter-exchange routes it to the DLQ.
func (c *Consumer) deadLetter(d amqp.Delivery, start time.Time, reason string, cause error) {
	c.log.Error("dead-lettering message", "reason", reason, "error", cause,
		"deliveryTag", d.DeliveryTag, "body", truncate(d.Body, 256))
	if err := d.Nack(false, false); err != nil {
		c.log.Error("nack failed", "error", err)
		return
	}
	deadLettered.WithLabelValues(reason).Inc()
	issueDuration.WithLabelValues("dead_lettered").Observe(time.Since(start).Seconds())
}

// declareTopology mirrors order-service's RabbitConfig. Declarations are idempotent, so either
// service can start first; a mismatch fails loudly with PRECONDITION_FAILED.
func declareTopology(ch *amqp.Channel) error {
	steps := []struct {
		name string
		fn   func() error
	}{
		{"exchange " + eventsExchange, func() error {
			return ch.ExchangeDeclare(eventsExchange, amqp.ExchangeTopic, true, false, false, false, nil)
		}},
		{"exchange " + deadLetterExchange, func() error {
			return ch.ExchangeDeclare(deadLetterExchange, amqp.ExchangeDirect, true, false, false, false, nil)
		}},
		{"queue " + ticketIssueQueue, func() error {
			_, err := ch.QueueDeclare(ticketIssueQueue, true, false, false, false, amqp.Table{
				"x-dead-letter-exchange":    deadLetterExchange,
				"x-dead-letter-routing-key": ticketIssueDLQ,
			})
			return err
		}},
		{"queue " + ticketIssueDLQ, func() error {
			_, err := ch.QueueDeclare(ticketIssueDLQ, true, false, false, false, nil)
			return err
		}},
		{"binding " + orderPaidKey, func() error {
			return ch.QueueBind(ticketIssueQueue, orderPaidKey, eventsExchange, false, nil)
		}},
		{"binding " + ticketIssueDLQ, func() error {
			return ch.QueueBind(ticketIssueDLQ, ticketIssueDLQ, deadLetterExchange, false, nil)
		}},
	}
	for _, s := range steps {
		if err := s.fn(); err != nil {
			return fmt.Errorf("declare %s: %w", s.name, err)
		}
	}
	return nil
}

func truncate(b []byte, n int) string {
	if len(b) <= n {
		return string(b)
	}
	return string(b[:n]) + "..."
}

// ErrConnectionLost is returned when RabbitMQ closes the connection outside a shutdown.
var ErrConnectionLost = errors.New("rabbitmq connection lost")
