-- LedgerFlow initial schema
-- Money columns use NUMERIC(19,4). All timestamps are UTC (timestamptz).

CREATE EXTENSION IF NOT EXISTS pgcrypto;

CREATE TABLE users (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email           VARCHAR(255) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_users_email UNIQUE (email)
);

CREATE TABLE wallets (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID           NOT NULL,
    balance     NUMERIC(19, 4) NOT NULL DEFAULT 0.0000,
    currency    VARCHAR(3)     NOT NULL DEFAULT 'USD',
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT uq_wallets_user_id UNIQUE (user_id),
    CONSTRAINT fk_wallets_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT ck_wallets_balance_non_negative CHECK (balance >= 0),
    CONSTRAINT ck_wallets_currency_len CHECK (char_length(currency) = 3)
);

CREATE INDEX idx_wallets_user_id ON wallets (user_id);

CREATE TABLE transfers (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    sender_wallet_id   UUID           NOT NULL,
    receiver_wallet_id UUID           NOT NULL,
    amount             NUMERIC(19, 4) NOT NULL,
    status             VARCHAR(32)    NOT NULL,
    description        VARCHAR(255),
    created_at         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT fk_transfers_sender_wallet FOREIGN KEY (sender_wallet_id) REFERENCES wallets (id),
    CONSTRAINT fk_transfers_receiver_wallet FOREIGN KEY (receiver_wallet_id) REFERENCES wallets (id),
    CONSTRAINT ck_transfers_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_transfers_distinct_wallets CHECK (sender_wallet_id <> receiver_wallet_id),
    CONSTRAINT ck_transfers_status CHECK (status IN ('COMPLETED'))
);

CREATE INDEX idx_transfers_sender_wallet_id ON transfers (sender_wallet_id);
CREATE INDEX idx_transfers_receiver_wallet_id ON transfers (receiver_wallet_id);
CREATE INDEX idx_transfers_created_at ON transfers (created_at DESC);

CREATE TABLE ledger_entries (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    transfer_id   UUID           NOT NULL,
    wallet_id     UUID           NOT NULL,
    entry_type    VARCHAR(16)    NOT NULL,
    amount        NUMERIC(19, 4) NOT NULL,
    balance_after NUMERIC(19, 4) NOT NULL,
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT fk_ledger_entries_transfer FOREIGN KEY (transfer_id) REFERENCES transfers (id),
    CONSTRAINT fk_ledger_entries_wallet FOREIGN KEY (wallet_id) REFERENCES wallets (id),
    CONSTRAINT ck_ledger_entries_type CHECK (entry_type IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_ledger_entries_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_ledger_entries_balance_after_non_negative CHECK (balance_after >= 0)
);

CREATE INDEX idx_ledger_entries_wallet_id_created_at ON ledger_entries (wallet_id, created_at DESC);
CREATE INDEX idx_ledger_entries_transfer_id ON ledger_entries (transfer_id);

CREATE TABLE idempotency_keys (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         UUID         NOT NULL,
    idem_key        VARCHAR(128) NOT NULL,
    request_hash    VARCHAR(64)  NOT NULL,
    transfer_id     UUID,
    status          VARCHAR(32)  NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT fk_idempotency_keys_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_idempotency_keys_transfer FOREIGN KEY (transfer_id) REFERENCES transfers (id),
    CONSTRAINT uq_idempotency_keys_user_key UNIQUE (user_id, idem_key),
    CONSTRAINT ck_idempotency_keys_status CHECK (status IN ('IN_PROGRESS', 'COMPLETED'))
);

CREATE INDEX idx_idempotency_keys_user_id ON idempotency_keys (user_id);
