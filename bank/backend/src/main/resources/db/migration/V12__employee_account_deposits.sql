CREATE TABLE account_deposit (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES account(id),
    employee_id UUID NOT NULL REFERENCES bank_employee(id),
    idempotency_key UUID NOT NULL UNIQUE,
    amount NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL,
    description VARCHAR(250) NOT NULL,
    balance_before NUMERIC(19,4) NOT NULL,
    balance_after NUMERIC(19,4) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_account_deposit_balance_change CHECK (balance_after = balance_before + amount)
);

CREATE INDEX idx_account_deposit_account_created_at ON account_deposit(account_id, created_at);