# LedgerFlow

[![CI](https://github.com/siqah/ledgerflow-api/actions/workflows/ci.yml/badge.svg)](https://github.com/siqah/ledgerflow-api/actions/workflows/ci.yml)

Concurrency-safe digital wallet and peer-to-peer transfers. Java 21, Spring Boot 3, PostgreSQL, and a React + TypeScript dashboard.

LedgerFlow is a full-stack showcase of the problems that show up the moment money moves under concurrency: lost updates, duplicate charges, and balance drift. The API locks wallets in a deterministic order, requires an idempotency key on every transfer, and writes an immutable double-entry ledger. The UI lets you replay a transfer with the same key and watch reconciliation stay balanced.

## Quick start

Requires Docker, and nothing else, for the full stack.

```bash
docker compose up --build
```

Then open:

| Surface | URL |
| --- | --- |
| React dashboard | http://localhost:5173 |
| API | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui/index.html |
| Health | http://localhost:8080/actuator/health |

Register two users in the dashboard, copy the receiver wallet ID, and send a transfer. **Replay last request** resubmits that exact payload with the same `Idempotency-Key`. The API returns `200` with `X-Idempotent-Replay: true` and does not debit the wallet again.

### Local development (Java 21 + Node 22)

```bash
docker compose up -d postgres

# API — Java 21 and Maven 3.9+
mvn spring-boot:run

# Dashboard — Node 22. Vite proxies /api to http://localhost:8080
cd frontend
npm ci
npm run dev
```

Override the dev JWT secret with `APP_JWT_SECRET` (at least 32 bytes). Override browser origins with `APP_CORS_ALLOWED_ORIGINS` (comma-separated). Both are read by Spring Boot.

## Architecture

```text
React (Vite, TanStack Query)  -->  Spring Boot API  -->  PostgreSQL 16
        frontend/ :5173              :8080                 Flyway
```

- **Auth.** Register and login issue a stateless JWT (`Authorization: Bearer`). The secret comes from `app.jwt.secret`, which `APP_JWT_SECRET` overrides.
- **Wallets.** Registration opens a USD wallet and funds it with a real double-entry transfer from an internal treasury, so the ledger explains the sandbox balance.
- **Transfers.** `POST /api/transfers` runs in one transaction. Wallets are locked with `SELECT … FOR UPDATE` in ascending id order. A debit and a credit are appended to `ledger_entries`. The same idempotency key returns the original transfer; the same key with a different payload returns `409`.
- **Reconciliation.** `GET /api/wallets/reconcile` recomputes `sum(credits) - sum(debits)` and compares it with `wallets.balance`. The dashboard badge is `Balanced` or `Drift Detected`.
- **Safety rails.** Explicit CORS, token-bucket rate limits on `/api/auth/**` and `/api/transfers/**`, an `X-Request-Id` on every response and log line, and Actuator limited to health, info, and metrics.

Money is `BigDecimal` in Java and `NUMERIC(19,4)` in PostgreSQL. Hibernate is `ddl-auto=validate`. Schema changes go through Flyway.

## API

| Method | Path | Auth | Notes |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | Public | Creates the user, wallet, and opening ledger credit |
| POST | `/api/auth/login` | Public | Returns a JWT |
| GET | `/api/wallets/me` | Bearer | Current wallet |
| GET | `/api/wallets/transactions` | Bearer | Ledger page. `size` must be 1–100. Optional `type=DEBIT\|CREDIT` |
| GET | `/api/wallets/reconcile` | Bearer | Stored vs ledger balance |
| POST | `/api/transfers` | Bearer | Requires `Idempotency-Key`. `201` created, `200` replay |
| GET | `/api/transfers/{id}` | Bearer | Sender or receiver only. Others get `404` |
| GET | `/actuator/health` | Public | Liveness. Details hidden unless authenticated |
| GET | `/actuator/info` | Public | App name and description |
| GET | `/actuator/metrics` | Bearer | Metrics names. `env` and `heapdump` are not exposed |

Errors are RFC 7807 `ProblemDetail`, including currency mismatches and rate-limit `429` responses.

## Tests

Backend tests use Testcontainers (`postgres:16`) and do not need a database you start yourself. Docker does need to be running.

```bash
mvn test
```

Coverage includes auth (register, duplicate email, login, invalid credentials, protected routes), wallet reconciliation and the page-size guardrail, transfer success and failure cases (insufficient funds, same wallet, missing or conflicting idempotency key, invalid amount, unknown wallet, currency mismatch), the original 20-thread transfer and idempotency races plus an insufficient-funds race that must not go negative, and auth/transfer rate limits.

```bash
cd frontend
npm ci
npm run typecheck
npm test
npm run build
```

GitHub Actions (`.github/workflows/ci.yml`) runs the backend on Java 21 and the frontend on Node 22 for pushes to `main` and for pull requests.

## Documentation

- [Project overview](./docs/README.md)
- [API, architecture, and deploy notes](./docs/PROJECT_DOCS.md)
- [How a transfer executes](./docs/HOW_LEDGERFLOW_WORKS.md)
- [Double-entry money flow](./docs/MONEY_FLOW.md)
- [Security controls](./docs/SECURITY.md)
- [What is still intentionally out of scope](./docs/MISSING_FEATURES.md)

## License

[MIT](./LICENSE)
