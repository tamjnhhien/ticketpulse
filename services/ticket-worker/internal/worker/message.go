package worker

import (
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/google/uuid"
)

// OrderPaid mirrors order-service's OrderPaidMessage (routing key order.paid).
type OrderPaid struct {
	OrderID    string    `json:"orderId"`
	EventID    string    `json:"eventId"`
	EventName  string    `json:"eventName"`
	UserEmail  string    `json:"userEmail"`
	Quantity   int       `json:"quantity"`
	TotalCents int       `json:"totalCents"`
	PaidAt     time.Time `json:"paidAt"`
}

// ParseOrderPaid decodes and validates a message body. Any error means the message can never
// succeed (a poison pill) and must be dead-lettered rather than retried.
func ParseOrderPaid(body []byte) (OrderPaid, error) {
	var m OrderPaid
	if err := json.Unmarshal(body, &m); err != nil {
		return OrderPaid{}, fmt.Errorf("decode order.paid: %w", err)
	}
	orderID, err := uuid.Parse(m.OrderID)
	if err != nil {
		return OrderPaid{}, fmt.Errorf("invalid orderId %q: %w", m.OrderID, err)
	}
	m.OrderID = orderID.String()
	var problems []string
	if m.EventName == "" {
		problems = append(problems, "eventName is empty")
	}
	if m.UserEmail == "" {
		problems = append(problems, "userEmail is empty")
	}
	if m.Quantity < 1 || m.Quantity > 10 {
		problems = append(problems, fmt.Sprintf("quantity %d outside 1..10", m.Quantity))
	}
	if m.PaidAt.IsZero() {
		problems = append(problems, "paidAt is missing")
	}
	if len(problems) > 0 {
		return OrderPaid{}, errors.New("invalid order.paid: " + strings.Join(problems, "; "))
	}
	return m, nil
}

// TicketCode is deterministic so redelivered messages map onto the same rows and objects:
// TKP-<first 16 hex digits of orderId, upper-case>-<NN>. With 64 bits the chance of any
// prefix collision is ~3e-8 at 1M orders (8 digits reached 50% around 77k orders).
func TicketCode(orderID string, n int) string {
	hex := strings.ReplaceAll(orderID, "-", "")
	return fmt.Sprintf("TKP-%s-%02d", strings.ToUpper(hex[:16]), n)
}

func ObjectKey(orderID, ticketCode string) string {
	return fmt.Sprintf("orders/%s/%s.pdf", orderID, ticketCode)
}
