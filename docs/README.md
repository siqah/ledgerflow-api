# LedgerFlow API

A production-grade, concurrency-safe digital wallet and peer-to-peer transfer REST API built with **Java 21**, **Spring Boot 3**, and **PostgreSQL**.

LedgerFlow is designed to prevent double-spending, duplicate charges, and balance drift under concurrent traffic using **pessimistic locking**, **idempotent transfer requests**, and an **immutable double-entry ledger**.

## Documentation map

- [How LedgerFlow Works](./HOW_LEDGERFLOW_WORKS.md)
- [Money Flow (Double-Entry Ledger)](./MONEY_FLOW.md)
- [Security](./SECURITY.md)
- [IoC & DI Guide](./IOC_DI_GUIDE.md)
- [Missing Features / Gaps](./MISSING_FEATURES.md)

## Key guarantees

- **Double-entry ledger**: every transfer creates exactly 2 immutable `ledger_entries` rows (`DEBIT` sender, `CREDIT` receiver) plus a `transfers` record in a single database transaction.
- **Concurrency safety**: wallet rows are locked with JPA `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) in deterministic ID order (`min(walletId)` first) to prevent deadlocks and lost updates.
- **Idempotency**: `POST /api/transfers` requires an `Idempotency-Key` header. Keys are scoped per user and backed by a unique PostgreSQL constraint; retries return the original result (same key + different payload is rejected).
- **Money safety**: all money values use `BigDecimal` in Java and `NUMERIC(19,4)` in PostgreSQL (never `double`/`float`).
- **Stateless auth**: JWT bearer authentication (Spring Security, `jjwt`).
- **RFC 7807 errors**: API errors are returned as `ProblemDetail` responses via `@RestControllerAdvice`.

## Tech stack

- Java 21, Spring Boot 3 (Web, Data JPA, Security, Validation)
- PostgreSQL 16, Flyway migrations
- JWT (`jjwt`)
- OpenAPI / Swagger UI (`springdoc-openapi`)
- JUnit 5, Mockito, Spring Boot Test
- Docker Compose

## Architecture notes

### Transfer flow (`POST /api/transfers`)

1. Authenticate user (JWT) and require `Idempotency-Key`.
2. Compute a request hash (sender + receiver + amount + description) for idempotency payload protection.
3. Start a single `@Transactional` boundary.
4. Check for an existing idempotency record (`user_id`, `idem_key`):
   - same key + same payload + completed transfer => return original transfer (safe retry)
   - same key + different payload => `409 ProblemDetail`
   - same key + in-progress => `409` (retry)
5. Persist an `IN_PROGRESS` idempotency key (unique constraint protects races).
6. Load sender wallet and lock both sender/receiver wallets with `PESSIMISTIC_WRITE` in deterministic ID order.
7. Validate business rules (different wallets, positive amount, sufficient funds).
8. Debit sender / credit receiver (`BigDecimal`).
9. Insert `transfers` row and two immutable `ledger_entries` rows (DEBIT/CREDIT) with `balance_after` snapshots.
10. Mark idempotency key `COMPLETED` and commit.

### Data model (Flyway-managed)

- `users` — registered users (email unique, BCrypt password hash)
- `wallets` — one wallet per user, `NUMERIC(19,4)` balance
- `transfers` — transfer record
- `ledger_entries` — immutable double-entry rows (DEBIT/CREDIT)
- `idempotency_keys` — unique `(user_id, idem_key)` + request hash + transfer link

Schema is managed by Flyway (`src/main/resources/db/migration`). Hibernate is set to `ddl-auto=validate`.

## Project structure

```text
src/main/java/com/ledgerflow/api/
  auth/          # register/login API + service + DTOs
  common/error/  # RFC 7807 ProblemDetail exception handler
  config/        # OpenAPI config
  idempotency/   # idempotency entity/repository
  ledger/        # ledger entry entity/repository
  security/      # JWT service/filter + Spring Security config
  transfer/      # transfer API + core transactional transfer service
  user/          # user entity/repository
  wallet/        # wallet API/service + transaction history
```

## Run locally

### Prerequisites
- Java 21+ (project targets Java 21)
- Maven 3.9+
- Docker (for PostgreSQL)

### Option A: Docker Compose (Postgres + API + React)

```bash
docker compose up --build
```

This starts PostgreSQL 16, the LedgerFlow API, and the React dashboard.

- Dashboard: `http://localhost:5173`
- API: `http://localhost:8080`

### Option B: Run the API locally (PostgreSQL in Docker)

Requires Java 21 and Maven 3.9+.

```bash
docker compose up -d postgres
mvn spring-boot:run
```

Common shortcuts are available via `Makefile` (`make up-db`, `make run`, `make test`, `make up`).

API base URL: `http://localhost:8080`

Swagger UI: `http://localhost:8080/swagger-ui/index.html`  
OpenAPI JSON: `http://localhost:8080/v3/api-docs`

## API quick test (curl)

### 1) Register two users (wallets are auto-provisioned)

```bash
curl -s -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"alice@example.com","password":"Password123!"}' > /tmp/alice.json

curl -s -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"bob@example.com","password":"Password123!"}' > /tmp/bob.json
```

### 2) Extract tokens and wallet IDs

```bash
ALICE_TOKEN=$(python3 -c "import json; print(json.load(open('/tmp/alice.json'))['accessToken'])")
BOB_TOKEN=$(python3 -c "import json; print(json.load(open('/tmp/bob.json'))['accessToken'])")

curl -s http://localhost:8080/api/wallets/me -H "Authorization: Bearer $ALICE_TOKEN"
echo
curl -s http://localhost:8080/api/wallets/me -H "Authorization: Bearer $BOB_TOKEN"
echo

BOB_WALLET_ID=$(curl -s http://localhost:8080/api/wallets/me -H "Authorization: Bearer $BOB_TOKEN" | python3 -c "import sys,json; print(json.load(sys.stdin)['walletId'])")
```

### 3) Transfer funds (idempotent)

```bash
curl -i -X POST http://localhost:8080/api/transfers \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: transfer-001" \
  -d "{\"receiverWalletId\":\"$BOB_WALLET_ID\",\"amount\":150.00,\"description\":\"Lunch\"}"
```

Retry the exact same request with the same `Idempotency-Key` to see idempotent replay (no double debit).

### 4) Check balances and transaction history

```bash
curl -s http://localhost:8080/api/wallets/me -H "Authorization: Bearer $ALICE_TOKEN"
curl -s http://localhost:8080/api/wallets/me -H "Authorization: Bearer $BOB_TOKEN"

curl -s "http://localhost:8080/api/wallets/transactions?page=0&size=20" \
  -H "Authorization: Bearer $ALICE_TOKEN"
```

### 5) Example error case (same idempotency key, different payload)

```bash
curl -i -X POST http://localhost:8080/api/transfers \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: transfer-001" \
  -d "{\"receiverWalletId\":\"$BOB_WALLET_ID\",\"amount\":999.00,\"description\":\"Different payload\"}"
```

Returns an RFC 7807 `ProblemDetail` (`409 Conflict`).

## Tests

The integration test suite includes a real concurrency test that fires **20 concurrent transfers** against the same wallet and asserts exact final balances and ledger integrity.

```bash
mvn clean test
```

Tests start PostgreSQL with Testcontainers. Docker must be running; you do not need to start a database yourself. Use Java 21.

## Deployment (Render)

See **[PROJECT_DOCS.md](./PROJECT_DOCS.md)** for a full Render deployment guide, architecture diagrams, and API documentation.

Quick summary:
- Deploy as a **Docker Web Service** on Render + a **Render PostgreSQL** database.
- Set env vars: `SPRING_DATASOURCE_URL` (JDBC format `jdbc:postgresql://...`), `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `APP_JWT_SECRET`.
- The app supports Render's `PORT` env var automatically.

## Notes

- `docker-compose.yml` runs PostgreSQL 16 for local development.
- The default JWT secret in `application.yml` is for local development only. Override with `APP_JWT_SECRET` (and other env-based Spring properties) in real environments.
- `spring.jpa.hibernate.ddl-auto=validate` is intentional; schema changes must go through Flyway migrations.
