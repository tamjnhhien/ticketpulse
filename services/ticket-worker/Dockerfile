# syntax=docker/dockerfile:1.7

# Go 1.26: current pgx, minio-go and client_golang releases require >= 1.25/1.26.
FROM golang:1.26-alpine AS build
WORKDIR /src

# Behind a TLS-inspecting proxy: trust its root CA (PEM, build secret "extra_ca") for module
# downloads. Go reads HTTPS_PROXY itself. No-op when the secret is empty.
RUN --mount=type=secret,id=extra_ca,required=false \
    if [ -s /run/secrets/extra_ca ]; then cat /run/secrets/extra_ca >> /etc/ssl/certs/ca-certificates.crt; fi

COPY go.mod go.sum ./
RUN --mount=type=cache,target=/go/pkg/mod go mod download
COPY . .
RUN --mount=type=cache,target=/go/pkg/mod --mount=type=cache,target=/root/.cache/go-build \
    CGO_ENABLED=0 GOOS=linux go build -trimpath -ldflags="-s -w" -o /out/ticket-worker ./cmd/ticket-worker

FROM alpine:3.20
# The base image already ships ca-certificates-bundle; the build stage's extra CA is not copied.
RUN addgroup -S app && adduser -S -G app app
COPY --from=build /out/ticket-worker /usr/local/bin/ticket-worker
USER app

EXPOSE 8082
# -Y off: bypass any proxy injected into the container env for this local probe.
HEALTHCHECK --interval=10s --timeout=3s --start-period=10s --retries=3 \
  CMD wget -Y off -qO- http://127.0.0.1:8082/healthz | grep -q '"status":"UP"' || exit 1
ENTRYPOINT ["/usr/local/bin/ticket-worker"]
