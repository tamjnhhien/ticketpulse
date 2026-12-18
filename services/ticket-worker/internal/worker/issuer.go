package worker

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"log/slog"

	"github.com/jackc/pgx/v5/pgconn"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/minio/minio-go/v7"
)

// permanentError marks failures that retrying cannot fix; the message goes straight to the DLQ.
type permanentError struct{ err error }

func (e permanentError) Error() string { return e.err.Error() }
func (e permanentError) Unwrap() error { return e.err }

func isPermanent(err error) bool {
	var p permanentError
	return errors.As(err, &p)
}

type Issuer struct {
	db     *pgxpool.Pool
	minio  *minio.Client
	bucket string
	log    *slog.Logger
}

func NewIssuer(db *pgxpool.Pool, minioClient *minio.Client, bucket string, log *slog.Logger) *Issuer {
	return &Issuer{db: db, minio: minioClient, bucket: bucket, log: log}
}

type issuedTicket struct {
	code      string
	objectKey string
}

// Issue makes every ticket of the order exist in MinIO and the database. It is idempotent:
// codes and object keys are deterministic, uploads overwrite identical bytes, and inserts
// skip codes that already exist.
func (i *Issuer) Issue(ctx context.Context, m OrderPaid) error {
	tickets := make([]issuedTicket, 0, m.Quantity)
	for n := 1; n <= m.Quantity; n++ {
		t := issuedTicket{code: TicketCode(m.OrderID, n)}
		t.objectKey = ObjectKey(m.OrderID, t.code)
		pdf, err := renderTicketPDF(ticketDocument{
			EventName: m.EventName, TicketCode: t.code, UserEmail: m.UserEmail,
			OrderID: m.OrderID, PaidAt: m.PaidAt, Index: n, Total: m.Quantity,
		})
		if err != nil {
			return permanentError{err}
		}
		_, err = i.minio.PutObject(ctx, i.bucket, t.objectKey, bytes.NewReader(pdf), int64(len(pdf)),
			minio.PutObjectOptions{ContentType: "application/pdf"})
		if err != nil {
			return fmt.Errorf("upload %s: %w", t.objectKey, err)
		}
		tickets = append(tickets, t)
	}

	inserted, err := i.insertTickets(ctx, m.OrderID, tickets)
	if err != nil {
		return err
	}
	if inserted == 0 {
		i.log.Info("tickets already issued, skipping notification", "orderId", m.OrderID)
		return nil
	}
	ticketsIssued.Add(float64(inserted))

	codes := make([]string, len(tickets))
	for n, t := range tickets {
		codes[n] = t.code
	}
	i.log.Info("ticket email sent (simulated)",
		"to", m.UserEmail, "orderId", m.OrderID, "eventName", m.EventName,
		"ticketCodes", codes, "newlyIssued", inserted)
	return nil
}

// insertTickets writes all rows in one transaction so readers never see half an order.
func (i *Issuer) insertTickets(ctx context.Context, orderID string, tickets []issuedTicket) (int, error) {
	tx, err := i.db.Begin(ctx)
	if err != nil {
		return 0, fmt.Errorf("begin tx: %w", err)
	}
	defer tx.Rollback(ctx) //nolint:errcheck // no-op after commit

	inserted := 0
	for _, t := range tickets {
		tag, err := tx.Exec(ctx, `
			INSERT INTO tickets (order_id, ticket_code, pdf_object_key, status)
			VALUES ($1, $2, $3, 'ISSUED')
			ON CONFLICT (ticket_code) DO NOTHING`, orderID, t.code, t.objectKey)
		if err != nil {
			return 0, classifyDBError(fmt.Errorf("insert ticket %s: %w", t.code, err))
		}
		if tag.RowsAffected() == 1 {
			inserted++
			continue
		}
		// The code exists: fine on redelivery, but a different owner means an orderId prefix collision.
		var owner string
		if err := tx.QueryRow(ctx, `SELECT order_id::text FROM tickets WHERE ticket_code = $1`, t.code).Scan(&owner); err != nil {
			return 0, fmt.Errorf("check ticket %s owner: %w", t.code, err)
		}
		if owner != orderID {
			return 0, permanentError{fmt.Errorf("ticket code %s already belongs to order %s", t.code, owner)}
		}
	}
	if err := tx.Commit(ctx); err != nil {
		return 0, fmt.Errorf("commit tickets: %w", err)
	}
	return inserted, nil
}

// classifyDBError treats integrity violations (class 23, e.g. unknown order_id) as permanent.
func classifyDBError(err error) error {
	var pgErr *pgconn.PgError
	if errors.As(err, &pgErr) && len(pgErr.Code) == 5 && pgErr.Code[:2] == "23" {
		return permanentError{err}
	}
	return err
}
