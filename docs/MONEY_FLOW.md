# Money Flow in LedgerFlow (How Money Moves)

This document explains exactly how money moves in LedgerFlow.

---

## 1. The core rule

LedgerFlow uses a **double-entry ledger**.

For every successful transfer:
- **1 transfer record** is created (`transfers` table)
- **2 ledger entries** are created (`ledger_entries` table)
  - a **DEBIT** entry for the sender wallet
  - a **CREDIT** entry for the receiver wallet

This happens inside **one database transaction**.

If any step fails, everything rolls back.

---

## 2. Where money is stored

### Wallet balance (current state)
`wallets.balance` stores the current balance for each wallet.

- Type in DB: `NUMERIC(19,4)`
- Type in Java: `BigDecimal`

### Ledger entries (history / audit trail)
`ledger_entries` stores immutable movement records:
- who/which wallet (`wallet_id`)
- which transfer (`transfer_id`)
- type (`DEBIT` or `CREDIT`)
- amount
- `balance_after` (wallet balance after that entry)
- timestamp

The ledger is the audit trail. It explains *why* the balance changed.

---

## 3. Why `BigDecimal` (and not float/double)

Money must be exact.

`double`/`float` are binary floating-point types and can produce rounding errors.

Example problem with floating point (conceptually): `0.1 + 0.2` may not be exactly `0.3`.

So LedgerFlow uses:
- Java: `BigDecimal`
- PostgreSQL: `NUMERIC(19,4)`

This keeps values precise.

---

## 4. Example: Alice sends 150.00 to Bob

### Before transfer
- Alice wallet balance: `1000.0000`
- Bob wallet balance: `1000.0000`

### Request
`POST /api/transfers`
```json
{
  "receiverWalletId": "<bob-wallet-id>",
  "amount": 150.00,
  "description": "Lunch"
}
```

### What the service does

1. Lock Alice and Bob wallet rows (`PESSIMISTIC_WRITE`)
2. Check Alice has enough funds
3. Calculate new balances:
   - Alice: `1000.0000 - 150.0000 = 850.0000`
   - Bob:   `1000.0000 + 150.0000 = 1150.0000`
4. Save transfer row
5. Save ledger entries:
   - DEBIT  (Alice, 150.0000, balance_after 850.0000)
   - CREDIT (Bob,   150.0000, balance_after 1150.0000)
6. Commit

### After transfer
- Alice wallet balance: `850.0000`
- Bob wallet balance: `1150.0000`

### Ledger rows created

| Wallet | Type | Amount | Balance After |
|---|---|---:|---:|
| Alice | DEBIT | 150.0000 | 850.0000 |
| Bob | CREDIT | 150.0000 | 1150.0000 |

Total money in the system (between these two wallets) stays the same: `2000.0000`.

---

## 5. Visual money movement

```mermaid
flowchart LR
    A[Alice Wallet\n1000.0000] -->|DEBIT 150.0000| T[Transfer Record]
    T -->|CREDIT 150.0000| B[Bob Wallet\n1000.0000]

    A2[Alice Wallet After\n850.0000]
    B2[Bob Wallet After\n1150.0000]

    T -. commits .-> A2
    T -. commits .-> B2
```

The transfer is the business event. The ledger entries are the accounting records.

---

## 6. What gets written to the database

For one successful transfer, LedgerFlow writes:

1. `idempotency_keys` row (IN_PROGRESS -> COMPLETED)
2. `transfers` row
3. `ledger_entries` row (DEBIT)
4. `ledger_entries` row (CREDIT)
5. updates to both `wallets` balances

All in one `@Transactional` method.

```mermaid
sequenceDiagram
    autonumber
    participant TS as TransferService (@Transactional)
    participant DB as PostgreSQL

    TS->>DB: INSERT idempotency_keys (IN_PROGRESS)
    TS->>DB: SELECT wallets FOR UPDATE (lock rows)
    TS->>DB: UPDATE sender wallet balance (debit)
    TS->>DB: UPDATE receiver wallet balance (credit)
    TS->>DB: INSERT transfers
    TS->>DB: INSERT ledger_entries (DEBIT)
    TS->>DB: INSERT ledger_entries (CREDIT)
    TS->>DB: UPDATE idempotency_keys (COMPLETED)
    TS->>DB: COMMIT
```

If an error happens before commit, PostgreSQL rolls back the transaction.

---

## 7. How double spending is prevented

Double spending means the same money gets used twice.

LedgerFlow prevents this with:

### A) Pessimistic locking
When transferring, wallets are locked with:
- `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`)

This means other transactions must wait before modifying the same locked wallet rows.

### B) Deterministic lock order
Locks are taken in sorted wallet ID order:
- lock `min(senderId, receiverId)` first
- then lock `max(senderId, receiverId)`

This prevents deadlocks.

### C) Balance check inside the transaction
After locking, the service checks:
- `sender.balance >= amount`

If not enough funds, it throws `ConflictException("Insufficient funds")`.

### D) Atomic commit
Debit, credit, transfer, and ledger entries commit together.

---

## 8. How duplicate transfers are prevented (idempotency)

Network retries happen (timeouts, client retries, mobile reconnects). Without idempotency, the same transfer could be charged twice.

LedgerFlow requires:
- `Idempotency-Key` header on `POST /api/transfers`

The service stores idempotency records in `idempotency_keys` with:
- `user_id`
- `idem_key`
- `request_hash`
- `status` (`IN_PROGRESS` / `COMPLETED`)
- `transfer_id`

### Cases

- **Same key + same payload + already completed**  
  → return the original transfer result (no new debit/credit)

- **Same key + different payload**  
  → `409 Conflict` (protects against accidental reuse of key)

- **Same key + in progress**  
  → `409 Conflict` (“in progress, retry”)

The DB also enforces uniqueness on `(user_id, idem_key)`.

---

## 9. What happens on failure

Examples:
- insufficient funds
- receiver wallet not found
- same sender and receiver wallet
- missing idempotency key

When a failure happens inside the transaction:
- wallet balance changes are rolled back
- transfer row is not committed
- ledger rows are not committed

The API returns an RFC 7807 `ProblemDetail` error.

This protects ledger consistency.

---

## 10. Transaction history (reading the money trail)

`GET /api/wallets/transactions` reads from `ledger_entries` for the authenticated wallet.

Each item shows:
- `DEBIT` or `CREDIT`
- amount
- `balanceAfter`
- counterparty wallet
- transfer ID
- timestamp

This gives a clear audit trail of money movement.

---

## 11. Important limits (current implementation)

- No deposit/withdraw endpoints (wallet is funded on registration only)
- No transfer reversal endpoint (you would add compensating ledger entries)
- No fees
- No multi-currency conversion (currency is stored, but no FX logic)
- No scheduled/pending transfers

These are good next features, but the core money movement path is implemented safely.
