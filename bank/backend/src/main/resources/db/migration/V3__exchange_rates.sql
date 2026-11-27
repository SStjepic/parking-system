CREATE TABLE exchange_rate (
                               id             UUID PRIMARY KEY,
                               currency_code  VARCHAR(3)   NOT NULL,
                               buy_rate       NUMERIC(19,8),
                               middle_rate    NUMERIC(19,8),
                               sell_rate      NUMERIC(19,8),
                               source         VARCHAR(64)  NOT NULL,
                               valid_for_date DATE         NOT NULL,
                               fetched_at     TIMESTAMP WITH TIME ZONE NOT NULL,
                               CONSTRAINT chk_rate_buy_positive    CHECK (buy_rate IS NULL OR buy_rate > 0),
                               CONSTRAINT chk_rate_middle_positive CHECK (middle_rate IS NULL OR middle_rate > 0),
                               CONSTRAINT chk_rate_sell_positive   CHECK (sell_rate IS NULL OR sell_rate > 0)
);
CREATE INDEX idx_exchange_rate_currency_fetched ON exchange_rate(currency_code, fetched_at);

ALTER TABLE account ADD CONSTRAINT chk_account_rsd CHECK (currency = 'RSD');