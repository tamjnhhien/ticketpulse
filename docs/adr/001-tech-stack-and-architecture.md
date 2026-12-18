# ADR-001: Tech stack and high-level architecture

- **Status:** Accepted
- **Date:** 2026-12-18

## Context

TicketPulse sells tickets for flash-sale events: a few hundred seats, thousands of buyers arriving
within seconds. The business rules that shape the system:

- **Never oversell.** Reserved seats must not exceed `total_tickets`, even under heavy concurrency.
- **Hold, then pay.** A buyer holds seats for a short time (`reserved_until`); unpaid holds expire
  and the seats go back on sale.
- **Exactly one order per click.** Retries and double-submits must not create duplicate orders.
- **Fast checkout, slow fulfilment.** Payment confirmation must return quickly. Generating and
  storing the PDF ticket can happen afterwards.

The project is also a learning platform for multi-language development and DevOps/SRE practice, so
the stack should reflect common production choices.

## Decision

| Concern | Choice | Why |
|---|---|---|
| Order API (`order-service`) | Java 21 + Spring Boot 3 | Mature transactions, validation and data access. Virtual threads handle bursty I/O-heavy traffic. |
| Async fulfilment (`ticket-worker`) | Go | Small, fast-starting worker binary with cheap concurrency. Easy to scale horizontally. |
| Frontend (`web-ui`) | React + TypeScript + Vite | Typed, widely used, fast dev loop. |
| System of record | PostgreSQL 16 | ACID transactions, `CHECK` constraints (`available_tickets >= 0`), a `UNIQUE` `idempotency_key`, and row locking or optimistic locking (`version`). Overselling is prevented by the database itself. |
| Hot path / rate limiting | Redis 7 | Absorbs read spikes (stock counters, event cache), enforces per-user rate limits and stores short-lived idempotency entries. |
| Messaging | RabbitMQ 3.13 | Reliable at-least-once delivery with acks, DLQs and retries, which decouples payment from ticket generation. |
| Object storage | MinIO (S3 API) | Stores ticket PDFs locally behind the same API as S3, so code works unchanged against a cloud provider later. |

**Flow:** `web-ui` → `order-service` reserves seats in a Postgres transaction and creates a
`PENDING` order with a hold → payment marks it `PAID` and publishes an event to RabbitMQ →
`ticket-worker` generates the PDF, uploads it to MinIO and records `tickets` rows. A sweeper moves
lapsed holds to `EXPIRED` and returns the seats; it uses the `orders(status, reserved_until)` index.

## Consequences / trade-offs

- **Polyglot cost:** two backend languages means two toolchains, two CI pipelines and two sets of
  dependencies. We accept this because each language fits its workload and the project aims to
  practise both.
- **Eventual consistency:** a ticket appears a few seconds after payment, not immediately. The UI
  must show a "processing" state. Consumers must be idempotent, because RabbitMQ delivers
  at-least-once.
- **Two sources of "stock":** a Redis counter speeds up rejections, but PostgreSQL stays
  authoritative. Drift between them must be reconciled; Redis is never trusted for the final
  decision.
- **Operational surface:** five stateful components to run, monitor and back up. Docker Compose
  covers local development. Kubernetes, Helm and ArgoCD come later.
- **RabbitMQ rather than Kafka:** simpler to run and better suited to task queues. We give up
  long-term event replay, which we don't need at this scale.
- **MinIO licensing and images:** fine for local and dev. Production would use a managed S3
  equivalent.
