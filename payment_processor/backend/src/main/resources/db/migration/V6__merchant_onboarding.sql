CREATE TABLE merchants (
    id            UUID PRIMARY KEY,
    name          VARCHAR(150)             NOT NULL,
    contact_email VARCHAR(254)             NOT NULL,
    status        VARCHAR(16)              NOT NULL,
    created_by    UUID                     NOT NULL,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_merchants_contact_email UNIQUE (contact_email),
    CONSTRAINT fk_merchants_created_by FOREIGN KEY (created_by) REFERENCES psp_users (id),
    CONSTRAINT ck_merchants_status CHECK (status IN ('ACTIVE', 'DISABLED'))
);

ALTER TABLE psp_users ADD COLUMN merchant_id UUID;
ALTER TABLE psp_users ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE psp_users ADD COLUMN temp_password_expires_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE psp_users ADD COLUMN password_changed_at TIMESTAMP WITH TIME ZONE;

INSERT INTO merchants (id, name, contact_email, status, created_by, created_at)
SELECT merchant_user.id,
       SUBSTRING(merchant_user.email, 1, 150),
       merchant_user.email,
       'ACTIVE',
       (SELECT admin_user.id FROM psp_users admin_user
        WHERE admin_user.role = 'SUPER_ADMIN' ORDER BY admin_user.created_at LIMIT 1),
       merchant_user.created_at
FROM psp_users merchant_user
WHERE merchant_user.role = 'MERCHANT';

UPDATE psp_users SET merchant_id = id WHERE role = 'MERCHANT';

ALTER TABLE psp_users
    ADD CONSTRAINT fk_psp_users_merchant FOREIGN KEY (merchant_id) REFERENCES merchants (id);
ALTER TABLE psp_users
    ADD CONSTRAINT ck_psp_users_merchant CHECK ((role = 'MERCHANT') = (merchant_id IS NOT NULL));

CREATE TABLE merchant_emails (
    id                       UUID PRIMARY KEY,
    merchant_id              UUID                     NOT NULL,
    type                     VARCHAR(32)              NOT NULL,
    recipient                VARCHAR(254)             NOT NULL,
    merchant_name            VARCHAR(150)             NOT NULL,
    temp_password_enc        VARCHAR(512),
    temp_password_expires_at TIMESTAMP WITH TIME ZONE,
    status                   VARCHAR(16)              NOT NULL,
    attempts                 INT                      NOT NULL DEFAULT 0,
    next_attempt_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    last_error               VARCHAR(500),
    created_at               TIMESTAMP WITH TIME ZONE NOT NULL,
    sent_at                  TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_merchant_emails_merchant FOREIGN KEY (merchant_id) REFERENCES merchants (id),
    CONSTRAINT ck_merchant_emails_type CHECK (type IN ('ACCOUNT_CREATED')),
    CONSTRAINT ck_merchant_emails_status CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
    CONSTRAINT ck_merchant_emails_attempts CHECK (attempts >= 0),
    CONSTRAINT ck_merchant_emails_pending_secret CHECK
        (status <> 'PENDING' OR (temp_password_enc IS NOT NULL AND temp_password_expires_at IS NOT NULL))
);

CREATE INDEX ix_merchant_emails_due ON merchant_emails (status, next_attempt_at);