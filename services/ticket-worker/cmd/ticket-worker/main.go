// Command ticket-worker consumes order.paid events, renders PDF tickets, stores them in MinIO
// and records them in PostgreSQL.
package main

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/minio/minio-go/v7"
	"github.com/minio/minio-go/v7/pkg/credentials"
	amqp "github.com/rabbitmq/amqp091-go"

	"github.com/ticketpulse/ticket-worker/internal/config"
	"github.com/ticketpulse/ticket-worker/internal/worker"
)

const shutdownTimeout = 60 * time.Second

func main() {
	log := slog.New(slog.NewJSONHandler(os.Stdout, nil)).With("service", "ticket-worker")
	slog.SetDefault(log)
	if err := run(log); err != nil {
		log.Error("ticket-worker stopped", "error", err)
		os.Exit(1)
	}
	log.Info("ticket-worker stopped cleanly")
}

func run(log *slog.Logger) error {
	cfg, err := config.Load()
	if err != nil {
		return err
	}
	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	db, err := pgxpool.New(ctx, cfg.PostgresDSN())
	if err != nil {
		return fmt.Errorf("postgres config: %w", err)
	}
	defer db.Close()
	if err := waitFor(ctx, log, "postgres", func() error { return db.Ping(ctx) }); err != nil {
		return fmt.Errorf("postgres: %w", err)
	}

	minioClient, err := minio.New(cfg.MinioEndpoint, &minio.Options{
		Creds: credentials.NewStaticV4(cfg.MinioAccessKey, cfg.MinioSecretKey, ""),
		// No hidden retries (default 10): the consumer's 1s/2s/4s policy is the only one.
		MaxRetries: 1,
	})
	if err != nil {
		return fmt.Errorf("minio config: %w", err)
	}

	var conn *amqp.Connection
	err = waitFor(ctx, log, "rabbitmq", func() (err error) {
		conn, err = amqp.DialConfig(cfg.AMQPURL(), amqp.Config{
			Properties: amqp.Table{"connection_name": "ticket-worker"},
		})
		return err
	})
	if err != nil {
		return fmt.Errorf("rabbitmq: %w", err)
	}
	defer conn.Close()
	connClosed := conn.NotifyClose(make(chan *amqp.Error, 1))

	issuer := worker.NewIssuer(db, minioClient, cfg.MinioBucket, log)
	consumer := worker.NewConsumer(conn, issuer, cfg.Prefetch, log)
	if err := consumer.Start(); err != nil {
		return err
	}

	srv := &http.Server{
		Addr:              cfg.HTTPAddr,
		Handler:           worker.NewHTTPHandler(db, conn, minioClient, cfg.MinioBucket),
		ReadHeaderTimeout: 5 * time.Second,
	}
	serverErr := make(chan error, 1)
	go func() {
		if err := srv.ListenAndServe(); !errors.Is(err, http.ErrServerClosed) {
			serverErr <- err
		}
	}()
	log.Info("ticket-worker started", "httpAddr", cfg.HTTPAddr)

	var runErr error
	select {
	case <-ctx.Done():
		log.Info("shutdown signal received, draining in-flight messages")
	case amqpErr := <-connClosed:
		runErr = fmt.Errorf("%w: %v", worker.ErrConnectionLost, amqpErr)
	case err := <-serverErr:
		runErr = fmt.Errorf("http server: %w", err)
	}

	shutdownCtx, cancel := context.WithTimeout(context.Background(), shutdownTimeout)
	defer cancel()
	if runErr == nil || !errors.Is(runErr, worker.ErrConnectionLost) {
		if err := consumer.Shutdown(shutdownCtx); err != nil {
			log.Error("consumer shutdown", "error", err)
		}
	}
	if err := srv.Shutdown(shutdownCtx); err != nil {
		log.Error("http shutdown", "error", err)
	}
	return runErr
}

// waitFor retries a startup dependency check so a broker or database that is still booting
// costs one slow start instead of a crash loop. It gives up after startupTimeout or on shutdown.
func waitFor(ctx context.Context, log *slog.Logger, name string, check func() error) error {
	const startupTimeout = 2 * time.Minute
	deadline := time.Now().Add(startupTimeout)
	delay := time.Second
	for {
		err := check()
		if err == nil {
			return nil
		}
		if time.Now().Add(delay).After(deadline) {
			return err
		}
		log.Warn("dependency not ready, retrying", "dependency", name, "error", err, "retryIn", delay.String())
		select {
		case <-ctx.Done():
			return ctx.Err()
		case <-time.After(delay):
		}
		delay = min(delay*2, 10*time.Second)
	}
}
