ALTER TABLE merchant ADD COLUMN psp_customer_id UUID;

UPDATE merchant
SET psp_customer_id = (
    SELECT customer_id
    FROM account
    WHERE account.id = merchant.account_id
);

ALTER TABLE merchant ALTER COLUMN psp_customer_id SET NOT NULL;
ALTER TABLE merchant ADD CONSTRAINT fk_merchant_psp_customer
    FOREIGN KEY (psp_customer_id) REFERENCES bank_customer(id);
ALTER TABLE merchant ADD CONSTRAINT uq_merchant_psp_customer UNIQUE (psp_customer_id);
ALTER TABLE merchant DROP COLUMN account_id;