-- Payment confirmation by the PSP webhook (ADR 0010, ADR 0017).
ALTER TABLE parking_orders ADD COLUMN paid_at TIMESTAMP WITH TIME ZONE;
-- A SUCCESS was applied exactly when the order reached PAID or a refund state.
ALTER TABLE parking_orders ADD CONSTRAINT ck_parking_orders_paid_at CHECK (
    (status IN ('PAID', 'REFUND_PENDING', 'REFUNDED') AND paid_at IS NOT NULL)
    OR (status NOT IN ('PAID', 'REFUND_PENDING', 'REFUNDED') AND paid_at IS NULL));

-- One row per signed event for a known order; the primary key makes redelivery a no-op.
CREATE TABLE webhook_events (
    event_id    VARCHAR(64)              PRIMARY KEY,
    order_id    UUID                     NOT NULL,
    status      VARCHAR(10)              NOT NULL,
    received_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_webhook_events_order FOREIGN KEY (order_id) REFERENCES parking_orders (id),
    CONSTRAINT ck_webhook_events_status CHECK (status IN ('SUCCESS', 'FAILED', 'ERROR', 'EXPIRED'))
);
CREATE INDEX ix_webhook_events_order ON webhook_events (order_id);
