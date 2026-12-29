CREATE TABLE merchant_refund_requests (
    id              UUID PRIMARY KEY,
    transaction_id  UUID                     NOT NULL UNIQUE REFERENCES transactions (id),
    status          VARCHAR(16)              NOT NULL,
    attempts        INTEGER                  NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    lease_until     TIMESTAMP WITH TIME ZONE,
    last_error      VARCHAR(200),
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    reversed_at     TIMESTAMP WITH TIME ZONE,
    version         BIGINT                   NOT NULL DEFAULT 0,
    CONSTRAINT ck_merchant_refund_status CHECK (status IN ('PENDING', 'REVERSED', 'FAILED')),
    CONSTRAINT ck_merchant_refund_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_merchant_refund_reversed CHECK (
        (status = 'REVERSED' AND reversed_at IS NOT NULL)
        OR (status <> 'REVERSED' AND reversed_at IS NULL))
);
CREATE INDEX ix_merchant_refund_due
    ON merchant_refund_requests (next_attempt_at, lease_until) WHERE status = 'PENDING';

ALTER TABLE merchant_webhook_events ADD COLUMN event_type VARCHAR(16) NOT NULL DEFAULT 'PAYMENT';
ALTER TABLE merchant_webhook_events DROP CONSTRAINT ck_webhook_reported_status;
ALTER TABLE merchant_webhook_events DROP CONSTRAINT uq_webhook_transaction_status;
ALTER TABLE merchant_webhook_events ADD CONSTRAINT ck_webhook_event_type
    CHECK (event_type IN ('PAYMENT', 'REFUND'));
ALTER TABLE merchant_webhook_events ADD CONSTRAINT ck_webhook_reported_status CHECK (
    (event_type = 'PAYMENT' AND reported_status IN ('SUCCESS', 'FAILED', 'ERROR', 'EXPIRED'))
    OR (event_type = 'REFUND' AND reported_status = 'REFUNDED'));
ALTER TABLE merchant_webhook_events ADD CONSTRAINT uq_webhook_transaction_event
    UNIQUE (transaction_id, event_type, reported_status);