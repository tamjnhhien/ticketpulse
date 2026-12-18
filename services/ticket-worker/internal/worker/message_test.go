package worker

import (
	"bytes"
	"strings"
	"testing"
	"time"
)

// Body shape produced by order-service (Jackson, Instant with nanoseconds).
const validBody = `{"orderId":"F7F6EEF6-15f3-498a-8887-66c611fa5642","eventId":"11111111-1111-1111-1111-111111111111",
"eventName":"Saigon Tech Summit 2026","userEmail":"alice@example.com","quantity":2,"totalCents":100000,
"paidAt":"2026-12-18T07:24:46.218013306Z"}`

func TestParseOrderPaid(t *testing.T) {
	m, err := ParseOrderPaid([]byte(validBody))
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if m.OrderID != "f7f6eef6-15f3-498a-8887-66c611fa5642" {
		t.Errorf("orderId not canonicalised: %s", m.OrderID)
	}
	if m.Quantity != 2 || m.PaidAt.Nanosecond() != 218013306 {
		t.Errorf("unexpected fields: %+v", m)
	}
}

func TestParseOrderPaidRejectsPoisonPills(t *testing.T) {
	cases := map[string]string{
		"broken json":   `{invalid`,
		"bad uuid":      strings.Replace(validBody, "F7F6EEF6-15f3", "nope", 1),
		"zero quantity": strings.Replace(validBody, `"quantity":2`, `"quantity":0`, 1),
		"no email":      strings.Replace(validBody, "alice@example.com", "", 1),
		"no paidAt":     `{"orderId":"f7f6eef6-15f3-498a-8887-66c611fa5642","eventName":"x","userEmail":"a@b.co","quantity":1}`,
	}
	for name, body := range cases {
		if _, err := ParseOrderPaid([]byte(body)); err == nil {
			t.Errorf("%s: expected error", name)
		}
	}
}

func TestTicketCodeAndObjectKey(t *testing.T) {
	id := "f7f6eef6-15f3-498a-8887-66c611fa5642"
	if got := TicketCode(id, 2); got != "TKP-F7F6EEF615F3498A-02" {
		t.Errorf("TicketCode = %s", got)
	}
	if got := ObjectKey(id, "TKP-F7F6EEF615F3498A-02"); got != "orders/"+id+"/TKP-F7F6EEF615F3498A-02.pdf" {
		t.Errorf("ObjectKey = %s", got)
	}
}

func TestRenderTicketPDFIsDeterministic(t *testing.T) {
	doc := ticketDocument{EventName: "Indie Rock Live Night", TicketCode: "TKP-F7F6EEF6-01",
		UserEmail: "alice@example.com", OrderID: "f7f6eef6-15f3-498a-8887-66c611fa5642",
		PaidAt: time.Date(2026, 12, 18, 7, 24, 46, 0, time.UTC), Index: 1, Total: 2}
	a, err := renderTicketPDF(doc)
	if err != nil {
		t.Fatal(err)
	}
	b, _ := renderTicketPDF(doc)
	if !bytes.HasPrefix(a, []byte("%PDF-")) {
		t.Errorf("missing PDF header: %q", a[:8])
	}
	if !bytes.Equal(a, b) {
		t.Error("same input rendered different bytes")
	}
}
