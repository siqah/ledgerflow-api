# How LedgerFlow Works

This document explains how the LedgerFlow project works end-to-end: what happens when a user registers, logs in, checks a wallet, and sends money.

---

## 1. What LedgerFlow is

LedgerFlow is a small banking-style wallet API.

It lets a user:
1. Register an account
2. Log in and get a JWT token
3. View their wallet balance
4. Transfer money to another wallet
5. View transaction history (ledger entries)

The main goal is to handle money **safely**:
- no double spending
- no duplicate transfer on retries
- no lost balance updates during concurrent requests

---

## 2. Main parts of the system

```mermaid
flowchart TB
    Client[Client\ncurl / frontend / Swagger] --> API[Spring Boot API]

    subgraph API[LedgerFlow API]
      C[Controllers\nHTTP layer] --> S[Services\nBusiness rules]
      S --> R[Repositories\nJPA / SQL access]
      SEC[Security\nJWT filter + rules] --> C
    end

    R --> DB[(PostgreSQL)]
    FLY[Flyway migration] --> DB
```

### Layers

- **Controller**: receives HTTP requests and returns HTTP responses.
  - Example: `TransferController` receives `POST /api/transfers`
- **Service**: contains business logic.
  - Example: `TransferService` checks idempotency, locks wallets, moves money, writes ledger entries.
- **Repository**: talks to the database.
  - Example: `WalletRepository.findByIdForUpdate(...)`
- **Database (PostgreSQL)**: stores users, wallets, transfers, ledger entries, idempotency keys.
- **Security**: checks JWT token for protected endpoints.

---

## 3. Startup: what happens when the app runs

1. Spring Boot starts from `LedgerFlowApiApplication`.
2. Spring creates beans (controllers/services/repositories/config).
3. Flyway runs SQL migrations in `src/main/resources/db/migration`.
   - Creates tables: `users`, `wallets`, `transfers`, `ledger_entries`, `idempotency_keys`.
4. Hibernate validates entity mappings against the DB schema (`ddl-auto=validate`).
5. API starts listening (default `8080`, or Render `PORT`).

---

## 4. Registration flow

Endpoint: `POST /api/auth/register`

Input:
```json
{ "email": "alice@example.com", "password": "Password123!" }
```

What happens:
1. `AuthService` validates/normalizes email.
2. Checks if email already exists.
3. Hashes password with BCrypt (never stores plain password).
4. Creates a `User` row.
5. Creates a `Wallet` row for that user with initial balance (`1000.0000 USD` by config).
6. Generates a JWT token containing the user ID.
7. Returns token + user/wallet IDs.

Result:
- A new user exists
- A wallet exists for that user
- User can call protected endpoints with `Authorization: Bearer <token>`

---

## 5. Login flow

Endpoint: `POST /api/auth/login`

What happens:
1. Find user by email.
2. Verify password using BCrypt.
3. Generate a new JWT token.
4. Return token + user/wallet info.

The server is **stateless**: it does not store sessions in memory. The JWT is checked on each protected request.

---

## 6. Protected request flow (JWT)

For endpoints like `/api/wallets/me` and `/api/transfers`:

1. Client sends `Authorization: Bearer <jwt>`.
2. `JwtAuthenticationFilter` reads the token.
3. `JwtService` validates signature/expiry and extracts user ID.
4. User is loaded from DB.
5. Spring Security sets the authenticated user for the request.
6. Controller method runs.

If token is missing/invalid/expired, the API returns a `401 ProblemDetail`.

---

## 7. Wallet read flow

Endpoint: `GET /api/wallets/me`

What happens:
1. Authenticated user ID comes from JWT.
2. `WalletService` finds wallet by `user_id`.
3. Returns wallet ID, balance, currency.

This is a read-only operation.

---

## 8. Transfer flow (the most important part)

Endpoint: `POST /api/transfers`

Headers:
- `Authorization: Bearer <jwt>`
- `Idempotency-Key: <unique-key>`

Body:
```json
{
  "receiverWalletId": "uuid",
  "amount": 150.00,
  "description": "Lunch"
}
```

### What happens inside `TransferService.transfer(...)`

The method is `@Transactional` (all-or-nothing).

1. **Validate input**
   - idempotency key required
   - amount > 0
   - amount scale <= 4

2. **Build request hash**
   - hash of sender + receiver + amount + description
   - used to detect “same idempotency key but different payload”

3. **Check idempotency record**
   - if same key was already completed for same payload: return the original transfer (safe retry)
   - if same key exists but payload is different: return `409 Conflict`
   - if same key is in progress: return `409` (client can retry)

4. **Create idempotency row (`IN_PROGRESS`)**
   - DB unique constraint `(user_id, idem_key)` prevents duplicates

5. **Load and lock wallets**
   - load sender wallet (by authenticated user)
   - lock both wallets with `PESSIMISTIC_WRITE`
   - lock in deterministic order (smaller UUID first) to avoid deadlocks

6. **Validate business rules**
   - sender owns sender wallet
   - receiver wallet exists
   - not same wallet
   - sufficient funds

7. **Move money (BigDecimal)**
   - sender balance = sender balance - amount
   - receiver balance = receiver balance + amount

8. **Write records**
   - insert `transfers` row
   - insert `ledger_entries` DEBIT row (sender)
   - insert `ledger_entries` CREDIT row (receiver)

9. **Mark idempotency as COMPLETED**
   - link idempotency key to transfer

10. **Commit transaction**
   - if anything fails, DB rolls back changes

---

## 9. Transaction history flow

Endpoint: `GET /api/wallets/transactions?page=0&size=20`

What happens:
1. Find authenticated user’s wallet.
2. Query ledger entries for that wallet (newest first), paginated.
3. Map each ledger entry to response DTO (type, amount, balanceAfter, counterparty, transferId).

This reads from `ledger_entries` (the audit trail), not from a mutable “transaction log” field.

---

## 10. Error handling

All handled errors return RFC 7807 `ProblemDetail` JSON.

Examples:
- `400` validation errors / missing idempotency key
- `401` invalid credentials or missing/invalid JWT
- `404` wallet not found
- `409` insufficient funds / idempotency conflict / duplicate in-progress
- `500` unexpected error (generic message)

Handled centrally in `GlobalExceptionHandler`.

---

## 11. Why this design works

- **Database is the source of truth** for balances and ledger.
- **Transactions (`@Transactional`)** make transfer steps atomic.
- **Pessimistic locks** prevent concurrent balance corruption.
- **Idempotency key** prevents duplicate money movement on retries.
- **Double-entry ledger** gives an audit trail for every balance change.

For the money-specific details, see `MONEY_FLOW.md`. For auth/JWT/security details, see `SECURITY.md`.
