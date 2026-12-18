package worker

import (
	"github.com/prometheus/client_golang/prometheus"
	"github.com/prometheus/client_golang/prometheus/promauto"
)

var (
	ticketsIssued = promauto.NewCounter(prometheus.CounterOpts{
		Name: "tickets_issued_total",
		Help: "Tickets newly issued (stored in MinIO and inserted into the database).",
	})
	issueErrors = promauto.NewCounterVec(prometheus.CounterOpts{
		Name: "ticket_issue_errors_total",
		Help: "Failed attempts to process an order.paid message, by reason.",
	}, []string{"reason"})
	deadLettered = promauto.NewCounterVec(prometheus.CounterOpts{
		Name: "ticket_dlq_total",
		Help: "Messages rejected to the dead-letter queue, by reason.",
	}, []string{"reason"})
	issueDuration = promauto.NewHistogramVec(prometheus.HistogramOpts{
		Name:    "ticket_issue_duration_seconds",
		Help:    "Time to fully handle one order.paid message, retries included.",
		Buckets: []float64{0.05, 0.1, 0.25, 0.5, 1, 2.5, 5, 10, 20},
	}, []string{"outcome"})
)
