package worker

import (
	"context"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"strconv"
	"time"

	"github.com/jackc/pgx/v5"
	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/minio/minio-go/v7"
)

// ticketPDFHandler streams a ticket's PDF from the private bucket, so MinIO never needs to be
// exposed or hand out presigned URLs.
func ticketPDFHandler(db *pgxpool.Pool, minioClient *minio.Client, bucket string) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		code := r.PathValue("ticketCode")
		if code == "" || len(code) > 64 {
			problem(w, http.StatusNotFound, "ticket not found")
			return
		}
		ctx, cancel := context.WithTimeout(r.Context(), 30*time.Second)
		defer cancel()

		var objectKey *string
		var status string
		err := db.QueryRow(ctx, `SELECT pdf_object_key, status FROM tickets WHERE ticket_code = $1`, code).
			Scan(&objectKey, &status)
		switch {
		case errors.Is(err, pgx.ErrNoRows):
			problem(w, http.StatusNotFound, "ticket not found")
			return
		case err != nil:
			slog.Error("look up ticket", "ticketCode", code, "error", err)
			problem(w, http.StatusServiceUnavailable, "ticket lookup failed")
			return
		case status == "REVOKED":
			problem(w, http.StatusGone, "ticket has been revoked")
			return
		case objectKey == nil:
			problem(w, http.StatusNotFound, "ticket has no PDF")
			return
		}

		obj, err := minioClient.GetObject(ctx, bucket, *objectKey, minio.GetObjectOptions{})
		if err != nil {
			slog.Error("open ticket pdf", "objectKey", *objectKey, "error", err)
			problem(w, http.StatusServiceUnavailable, "ticket storage unavailable")
			return
		}
		defer obj.Close()
		// GetObject is lazy; Stat performs the request and surfaces a missing object.
		info, err := obj.Stat()
		if err != nil {
			if minio.ToErrorResponse(err).Code == "NoSuchKey" {
				problem(w, http.StatusNotFound, "ticket PDF not found in storage")
				return
			}
			slog.Error("stat ticket pdf", "objectKey", *objectKey, "error", err)
			problem(w, http.StatusServiceUnavailable, "ticket storage unavailable")
			return
		}

		w.Header().Set("Content-Type", "application/pdf")
		w.Header().Set("Content-Length", strconv.FormatInt(info.Size, 10))
		w.Header().Set("Content-Disposition", fmt.Sprintf(`inline; filename="%s.pdf"`, code))
		w.Header().Set("Cache-Control", "private, no-store")
		w.Header().Set("X-Content-Type-Options", "nosniff")
		if _, err := io.Copy(w, obj); err != nil {
			slog.Warn("stream ticket pdf interrupted", "ticketCode", code, "error", err)
		}
	}
}

// problem writes an RFC 7807 body, matching order-service's error format.
func problem(w http.ResponseWriter, status int, detail string) {
	w.Header().Set("Content-Type", "application/problem+json")
	w.WriteHeader(status)
	fmt.Fprintf(w, `{"type":"about:blank","title":%q,"status":%d,"detail":%q}`, http.StatusText(status), status, detail)
}
