package worker

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/minio/minio-go/v7"
	"github.com/prometheus/client_golang/prometheus/promhttp"
	amqp "github.com/rabbitmq/amqp091-go"
)

// NewHTTPHandler serves /healthz (dependency checks), /metrics (Prometheus) and ticket PDF downloads.
func NewHTTPHandler(db *pgxpool.Pool, conn *amqp.Connection, minioClient *minio.Client, bucket string) http.Handler {
	mux := http.NewServeMux()
	mux.Handle("GET /metrics", promhttp.Handler())
	mux.Handle("GET /api/v1/tickets/{ticketCode}/pdf", ticketPDFHandler(db, minioClient, bucket))
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) {
		ctx, cancel := context.WithTimeout(r.Context(), 3*time.Second)
		defer cancel()

		checks := map[string]string{
			"postgres": status(db.Ping(ctx)),
			"rabbitmq": status(rabbitCheck(conn)),
			"minio":    status(minioCheck(ctx, minioClient, bucket)),
		}
		overall, code := "UP", http.StatusOK
		for _, s := range checks {
			if s != "UP" {
				overall, code = "DOWN", http.StatusServiceUnavailable
			}
		}
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(code)
		_ = json.NewEncoder(w).Encode(map[string]any{"status": overall, "checks": checks})
	})
	return mux
}

func rabbitCheck(conn *amqp.Connection) error {
	if conn.IsClosed() {
		return fmt.Errorf("connection closed")
	}
	return nil
}

func minioCheck(ctx context.Context, client *minio.Client, bucket string) error {
	ok, err := client.BucketExists(ctx, bucket)
	if err != nil {
		return err
	}
	if !ok {
		return fmt.Errorf("bucket %q not found", bucket)
	}
	return nil
}

func status(err error) string {
	if err != nil {
		return "DOWN: " + err.Error()
	}
	return "UP"
}
