ALTER TABLE payment_methods
    DROP CONSTRAINT ck_payment_methods_code;

ALTER TABLE payment_methods
    ADD CONSTRAINT ck_payment_methods_code CHECK (code IN ('CARD', 'QR', 'PAYPAL'));

INSERT INTO payment_methods (id, code, name, enabled_globally)
VALUES ('00000000-0000-0000-0000-000000000003', 'PAYPAL', 'PayPal', TRUE);

ALTER TABLE merchant_payment_methods
    ADD COLUMN config_secret_enc text;

CREATE TABLE paypal_payments (
    id                    uuid          PRIMARY KEY,
    transaction_id        uuid          NOT NULL UNIQUE REFERENCES transactions (id),
    paypal_order_id       varchar(36)   UNIQUE,
    approval_url          varchar(2048),
    provider_amount       numeric(19,2),
    provider_currency     varchar(3),
    source_rate_to_rsd    numeric(19,8),
    target_rate_to_rsd    numeric(19,8),
    create_request_id     varchar(108)  NOT NULL UNIQUE,
    capture_request_id    varchar(108)  NOT NULL UNIQUE,
    capture_id            varchar(64),
    credentials_enc       text,
    cancelled_at          timestamptz,
    created_at            timestamptz   NOT NULL,
    updated_at            timestamptz   NOT NULL,
    CONSTRAINT ck_paypal_payment_quote CHECK (
        (provider_amount IS NULL AND provider_currency IS NULL
            AND source_rate_to_rsd IS NULL AND target_rate_to_rsd IS NULL)
        OR (provider_amount IS NOT NULL AND provider_amount > 0
            AND provider_currency IS NOT NULL
            AND source_rate_to_rsd IS NOT NULL AND source_rate_to_rsd > 0
            AND target_rate_to_rsd IS NOT NULL AND target_rate_to_rsd > 0)
    ),
    CONSTRAINT ck_paypal_payment_order CHECK (
        (paypal_order_id IS NULL AND approval_url IS NULL)
        OR (paypal_order_id IS NOT NULL AND approval_url IS NOT NULL)
    )
);
