-- Statuses and transitions: ADR 0010. Order types: ADR 0002.
CREATE TABLE parking_sessions (
    id         UUID PRIMARY KEY,
    user_id    UUID                     NOT NULL,
    vehicle_id UUID                     NOT NULL,
    zone_id    UUID                     NOT NULL,
    status     VARCHAR(20)              NOT NULL,
    start_time TIMESTAMP WITH TIME ZONE,
    end_time   TIMESTAMP WITH TIME ZONE,
    version    BIGINT                   NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_parking_sessions_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_parking_sessions_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicles (id),
    CONSTRAINT fk_parking_sessions_zone FOREIGN KEY (zone_id) REFERENCES parking_zones (id),
    CONSTRAINT ck_parking_sessions_status CHECK (status IN ('PENDING_PAYMENT', 'ACTIVE', 'EXPIRED', 'CANCELLED')),
    CONSTRAINT ck_parking_sessions_times CHECK (
        (status IN ('ACTIVE', 'EXPIRED') AND start_time IS NOT NULL AND end_time > start_time)
        OR (status IN ('PENDING_PAYMENT', 'CANCELLED') AND start_time IS NULL AND end_time IS NULL))
);
CREATE INDEX ix_parking_sessions_vehicle_status ON parking_sessions (vehicle_id, status);
CREATE INDEX ix_parking_sessions_user ON parking_sessions (user_id);

CREATE TABLE parking_orders (
    id                 UUID PRIMARY KEY,
    session_id         UUID                     NOT NULL,
    user_id            UUID                     NOT NULL,
    type               VARCHAR(10)              NOT NULL,
    status             VARCHAR(20)              NOT NULL,
    duration_min       INTEGER                  NOT NULL,
    amount             NUMERIC(19,2)            NOT NULL,
    currency           VARCHAR(3)               NOT NULL,
    merchant_order_id  UUID                     NOT NULL,
    idempotency_key    UUID                     NOT NULL,
    psp_transaction_id VARCHAR(64),
    version            BIGINT                   NOT NULL,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_parking_orders_session FOREIGN KEY (session_id) REFERENCES parking_sessions (id),
    CONSTRAINT fk_parking_orders_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT uq_parking_orders_merchant_order UNIQUE (merchant_order_id),
    CONSTRAINT uq_parking_orders_psp_transaction UNIQUE (psp_transaction_id),
    CONSTRAINT uq_parking_orders_idempotency UNIQUE (user_id, idempotency_key),
    CONSTRAINT ck_parking_orders_type CHECK (type IN ('INITIAL', 'EXTENSION')),
    CONSTRAINT ck_parking_orders_status CHECK (status IN ('CREATED', 'PENDING_PAYMENT', 'PAID', 'FAILED',
        'CANCELLED', 'REFUND_PENDING', 'REFUNDED')),
    CONSTRAINT ck_parking_orders_duration CHECK (duration_min > 0 AND duration_min % 60 = 0),
    CONSTRAINT ck_parking_orders_amount CHECK (amount > 0),
    -- PAID/FAILED may lack it: a webhook can arrive for an order whose init response was lost.
    CONSTRAINT ck_parking_orders_pending CHECK (status <> 'PENDING_PAYMENT' OR psp_transaction_id IS NOT NULL)
);
CREATE INDEX ix_parking_orders_session ON parking_orders (session_id);

CREATE TABLE status_history (
    id          UUID PRIMARY KEY,
    entity_type VARCHAR(10)              NOT NULL,
    entity_id   UUID                     NOT NULL,
    old_status  VARCHAR(20),
    new_status  VARCHAR(20)              NOT NULL,
    reason        VARCHAR(200),
    -- NULL: a system change (PSP webhook, scheduled job), not a user request.
    actor_user_id UUID,
    changed_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_status_history_actor_user FOREIGN KEY (actor_user_id) REFERENCES users (id),
    CONSTRAINT ck_status_history_entity CHECK (entity_type IN ('SESSION', 'ORDER'))
);
CREATE INDEX ix_status_history_entity ON status_history (entity_type, entity_id, changed_at);
CREATE INDEX ix_status_history_actor_user ON status_history (actor_user_id);
