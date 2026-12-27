-- Seller tax id (PIB) is sent to the bank with every payment. Nullable so existing rows stay valid;
-- set it for existing merchants before they take payments, e.g.:
--   UPDATE merchants SET tax_id = '123456789' WHERE id = '...';
ALTER TABLE merchants ADD COLUMN tax_id varchar(9);
ALTER TABLE merchants
    ADD CONSTRAINT ck_merchants_tax_id CHECK (tax_id IS NULL OR tax_id ~ '^[0-9]{9}$');

CREATE TABLE bank_payments (
                               id                    uuid          PRIMARY KEY,
                               transaction_id        uuid          NOT NULL REFERENCES transactions (id),
                               stan                  varchar(32)   NOT NULL,
                               psp_timestamp         timestamptz   NOT NULL,
                               bank_payment_id       varchar(128),
                               payment_url           varchar(2048),
                               bank_expires_at       timestamptz,
                               amount_rsd            numeric(19,2),
                               exchange_rate         numeric(19,8),
                               bank_status           varchar(16),
                               global_transaction_id varchar(128),
                               acquirer_timestamp    timestamptz,
                               failure_reason        varchar(64),
                               created_at            timestamptz   NOT NULL,
                               updated_at            timestamptz   NOT NULL,
                               CONSTRAINT uq_bank_payments_transaction UNIQUE (transaction_id),
                               CONSTRAINT uq_bank_payments_stan        UNIQUE (stan),
                               CONSTRAINT ck_bank_payments_status
                                   CHECK (bank_status IS NULL
                                       OR bank_status IN ('CREATED', 'RESERVED', 'FAILED', 'EXPIRED', 'REVERSED'))
);

-- Used by the future reconciliation job: payments the bank has not reported on yet.
CREATE INDEX ix_bank_payments_open ON bank_payments (created_at)
    WHERE bank_status IS NULL OR bank_status = 'CREATED';

CREATE TABLE bank_callback_events (
                                      event_id       varchar(128) PRIMARY KEY,
                                      transaction_id uuid         NOT NULL REFERENCES transactions (id),
                                      outcome        varchar(16)  NOT NULL,
                                      received_at    timestamptz  NOT NULL,
                                      CONSTRAINT ck_bank_callback_outcome CHECK (outcome IN ('APPLIED', 'IGNORED', 'MISMATCH'))
);