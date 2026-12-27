CREATE TABLE transactions (
                              id                 uuid          PRIMARY KEY,
                              merchant_id        uuid          NOT NULL REFERENCES merchants (id),
                              merchant_order_id  varchar(64)   NOT NULL,
                              amount             numeric(19,4) NOT NULL CHECK (amount > 0),
                              currency           varchar(3)    NOT NULL,
                              merchant_timestamp timestamptz   NOT NULL,
                              status             varchar(16)   NOT NULL,
                              payment_method     varchar(16),
                              payment_token      varchar(64)   NOT NULL,
                              expires_at         timestamptz   NOT NULL,
                              created_at         timestamptz   NOT NULL,
                              updated_at         timestamptz   NOT NULL,
                              CONSTRAINT uq_transactions_merchant_order UNIQUE (merchant_id, merchant_order_id),
                              CONSTRAINT uq_transactions_payment_token  UNIQUE (payment_token),
                              CONSTRAINT ck_transactions_status
                                  CHECK (status IN ('CREATED', 'PENDING', 'SUCCESS', 'FAILED', 'ERROR', 'EXPIRED'))
);

-- Used by the future expiry job: finds unpaid transactions whose payment window has passed.
CREATE INDEX ix_transactions_created_expiry ON transactions (expires_at) WHERE status = 'CREATED';

CREATE TABLE transaction_status_history (
                                            id             uuid        PRIMARY KEY,
                                            transaction_id uuid        NOT NULL REFERENCES transactions (id),
                                            old_status     varchar(16),
                                            new_status     varchar(16) NOT NULL,
                                            source         varchar(32) NOT NULL,
                                            created_at     timestamptz NOT NULL
);

CREATE INDEX ix_status_history_transaction ON transaction_status_history (transaction_id, created_at);