
-- 1. CUSTOMERS
CREATE TABLE customers (
                           id UUID PRIMARY KEY,
                           first_name VARCHAR(100) NOT NULL,
                           last_name VARCHAR(100) NOT NULL,
                           email VARCHAR(255) NOT NULL UNIQUE,
                           created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                           updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. CURRENCIES
CREATE TABLE currencies (
                            code VARCHAR(3) PRIMARY KEY,
                            name VARCHAR(50) NOT NULL,
                            symbol VARCHAR(5) NOT NULL,
                            decimal_places SMALLINT NOT NULL DEFAULT 2,
                            CONSTRAINT chk_currency_decimal_places
                                CHECK (decimal_places BETWEEN 0 AND 4)
);

-- 3. ACCOUNTS
CREATE TABLE accounts (
                          id UUID PRIMARY KEY,
                          customer_id UUID REFERENCES customers(id),
                          account_number VARCHAR(30) NOT NULL UNIQUE,
                          currency_code VARCHAR(3) NOT NULL REFERENCES currencies(code),
                          balance NUMERIC(19,4) NOT NULL DEFAULT 0,
                          account_type VARCHAR(20) NOT NULL DEFAULT 'CUSTOMER',
                          status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
                          created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

                          CONSTRAINT chk_account_balance CHECK (balance >= 0),

                          CONSTRAINT chk_account_type
                              CHECK (account_type IN ('CUSTOMER', 'SYSTEM')),

                          CONSTRAINT chk_account_status
                              CHECK (status IN ('ACTIVE', 'PASSIVE', 'BLOCKED')),

                          CONSTRAINT chk_account_owner
                              CHECK (
                                  (account_type = 'CUSTOMER' AND customer_id IS NOT NULL)
                                      OR
                                  (account_type = 'SYSTEM' AND customer_id IS NULL)
                                  )
);

CREATE INDEX idx_accounts_customer
    ON accounts(customer_id);

-- 4. TRANSACTIONS
CREATE TABLE transactions (
                              id UUID PRIMARY KEY,
                              transaction_no VARCHAR(50) NOT NULL UNIQUE,
                              transaction_type VARCHAR(20) NOT NULL,
                              status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                              source_account_id UUID NOT NULL REFERENCES accounts(id),
                              destination_account_id UUID NOT NULL REFERENCES accounts(id),
                              currency_code VARCHAR(3) NOT NULL REFERENCES currencies(code),
                              amount NUMERIC(19,4) NOT NULL,
                              description VARCHAR(500),
                              created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                              completed_at TIMESTAMP,

                              CONSTRAINT chk_transaction_amount CHECK (amount > 0),

                              CONSTRAINT chk_transaction_accounts
                                  CHECK (source_account_id <> destination_account_id),

                              CONSTRAINT chk_transaction_type
                                  CHECK (transaction_type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER')),

                              CONSTRAINT chk_transaction_status
                                  CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'CANCELLED'))
);

CREATE INDEX idx_transactions_created_at
    ON transactions(created_at);

CREATE INDEX idx_transactions_status
    ON transactions(status);

-- 5. LEDGER ENTRIES
CREATE TABLE ledger_entries (
                                id UUID PRIMARY KEY,
                                transaction_id UUID NOT NULL REFERENCES transactions(id),
                                account_id UUID NOT NULL REFERENCES accounts(id),
                                entry_type VARCHAR(10) NOT NULL,
                                amount NUMERIC(19,4) NOT NULL,
                                created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                CONSTRAINT chk_ledger_amount CHECK (amount > 0),

                                CONSTRAINT chk_ledger_entry_type
                                    CHECK (entry_type IN ('DEBIT', 'CREDIT')),

                                CONSTRAINT uq_transaction_account
                                    UNIQUE (transaction_id, account_id)
);

CREATE INDEX idx_ledger_account
    ON ledger_entries(account_id, created_at DESC);

-- 6. IDEMPOTENCY KEYS
CREATE TABLE idempotency_keys (
                                  id UUID PRIMARY KEY,
                                  customer_id UUID NOT NULL REFERENCES customers(id),
                                  idempotency_key VARCHAR(100) NOT NULL,
                                  request_hash VARCHAR(64) NOT NULL,
                                  transaction_id UUID REFERENCES transactions(id),
                                  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                  CONSTRAINT uq_customer_idempotency
                                      UNIQUE (customer_id, idempotency_key)
);

-- INITIAL CURRENCIES
INSERT INTO currencies (code, name, symbol, decimal_places)
VALUES
    ('TRY', 'Turkish Lira', '₺', 2),
    ('USD', 'US Dollar', '$', 2),
    ('EUR', 'Euro', '€', 2);

-- INTERNAL CLEARING ACCOUNTS
INSERT INTO accounts (
    id, account_number, currency_code, account_type, status
)
VALUES
    (gen_random_uuid(), 'SYS-CLEARING-TRY', 'TRY', 'SYSTEM', 'ACTIVE'),
    (gen_random_uuid(), 'SYS-CLEARING-USD', 'USD', 'SYSTEM', 'ACTIVE'),
    (gen_random_uuid(), 'SYS-CLEARING-EUR', 'EUR', 'SYSTEM', 'ACTIVE');
