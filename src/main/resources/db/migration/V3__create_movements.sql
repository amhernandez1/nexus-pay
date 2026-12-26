CREATE TABLE movements (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL,
    type VARCHAR(10) NOT NULL,
    amount NUMERIC(11, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_movements_account FOREIGN KEY (account_id) REFERENCES accounts (id),
    CONSTRAINT ck_movements_type CHECK (type IN ('DEPOSIT', 'WITHDRAWAL')),
    CONSTRAINT ck_movements_amount CHECK (amount > 0.00 AND amount <= 100000000.00),
    CONSTRAINT ck_movements_currency CHECK (currency = 'XTS')
);

CREATE INDEX idx_movements_account_created_id ON movements (account_id, created_at DESC, id DESC);
