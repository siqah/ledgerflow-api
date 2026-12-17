# Missing Features / Gaps (Project Scan)

This document lists what the current LedgerFlow implementation does **not** have yet (or only partially has). It’s based on a scan of the codebase (`src/main/java`, `src/main/resources`, tests, Docker/Render setup).

## Implemented (current)

- User registration + login (JWT)
- Wallet auto-provisioned on registration (initial sandbox balance)
- `GET /api/wallets/me`
- `POST /api/transfers` with `Idempotency-Key`
- Double-entry ledger entries (DEBIT/CREDIT) per transfer
- Pessimistic wallet locking in deterministic order
- Paginated transaction history (`GET /api/wallets/transactions`)
- RFC 7807 `ProblemDetail` error responses
- Flyway schema + `ddl-auto=validate`
- OpenAPI/Swagger UI
- Concurrency integration test (20 parallel transfers)

---

## Missing / recommended next features

### 1) Auth & identity
- **Refresh tokens / logout / token revocation** (JWT is stateless; no revocation list)
- **Password change / forgot-password / reset flow**
- **Email verification**
- **Account lockout / brute-force protection** for login
- **Roles/permissions** (admin/user) and admin endpoints
- **MFA/2FA** (optional for wallet security)

### 2) Wallet & money operations
- **Deposit / withdraw / top-up** endpoints (currently only registration seeds balance)
- **External payment provider integration** (bank/card/mobile money) — not present
- **Pending balance / holds** (for authorization-capture flows)
- **Wallet status** (ACTIVE/FROZEN/CLOSED) and freeze/unfreeze controls
- **Currency enforcement across transfers** (wallet has `currency`, but transfer doesn’t validate currency rules beyond stored wallet values)
- **Balance/amount limits** (min/max transfer, daily limits)

### 3) Transfer features
- **Get transfer by ID** (`GET /api/transfers/{id}`)
- **List transfers** (filter by status/date/counterparty)
- **Transfer reversal/refund/compensation flow** (no reversal model; ledger is immutable which is good, but reversals need explicit compensating entries)
- **Fees** (fee ledger entries / fee wallet)
- **Idempotency key TTL/cleanup job** (table grows forever)
- **Better IN_PROGRESS idempotency recovery** (stuck keys if process crashes mid-request; currently returns 409 “in progress”)
- **Idempotency scope for other POST endpoints** (only transfers use it)

### 4) Ledger & reporting
- **Balance reconciliation/reporting endpoints**
- **Statement export** (CSV/PDF)
- **Audit trail for non-ledger actions** (login attempts, admin actions)
- **Running balance verification job** (recompute from ledger to detect drift)

### 5) Security hardening
- **Rate limiting** (especially auth and transfer endpoints)
- **CORS policy** (no explicit CORS configuration)
- **Security headers** (CSP/HSTS etc., depending on deployment)
- **Secret management** (JWT secret is dev-default in config; prod must override)
- **Request correlation IDs / audit logging**
- **Input abuse protections** (max description length enforced, but no global request size/rate policies)

### 6) Observability & operations
- **Spring Boot Actuator** (`/health`, metrics, readiness/liveness)
- **Structured JSON logging** + trace IDs
- **Metrics** (transfer success/failure, lock contention, latency)
- **Distributed tracing** (OpenTelemetry)

### 7) API & data model gaps
- **DB index for ledger history query** (`ledger_entries(wallet_id, created_at desc)`) — query exists but no explicit index in migration
- **Pagination guardrails** (max page size)
- **More specific OpenAPI schemas** for `ProblemDetail` on all endpoints
- **API versioning policy** (only `/api/...` path, no explicit version)
- **User/profile endpoint** (`/api/users/me`)

### 8) Testing gaps
Current test coverage is minimal:
- Only `TransferConcurrencyIntegrationTest` (2 tests)

Missing tests:
- Auth controller/service tests (register/login/validation/duplicate email)
- Wallet controller/service tests
- Transfer failure cases (same wallet, missing key, insufficient funds, wallet not found)
- HTTP-level idempotency behavior tests (MockMvc)
- Concurrency test for insufficient funds race (many debits should not go negative)
- Repository/JPA constraint tests

### 9) Product/UX gaps (if building a real app)
- Notifications (transfer sent/received)
- Beneficiaries / contacts
- Search/filter transactions
- Webhooks
- Multi-tenant/org support

---

## Priority suggestion (practical)

1. **Actuator health + request logging/correlation IDs** (ops)
2. **DB index for ledger history** + pagination max size (performance/safety)
3. **Transfer lookup/list endpoints** (API completeness)
4. **Auth hardening** (rate limit, password change/reset, refresh tokens)
5. **Admin/audit/reconciliation tools** (production operations) 
