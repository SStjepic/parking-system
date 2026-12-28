ALTER TABLE webhook_events ADD COLUMN event_type VARCHAR(16) NOT NULL DEFAULT 'PAYMENT';
ALTER TABLE webhook_events DROP CONSTRAINT ck_webhook_events_status;
ALTER TABLE webhook_events ADD CONSTRAINT ck_webhook_events_status CHECK (
    (event_type = 'PAYMENT' AND status IN ('SUCCESS', 'FAILED', 'ERROR', 'EXPIRED'))
    OR (event_type = 'REFUND' AND status = 'REFUNDED'));
ALTER TABLE webhook_events ADD CONSTRAINT ck_webhook_events_type CHECK (event_type IN ('PAYMENT', 'REFUND'));