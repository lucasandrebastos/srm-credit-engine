CREATE TABLE fx_rates (
    id BIGSERIAL PRIMARY KEY,
    currency_pair VARCHAR(16) NOT NULL,
    base_currency VARCHAR(16) NOT NULL,
    quote_currency VARCHAR(16) NOT NULL,
    rate NUMERIC(19, 6) NOT NULL CHECK (rate > 0),
    valid_from TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_fx_rates_pair_valid_from
    ON fx_rates (currency_pair, valid_from DESC, id DESC);

CREATE TABLE receivables (
    id BIGSERIAL PRIMARY KEY,
    assignor_name VARCHAR(160) NOT NULL,
    receivable_type VARCHAR(40) NOT NULL,
    face_value NUMERIC(19, 2) NOT NULL CHECK (face_value > 0),
    term_months INTEGER NOT NULL CHECK (term_months > 0),
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'SETTLED')),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_receivables_assignor_status
    ON receivables (assignor_name, status);

CREATE TABLE settlements (
    id BIGSERIAL PRIMARY KEY,
    receivable_id BIGINT NOT NULL UNIQUE REFERENCES receivables (id),
    payment_currency VARCHAR(8) NOT NULL CHECK (payment_currency IN ('BRL', 'USD')),
    base_rate NUMERIC(19, 6) NOT NULL,
    spread_rate NUMERIC(19, 6) NOT NULL,
    fx_rate_used NUMERIC(19, 6) NOT NULL CHECK (fx_rate_used > 0),
    present_value_brl NUMERIC(19, 2) NOT NULL,
    discount_amount_brl NUMERIC(19, 2) NOT NULL,
    settled_amount NUMERIC(19, 2) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL UNIQUE,
    settled_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_settlements_settled_at
    ON settlements (settled_at);

CREATE INDEX idx_settlements_payment_currency
    ON settlements (payment_currency);

CREATE TABLE idempotency_keys (
    idempotency_key VARCHAR(128) PRIMARY KEY,
    request_hash VARCHAR(64) NOT NULL,
    http_status INTEGER NOT NULL,
    response_body TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);