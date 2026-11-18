CREATE TABLE bank_customer (
                               id             UUID PRIMARY KEY,
                               customer_type  VARCHAR(16)  NOT NULL,
                               full_name      VARCHAR(255) NOT NULL,
                               email          VARCHAR(255) NOT NULL UNIQUE,
                               password_hash  VARCHAR(255),
                               created_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE account (
                         id               UUID PRIMARY KEY,
                         customer_id      UUID          NOT NULL REFERENCES bank_customer(id),
                         account_number   VARCHAR(34)   NOT NULL UNIQUE,
                         currency         VARCHAR(3)    NOT NULL,
                         balance          NUMERIC(19,4) NOT NULL DEFAULT 0,
                         reserved_balance NUMERIC(19,4) NOT NULL DEFAULT 0,
                         version          BIGINT        NOT NULL DEFAULT 0,
                         CONSTRAINT chk_balance_nonneg      CHECK (balance >= 0),
                         CONSTRAINT chk_reserved_nonneg     CHECK (reserved_balance >= 0),
                         CONSTRAINT chk_reserved_le_balance CHECK (reserved_balance <= balance)
);

CREATE TABLE card (
                      id              UUID PRIMARY KEY,
                      account_id      UUID         NOT NULL REFERENCES account(id),
                      pan_ciphertext  VARCHAR(512) NOT NULL,
                      pan_hash        VARCHAR(64)  NOT NULL UNIQUE,
                      last4           VARCHAR(4)   NOT NULL,
                      expiry_month    SMALLINT     NOT NULL CHECK (expiry_month BETWEEN 1 AND 12),
                      expiry_year     SMALLINT     NOT NULL,
                      cardholder_name VARCHAR(100) NOT NULL
);
CREATE INDEX idx_card_account ON card(account_id);

CREATE TABLE merchant (
                          id                  UUID PRIMARY KEY,
                          psp_merchant_id     VARCHAR(64)  NOT NULL UNIQUE,
                          name                VARCHAR(255) NOT NULL,
                          account_id          UUID         NOT NULL REFERENCES account(id),
                          hmac_key_ciphertext VARCHAR(512) NOT NULL,
                          callback_url        VARCHAR(512) NOT NULL,
                          active              BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE bank_transaction (
                                  id                    UUID PRIMARY KEY,
                                  merchant_id           UUID          NOT NULL REFERENCES merchant(id),
                                  payer_account_id      UUID          REFERENCES account(id),
                                  stan                  VARCHAR(32)   NOT NULL,
                                  psp_timestamp         TIMESTAMP WITH TIME ZONE NOT NULL,
                                  amount                NUMERIC(19,4) NOT NULL CHECK (amount > 0),
                                  currency              VARCHAR(3)    NOT NULL,
                                  method                VARCHAR(16)   NOT NULL,
                                  payment_id            VARCHAR(64)   NOT NULL UNIQUE,
                                  payment_url           VARCHAR(512)  NOT NULL,
                                  return_url            VARCHAR(512),
                                  expires_at            TIMESTAMP WITH TIME ZONE NOT NULL,
                                  used                  BOOLEAN       NOT NULL DEFAULT FALSE,
                                  amount_rsd            NUMERIC(19,4),
                                  exchange_rate         NUMERIC(19,8),
                                  global_transaction_id VARCHAR(64)   UNIQUE,
                                  acquirer_timestamp    TIMESTAMP WITH TIME ZONE,
                                  status                VARCHAR(16)   NOT NULL,
                                  failure_reason        VARCHAR(64),
                                  version               BIGINT        NOT NULL DEFAULT 0,
                                  created_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                  updated_at            TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                  CONSTRAINT uq_tx_merchant_stan_ts UNIQUE (merchant_id, stan, psp_timestamp)
);
CREATE INDEX idx_tx_status_expires ON bank_transaction(status, expires_at);

CREATE TABLE callback_outbox (
                                 id              UUID PRIMARY KEY,
                                 transaction_id  UUID          NOT NULL REFERENCES bank_transaction(id),
                                 event_id        VARCHAR(64)   NOT NULL UNIQUE,
                                 payload         VARCHAR(4000) NOT NULL,
                                 status          VARCHAR(16)   NOT NULL,
                                 attempts        INT           NOT NULL DEFAULT 0,
                                 next_attempt_at TIMESTAMP WITH TIME ZONE,
                                 last_error      VARCHAR(255),
                                 created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_outbox_due ON callback_outbox(status, next_attempt_at);

CREATE TABLE audit_event (
                             id          UUID PRIMARY KEY,
                             actor_id    VARCHAR(128) NOT NULL,
                             action      VARCHAR(64)  NOT NULL,
                             resource_id VARCHAR(128),
                             ip_address  VARCHAR(45),
                             created_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_audit_resource ON audit_event(resource_id);