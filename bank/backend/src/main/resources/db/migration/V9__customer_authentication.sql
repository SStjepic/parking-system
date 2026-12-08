ALTER TABLE bank_customer ADD COLUMN password_changed_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE bank_customer ADD COLUMN totp_secret_ciphertext VARCHAR(512);
ALTER TABLE bank_customer ADD COLUMN mfa_enabled BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE bank_customer ADD COLUMN last_totp_step BIGINT;
ALTER TABLE bank_customer ADD COLUMN failed_login_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE bank_customer ADD COLUMN mfa_failed_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE bank_customer ADD COLUMN locked_until TIMESTAMP WITH TIME ZONE;
ALTER TABLE bank_customer ADD COLUMN last_login_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE bank_customer ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE bank_customer ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE bank_customer ADD CONSTRAINT chk_customer_mfa_secret
    CHECK (mfa_enabled = FALSE OR totp_secret_ciphertext IS NOT NULL);
ALTER TABLE bank_customer ADD CONSTRAINT chk_customer_login_attempts CHECK (failed_login_attempts >= 0);
ALTER TABLE bank_customer ADD CONSTRAINT chk_customer_mfa_attempts CHECK (mfa_failed_attempts >= 0);