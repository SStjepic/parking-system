ALTER TABLE bank_employee ADD COLUMN mfa_failed_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE bank_employee ADD CONSTRAINT chk_employee_mfa_attempts CHECK (mfa_failed_attempts >= 0);