CREATE TABLE merchant_webhook_events (
                                         id               uuid          PRIMARY KEY,          -- also the eventId sent to the merchant
                                         version          bigint        NOT NULL DEFAULT 0,
                                         transaction_id   uuid          NOT NULL REFERENCES transactions (id),
                                         merchant_id      uuid          NOT NULL REFERENCES merchants (id),
                                         reported_status  varchar(16)   NOT NULL,
                                         status           varchar(16)   NOT NULL,
                                         payload          text          NOT NULL,
                                         attempts         int           NOT NULL DEFAULT 0,
                                         next_attempt_at  timestamptz   NOT NULL,
                                         last_http_status int,
                                         last_error       varchar(500),
                                         created_at       timestamptz   NOT NULL,
                                         sent_at          timestamptz,
                                         CONSTRAINT ck_webhook_reported_status
                                             CHECK (reported_status IN ('SUCCESS', 'FAILED', 'ERROR', 'EXPIRED')),
                                         CONSTRAINT ck_webhook_status
                                             CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    -- One event per final status of a transaction. A late SUCCESS after FAILED is a different status.
                                         CONSTRAINT uq_webhook_transaction_status UNIQUE (transaction_id, reported_status)
);

-- Worker: due events, per merchant (fair claiming) and overall.
CREATE INDEX ix_webhook_events_due
    ON merchant_webhook_events (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX ix_webhook_events_merchant_due
    ON merchant_webhook_events (merchant_id, next_attempt_at) WHERE status = 'PENDING';