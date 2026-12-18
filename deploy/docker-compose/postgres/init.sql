-- TicketPulse schema — runs once on first start of an empty Postgres volume.
-- gen_random_uuid() is built into PostgreSQL 13+.

CREATE TABLE IF NOT EXISTS events (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name              VARCHAR(255) NOT NULL,
    venue             VARCHAR(255) NOT NULL,
    event_date        TIMESTAMPTZ  NOT NULL,
    total_tickets     INT          NOT NULL CHECK (total_tickets > 0),
    available_tickets INT          NOT NULL CHECK (available_tickets >= 0),
    price_cents       INT          NOT NULL CHECK (price_cents >= 0),
    -- Optimistic locking counter for concurrent reservations.
    version           INT          NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT available_lte_total CHECK (available_tickets <= total_tickets)
);

CREATE TABLE IF NOT EXISTS orders (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id        UUID         NOT NULL REFERENCES events (id),
    user_email      VARCHAR(255) NOT NULL,
    quantity        INT          NOT NULL CHECK (quantity > 0),
    total_cents     INT          NOT NULL CHECK (total_cents >= 0),
    status          VARCHAR(16)  NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING', 'PAID', 'EXPIRED', 'CANCELLED', 'FAILED')),
    idempotency_key VARCHAR(128) NOT NULL UNIQUE,
    reserved_until  TIMESTAMPTZ  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS tickets (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id       UUID         NOT NULL REFERENCES orders (id),
    ticket_code    VARCHAR(64)  NOT NULL UNIQUE,
    pdf_object_key VARCHAR(512),
    status         VARCHAR(16)  NOT NULL DEFAULT 'ISSUED'
                   CHECK (status IN ('ISSUED', 'REVOKED')),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Expiry sweeper: find PENDING orders whose reservation has lapsed.
CREATE INDEX IF NOT EXISTS idx_orders_status_reserved_until ON orders (status, reserved_until);
CREATE INDEX IF NOT EXISTS idx_orders_event_id ON orders (event_id);
CREATE INDEX IF NOT EXISTS idx_tickets_order_id ON tickets (order_id);

-- Seed events with fixed IDs so re-running stays idempotent.
INSERT INTO events (id, name, venue, event_date, total_tickets, available_tickets, price_cents)
VALUES
    ('11111111-1111-1111-1111-111111111111', 'Saigon Tech Summit 2026',
     'White Palace Convention Center, HCMC', '2026-12-30 09:00:00+07', 100, 100, 50000),
    ('22222222-2222-2222-2222-222222222222', 'Indie Rock Live Night',
     'Saigon Opera House, HCMC', '2027-01-15 20:00:00+07', 50, 50, 30000)
ON CONFLICT (id) DO NOTHING;
