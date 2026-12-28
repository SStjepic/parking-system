CREATE TABLE parking_refund_requests (
    id               UUID PRIMARY KEY,
    parking_order_id UUID                     NOT NULL UNIQUE,
    status           VARCHAR(16)              NOT NULL,
    attempts         INTEGER                  NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    lease_until      TIMESTAMP WITH TIME ZONE,
    last_http_status INTEGER,
    last_error       VARCHAR(200),
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    submitted_at     TIMESTAMP WITH TIME ZONE,
    version          BIGINT                   NOT NULL,
    CONSTRAINT fk_parking_refund_order FOREIGN KEY (parking_order_id) REFERENCES parking_orders (id),
    CONSTRAINT ck_parking_refund_status CHECK (status IN ('PENDING', 'SUBMITTED', 'FAILED')),
    CONSTRAINT ck_parking_refund_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_parking_refund_submitted CHECK (
        (status = 'SUBMITTED' AND submitted_at IS NOT NULL)
        OR (status <> 'SUBMITTED' AND submitted_at IS NULL))
);
CREATE INDEX ix_parking_refund_due ON parking_refund_requests (status, next_attempt_at, lease_until);