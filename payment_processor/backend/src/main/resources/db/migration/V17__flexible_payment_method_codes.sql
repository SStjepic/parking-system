ALTER TABLE payment_methods
    DROP CONSTRAINT ck_payment_methods_code;

ALTER TABLE payment_methods
    ADD CONSTRAINT ck_payment_methods_code
        CHECK (length(trim(code)) > 0 AND code = upper(code));

ALTER TABLE transactions
    ADD CONSTRAINT ck_transactions_payment_method_code
        CHECK (payment_method IS NULL
            OR (length(trim(payment_method)) > 0 AND payment_method = upper(payment_method)));

ALTER TABLE transactions
    ADD CONSTRAINT fk_transactions_payment_method
        FOREIGN KEY (payment_method) REFERENCES payment_methods (code);
