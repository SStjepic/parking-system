ALTER TABLE bank_customer ADD COLUMN tax_id VARCHAR(9);
ALTER TABLE bank_customer ADD CONSTRAINT uq_customer_tax_id UNIQUE (tax_id);
ALTER TABLE bank_customer ADD CONSTRAINT chk_customer_tax_id CHECK (
    (customer_type = 'BUSINESS' AND tax_id IS NOT NULL)
        OR (customer_type = 'INDIVIDUAL' AND tax_id IS NULL));

ALTER TABLE bank_transaction ADD COLUMN payee_account_id UUID NOT NULL;
ALTER TABLE bank_transaction ADD CONSTRAINT fk_tx_payee_account
    FOREIGN KEY (payee_account_id) REFERENCES account(id);
ALTER TABLE bank_transaction ADD COLUMN payee_tax_id VARCHAR(9) NOT NULL;