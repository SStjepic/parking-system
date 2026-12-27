CREATE TABLE payment_methods (
    id               UUID         PRIMARY KEY,
    code             VARCHAR(16)  NOT NULL,
    name             VARCHAR(64)  NOT NULL,
    enabled_globally BOOLEAN      NOT NULL,
    CONSTRAINT uq_payment_methods_code UNIQUE (code),
    CONSTRAINT ck_payment_methods_code CHECK (code IN ('CARD', 'QR'))
);

INSERT INTO payment_methods (id, code, name, enabled_globally)
VALUES ('00000000-0000-0000-0000-000000000001', 'CARD', 'Kartično plaćanje', TRUE),
       ('00000000-0000-0000-0000-000000000002', 'QR', 'QR plaćanje', TRUE);

CREATE TABLE merchant_payment_methods (
    id          UUID                     PRIMARY KEY,
    merchant_id UUID                     NOT NULL,
    method_id   UUID                     NOT NULL,
    status      VARCHAR(16)              NOT NULL,
    config_public JSONB                  NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_by  UUID                     NOT NULL,
    CONSTRAINT fk_merchant_payment_methods_merchant
        FOREIGN KEY (merchant_id) REFERENCES merchants (id),
    CONSTRAINT fk_merchant_payment_methods_method
        FOREIGN KEY (method_id) REFERENCES payment_methods (id),
    CONSTRAINT fk_merchant_payment_methods_updated_by
        FOREIGN KEY (updated_by) REFERENCES psp_users (id),
    CONSTRAINT uq_merchant_payment_methods_merchant_method UNIQUE (merchant_id, method_id),
    CONSTRAINT ck_merchant_payment_methods_status CHECK (status IN ('INACTIVE', 'ACTIVE'))
);

CREATE INDEX ix_merchant_payment_methods_merchant_status
    ON merchant_payment_methods (merchant_id, status);