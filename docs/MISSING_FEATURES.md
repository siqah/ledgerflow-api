# Missing Features / Gaps (Project Scan)

This document lists what LedgerFlow still does **not** have. It is a roadmap, not a bug list. Items that used to be gaps and are now implemented are called out first so the rest of the list stays honest.

## Implemented

- User registration and login (JWT). `APP_JWT_SECRET` overrides `app.jwt.secret`.
- Wallet auto-provisioned on registration, funded by an opening double-entry transfer from an internal treasury so the ledger explains the sandbox balance.
- `GET /api/wallets/me`
- `GET /api/wallets/transactions` with a max page size of 100 and an optional `type=DEBIT|CREDIT` filter
- `GET /api/wallets/reconcile` — recomputes the balance from immutable `ledger_entries` and reports `BALANCED` or `DRIFT_DETECTED`
- `POST /api/transfers` with `Idempotency-Key` (`201` on create, `200` + `X-Idempotent-Replay: true` on a safe retry)
- `GET /api/transfers/{id}` scoped to the authenticated user's wallet (other users receive `404`)
- Currency match check on transfers (RFC 7807 `ProblemDetail` on mismatch)
- Double-entry ledger entries (DEBIT/CREDIT) per transfer
- Pessimistic wallet locking in deterministic order
- Explicit CORS (`APP_CORS_ALLOWED_ORIGINS`)
- Token-bucket rate limits on `/api/auth/**` and `/api/transfers/**`
- `X-Request-Id` correlation id on responses and in the log pattern
- Spring Boot Actuator: public `/actuator/health` and `/actuator/info`, authenticated `/actuator/metrics`. `env`, `configprops`, `heapdump`, and `shutdown` are disabled.
- Flyway schema + `ddl-auto=validate`
- Index `idx_ledger_entries_wallet_id_created_at` on `ledger_entries (wallet_id, created_at DESC)` — already created in `V1__init.sql`
- OpenAPI / Swagger UI
- Testcontainers + JUnit 5 + MockMvc suite: auth, wallet reconciliation, transfer failures, 20-thread transfer and idempotency races, insufficient-funds race, rate limits
- React + TypeScript dashboard (auth, reconciliation badge, idempotent transfer replay, paginated ledger)
- Docker Compose for Postgres + API + web, and GitHub Actions CI

---

## Still missing

### 1) Auth & identity
- Refresh tokens / logout / token revocation (JWT is stateless; no revocation list)
- Password change / forgot-password / reset flow
- Email verification
- Account lockout beyond the in-memory auth rate limit
- Roles/permissions (admin/user) and admin endpoints
- MFA/2FA

### 2) Wallet & money operations
- Deposit / withdraw / top-up endpoints (registration still seeds the only inbound funds, via the treasury opening transfer)
- External payment provider integration
- Pending balance / holds
- Wallet status (ACTIVE/FROZEN/CLOSED) and freeze/unfreeze controls
- Balance and amount limits beyond the positive-amount and sufficient-funds checks (daily limits, per-transfer max)

### 3) Transfer features
- List transfers (filter by status/date/counterparty). History is exposed as ledger entries, not as a transfer list.
- Transfer reversal / refund (the ledger is immutable, so this needs explicit compensating entries)
- Fees (fee ledger entries / fee wallet)
- Idempotency key TTL / cleanup job
- Recovery for idempotency keys left `IN_PROGRESS` after a crash
- Idempotency on POST endpoints other than transfers

### 4) Ledger & reporting
- Statement export (CSV/PDF)
- Audit trail for non-ledger actions (login attempts, admin actions)
- A scheduled job that reconciles every wallet, not only the authenticated user's on-demand check

### 5) Security hardening
- Security headers (CSP, HSTS) on the web tier
- External secret manager / secret rotation (the JWT secret is env-overridable, not rotated)
- Distributed rate limiting (the current limiter is in-memory and per instance)
- Refresh-token and step-up authentication

### 6) Observability
- Structured JSON logging
- Business metrics (transfer success/failure, lock wait)
- Distributed tracing (OpenTelemetry)

### 7) API & product
- API versioning policy (paths are `/api/...` with no explicit version)
- `GET /api/users/me`
- Richer OpenAPI schemas for `ProblemDetail` on every endpoint
- Notifications, beneficiaries, webhooks, multi-tenant orgs

---

## Sensible next increments

1. Idempotency key TTL and crash recovery for `IN_PROGRESS` keys
2. Compensating reversal entries
3. JSON logs and a couple of transfer metrics
4. Refresh tokens and a real password reset
5. Distributed rate limiting if the API is run as more than one instance
