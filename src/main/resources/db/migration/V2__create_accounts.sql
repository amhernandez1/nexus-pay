CREATE TABLE accounts (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    balance NUMERIC(11, 2) NOT NULL DEFAULT 0.00,
    currency VARCHAR(3) NOT NULL DEFAULT 'XTS',
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_accounts_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_accounts_balance CHECK (balance BETWEEN 0.00 AND 999999999.99),
    CONSTRAINT ck_accounts_currency CHECK (currency = 'XTS')
);

CREATE INDEX idx_accounts_user_id ON accounts (user_id);
