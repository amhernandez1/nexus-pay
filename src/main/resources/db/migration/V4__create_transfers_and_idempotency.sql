CREATE TABLE transfers (
    id UUID PRIMARY KEY,
    source_account_id UUID NOT NULL REFERENCES accounts (id),
    target_account_id UUID NOT NULL REFERENCES accounts (id),
    amount NUMERIC(11, 2) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    source_balance NUMERIC(11, 2) NOT NULL,
    CONSTRAINT ck_transfers_accounts CHECK (source_account_id <> target_account_id),
    CONSTRAINT ck_transfers_amount CHECK (amount > 0.00 AND amount <= 100000000.00),
    CONSTRAINT ck_transfers_currency CHECK (currency = 'XTS'),
    CONSTRAINT ck_transfers_source_balance CHECK (source_balance BETWEEN 0.00 AND 999999999.99)
);

ALTER TABLE movements
    DROP CONSTRAINT ck_movements_type,
    ALTER COLUMN type TYPE VARCHAR(12),
    ADD COLUMN transfer_id UUID REFERENCES transfers (id),
    ADD CONSTRAINT ck_movements_type CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER_IN', 'TRANSFER_OUT')),
    ADD CONSTRAINT ck_movements_transfer_reference CHECK (
        (type IN ('DEPOSIT', 'WITHDRAWAL') AND transfer_id IS NULL)
        OR (type IN ('TRANSFER_IN', 'TRANSFER_OUT') AND transfer_id IS NOT NULL)
    ),
    ADD CONSTRAINT uk_movements_transfer_type UNIQUE (transfer_id, type);

CREATE TABLE idempotency_keys (
    user_id UUID NOT NULL REFERENCES users (id),
    idempotency_key VARCHAR(128) COLLATE "C" NOT NULL,
    source_account_id UUID NOT NULL,
    target_account_id UUID NOT NULL,
    amount NUMERIC(11, 2) NOT NULL,
    transfer_id UUID NOT NULL UNIQUE,
    PRIMARY KEY (user_id, idempotency_key),
    CONSTRAINT ck_idempotency_key_format CHECK (idempotency_key ~ '^[A-Za-z0-9._:-]{1,128}$'),
    CONSTRAINT ck_idempotency_accounts CHECK (source_account_id <> target_account_id),
    CONSTRAINT ck_idempotency_amount CHECK (amount > 0.00 AND amount <= 100000000.00),
    CONSTRAINT fk_idempotency_transfer FOREIGN KEY (transfer_id) REFERENCES transfers (id)
        DEFERRABLE INITIALLY DEFERRED
);
