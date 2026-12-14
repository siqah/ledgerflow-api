# LedgerFlow API — Project Documentation

## 1. Overview

LedgerFlow is a production-grade, concurrency-safe **digital wallet and peer-to-peer transfer REST API**.

It supports:
- User registration/login with stateless JWT authentication
- Automatic wallet provisioning on registration (sandbox initial balance)
- Wallet balance lookup
- Idempotent peer-to-peer transfers
- Immutable double-entry ledger transaction history (paginated)
- RFC 7807 `ProblemDetail` error responses

**Core safety guarantees**
- **No double-spend / lost updates**: wallet rows are locked with JPA pessimistic locking (`PESSIMISTIC_WRITE` / `SELECT ... FOR UPDATE`) in deterministic order.
- **No duplicate transfers on retries**: `Idempotency-Key` is required and enforced by a unique DB constraint per user.
- **Auditable money movement**: every transfer writes 2 immutable ledger entries (`DEBIT` sender, `CREDIT` receiver) with `balance_after` snapshots.
- **Money precision**: `BigDecimal` in Java, `NUMERIC(19,4)` in PostgreSQL.

---

## 2. Tech Stack

| Layer | Technology |
|---|---|
| Language | Java 21 (records, modern syntax) |
| Framework | Spring Boot 3 (Web, Data JPA, Security, Validation) |
| Database | PostgreSQL 16 |
| Migrations | Flyway (`src/main/resources/db/migration`) |
| Auth | Stateless JWT (`jjwt`), BCrypt passwords |
| API docs | springdoc-openapi (Swagger UI) |
| Testing | JUnit 5, Spring Boot Test, ExecutorService concurrency test |
| Packaging/Run | Docker, Docker Compose, Makefile |

---

## 3. How the Program Works (Architecture)

### 3.1 High-level architecture

```mermaid
flowchart LR
    Client[Client / Frontend / curl] -->|HTTP JSON + JWT| API[LedgerFlow API\nSpring Boot]
    API --> SEC[Security Filter Chain\nJWT Auth Filter]
    SEC --> CTRL[Controllers\nAuth / Wallet / Transfer]
    CTRL --> SVC[Services\n@Transactional business logic]
    SVC --> REPO[JPA Repositories]
    REPO --> DB[(PostgreSQL 16)]

    SVC -->|on transfer| IDEM[Idempotency Check\n(user_id, idem_key)]
    SVC -->|lock wallets| LOCK[PESSIMISTIC_WRITE\nSELECT ... FOR UPDATE\nmin(id) then max(id)]
    SVC -->|double-entry| LEDGER[ledger_entries\nDEBIT + CREDIT]
    SVC -->|record| TR[transfers]
```

### 3.2 Registration / login flow

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant A as AuthController/AuthService
    participant DB as PostgreSQL

    C->>A: POST /api/auth/register (email, password)
    A->>A: Validate input + normalize email
    A->>DB: Check user email uniqueness
    A->>A: Hash password (BCrypt)
    A->>DB: INSERT user
    A->>DB: INSERT wallet (initial balance = 1000.0000 USD)
    A->>A: Generate JWT (sub=userId, email claim)
    A-->>C: 201 AuthResponse (token + userId + walletId)

    C->>A: POST /api/auth/login (email, password)
    A->>DB: Find user by email
    A->>A: Verify BCrypt password
    A->>A: Generate JWT
    A-->>C: 200 AuthResponse
```

### 3.3 Transfer flow (core)

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant TC as TransferController
    participant TS as TransferService (@Transactional)
    participant DB as PostgreSQL

    C->>TC: POST /api/transfers\nAuthorization: Bearer JWT\nIdempotency-Key: <key>\n{receiverWalletId, amount, description}
    TC->>TS: transfer(userId, key, request)

    TS->>TS: Validate key + amount + request hash
    TS->>DB: Find idempotency record (user_id, idem_key)
    alt Same key + same payload + COMPLETED
        TS->>DB: Load existing transfer
        TS-->>C: 201 Original TransferResponse (idempotent replay)
    else Same key + different payload
        TS-->>C: 409 ProblemDetail
    else Same key + IN_PROGRESS
        TS-->>C: 409 ProblemDetail (retry)
    else New key
        TS->>DB: INSERT idempotency_keys (IN_PROGRESS) [unique constraint]
        TS->>DB: Load sender wallet by userId
        TS->>DB: SELECT wallet FOR UPDATE (min wallet id)
        TS->>DB: SELECT wallet FOR UPDATE (max wallet id)
        TS->>DB: Refresh locked entities
        TS->>TS: Validate owner/funds/self-transfer
        TS->>TS: debit sender / credit receiver (BigDecimal)
        TS->>DB: INSERT transfer (COMPLETED)
        TS->>DB: INSERT ledger_entry (DEBIT, balance_after)
        TS->>DB: INSERT ledger_entry (CREDIT, balance_after)
        TS->>DB: UPDATE idempotency key -> COMPLETED + transfer_id
        TS-->>C: 201 TransferResponse
    end
```

### 3.4 Concurrency control (why it is safe)

When two (or 20) transfers hit the same wallet at the same time:

1. Each transfer runs in a DB transaction (`@Transactional`).
2. Both wallet rows involved are locked with `PESSIMISTIC_WRITE`.
3. Locks are acquired in deterministic order (`min(walletId)`, then `max(walletId)`) to avoid deadlocks.
4. Locked entities are refreshed before balance mutation to avoid stale in-memory snapshots.
5. Balance checks and debit/credit happen while locks are held.
6. Ledger rows + transfer row + idempotency completion commit atomically.

This is validated by `TransferConcurrencyIntegrationTest`, which fires **20 concurrent transfers** using `ExecutorService` and asserts exact final balances and ledger counts.

---

## 4. Data Model

```mermaid
erDiagram
    USERS ||--|| WALLETS : "has one"
    USERS ||--o{ IDEMPOTENCY_KEYS : "owns"
    WALLETS ||--o{ LEDGER_ENTRIES : "has"
    TRANSFERS ||--o{ LEDGER_ENTRIES : "creates 2"
    TRANSFERS ||--o| IDEMPOTENCY_KEYS : "referenced by"
    WALLETS ||--o{ TRANSFERS : "sender"
    WALLETS ||--o{ TRANSFERS : "receiver"

    USERS {
        UUID id PK
        VARCHAR email UK
        VARCHAR password_hash
        TIMESTAMPTZ created_at
    }
    WALLETS {
        UUID id PK
        UUID user_id FK, UK
        NUMERIC(19_4) balance
        VARCHAR currency
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
    }
    TRANSFERS {
        UUID id PK
        UUID sender_wallet_id FK
        UUID receiver_wallet_id FK
        NUMERIC(19_4) amount
        VARCHAR status
        VARCHAR description
        TIMESTAMPTZ created_at
    }
    LEDGER_ENTRIES {
        UUID id PK
        UUID wallet_id FK
        UUID transfer_id FK
        VARCHAR type "DEBIT|CREDIT"
        NUMERIC(19_4) amount
        NUMERIC(19_4) balance_after
        TIMESTAMPTZ created_at
    }
    IDEMPOTENCY_KEYS {
        UUID id PK
        UUID user_id FK
        VARCHAR idem_key
        VARCHAR request_hash
        VARCHAR status "IN_PROGRESS|COMPLETED"
        UUID transfer_id FK
        TIMESTAMPTZ created_at
        TIMESTAMPTZ updated_at
        "UNIQUE(user_id, idem_key)"
    }
```

**Schema source of truth:** Flyway migration `src/main/resources/db/migration/V1__init.sql`  
**Hibernate mode:** `validate` (no auto schema mutation).

---

## 5. API Documentation

Base URL (local): `http://localhost:8080`

### Authentication
- JWT Bearer token for protected endpoints.
- Header: `Authorization: Bearer <token>`
- Public endpoints: `/api/auth/**`, `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html`

### Error format (RFC 7807)
Errors return Spring `ProblemDetail` JSON (content type `application/problem+json`), for example:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "Insufficient funds",
  "instance": "/api/transfers",
  "timestamp": "2026-12-14T13:00:00Z"
}
```

---

### 5.1 Register

**POST** `/api/auth/register`  
Creates a user and auto-provisions a wallet with initial sandbox balance.

Request:
```json
{
  "email": "alice@example.com",
  "password": "Password123!"
}
```

Response `201`:
```json
{
  "accessToken": "<jwt>",
  "tokenType": "Bearer",
  "userId": "uuid",
  "email": "alice@example.com",
  "walletId": "uuid"
}
```

Errors: `400` validation, `409` email already registered.

---

### 5.2 Login

**POST** `/api/auth/login`

Request:
```json
{
  "email": "alice@example.com",
  "password": "Password123!"
}
```

Response `200`: same shape as register.

Errors: `400` validation, `401` invalid credentials.

---

### 5.3 Get current wallet

**GET** `/api/wallets/me`  
Auth: Bearer JWT required.

Response `200`:
```json
{
  "walletId": "uuid",
  "userId": "uuid",
  "balance": 1000.0000,
  "currency": "USD"
}
```

Errors: `401` missing/invalid token, `404` wallet not found.

---

### 5.4 Create transfer (idempotent)

**POST** `/api/transfers`  
Auth: Bearer JWT required.

Required header:
- `Idempotency-Key: <unique-key-per-request-intent>`

Request:
```json
{
  "receiverWalletId": "uuid",
  "amount": 150.00,
  "description": "Lunch"
}
```

Response `201`:
```json
{
  "transferId": "uuid",
  "senderWalletId": "uuid",
  "receiverWalletId": "uuid",
  "amount": 150.0000,
  "status": "COMPLETED",
  "description": "Lunch",
  "createdAt": "2026-12-14T10:00:00Z"
}
```

Behavior:
- Same key + same payload + completed transfer => returns original transfer (safe retry).
- Same key + different payload => `409 ProblemDetail`.
- Same key while original is in progress => `409 ProblemDetail` (retry later).
- Missing `Idempotency-Key` => `400`.
- Insufficient funds / invalid transfer => `409`.
- Receiver wallet not found => `404`.

---

### 5.5 Get wallet transactions (paginated)

**GET** `/api/wallets/transactions?page=0&size=20`  
Auth: Bearer JWT required.

Returns paginated ledger entries for the authenticated user's wallet, newest first.

Response `200` (Spring Page shape):
```json
{
  "content": [
    {
      "ledgerEntryId": "uuid",
      "transferId": "uuid",
      "type": "DEBIT",
      "amount": 150.0000,
      "balanceAfter": 850.0000,
      "counterpartyWalletId": "uuid",
      "description": "Lunch",
      "createdAt": "2026-12-14T10:00:00Z"
    }
  ],
  "pageable": { "...": "..." },
  "totalElements": 1,
  "totalPages": 1,
  "size": 20,
  "number": 0
}
```

---

## 6. Local Run

### Prerequisites
- Java 21+
- Maven 3.9+
- Docker

### Option A: Full stack with Docker
```bash
docker compose up --build
```

### Option B: Local app + Docker Postgres
```bash
docker compose up -d postgres
JAVA_HOME=$(/usr/libexec/java_home -v 25) mvn spring-boot:run
```

### URLs
- API: `http://localhost:8080`
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

---

## 7. cURL Quick Test

```bash
# Register users
curl -s -X POST http://localhost:8080/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"alice@example.com","password":"Password123!"}' > /tmp/alice.json

curl -s -X POST http://localhost:8080/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"bob@example.com","password":"Password123!"}' > /tmp/bob.json

ALICE_TOKEN=$(python3 -c "import json; print(json.load(open('/tmp/alice.json'))['accessToken'])")
BOB_TOKEN=$(python3 -c "import json; print(json.load(open('/tmp/bob.json'))['accessToken'])")
BOB_WALLET_ID=$(curl -s http://localhost:8080/api/wallets/me -H "Authorization: Bearer $BOB_TOKEN" | python3 -c "import sys,json; print(json.load(sys.stdin)['walletId'])")

# Transfer (idempotent)
curl -i -X POST http://localhost:8080/api/transfers \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: transfer-001' \
  -d "{\"receiverWalletId\":\"$BOB_WALLET_ID\",\"amount\":150.00,\"description\":\"Lunch\"}"

# Retry same request (same key) => same result, no double debit
curl -s -X POST http://localhost:8080/api/transfers \
  -H "Authorization: Bearer $ALICE_TOKEN" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: transfer-001' \
  -d "{\"receiverWalletId\":\"$BOB_WALLET_ID\",\"amount\":150.00,\"description\":\"Lunch\"}"

# Wallets / history
curl -s http://localhost:8080/api/wallets/me -H "Authorization: Bearer $ALICE_TOKEN"
curl -s "http://localhost:8080/api/wallets/transactions?page=0&size=20" -H "Authorization: Bearer $ALICE_TOKEN"
```

---

## 8. Testing

Run all tests (requires PostgreSQL running):

```bash
docker compose up -d postgres
JAVA_HOME=$(/usr/libexec/java_home -v 25) mvn clean test
```

Key test: `src/test/java/com/ledgerflow/api/transfer/TransferConcurrencyIntegrationTest.java`
- Fires 20 concurrent transfers with `ExecutorService` + `CountDownLatch`
- Asserts no failures, exact final balances, and correct double-entry ledger counts
- Includes same-idempotency-key concurrency case

---

## 9. Deploy on Render

This project can be deployed on Render as a **Docker Web Service** with a **Render PostgreSQL** database.

### Option A (recommended): Render Dashboard (manual)

1. **Push the project to GitHub** (Render deploys from Git).
2. **Create PostgreSQL on Render**
   - Render Dashboard -> `New +` -> `PostgreSQL`
   - Name: `ledgerflow-db` (or any name)
   - Choose a plan/region, create it.
   - Copy the **Internal Database URL** / connection details (host, port, database, user, password).
3. **Create Web Service**
   - `New +` -> `Web Service` -> connect your GitHub repo.
   - Runtime: **Docker** (Render will use the `Dockerfile`).
   - Region: same as DB.
4. **Set Environment Variables** on the web service:

   | Key | Value |
   |---|---|
   | `SPRING_DATASOURCE_URL` | `jdbc:postgresql://<HOST>:<PORT>/<DB_NAME>` |
   | `SPRING_DATASOURCE_USERNAME` | `<DB_USER>` |
   | `SPRING_DATASOURCE_PASSWORD` | `<DB_PASSWORD>` |
   | `APP_JWT_SECRET` | a long random secret (32+ chars) |
   | `PORT` | (Render sets this automatically; app supports it) |

   > Important: use the **JDBC** URL format (`jdbc:postgresql://...`), not the `postgres://...` URL format.
5. **Deploy**. Render builds the Docker image and starts the container.
6. **Verify**:
   - `https://<your-service>.onrender.com/swagger-ui/index.html`
   - `https://<your-service>.onrender.com/v3/api-docs`
   - Register/login/transfer using the curl examples (replace localhost with your Render URL).

### Option B: Render Blueprint (`render.yaml`)

A starter `render.yaml` is included. You may still need to confirm env var mapping in Render's Blueprint UI, especially the JDBC datasource URL. The manual dashboard setup is the most reliable.

### Render notes
- The app listens on `PORT` when provided (`server.port=${PORT:8080}`), which is Render-compatible.
- Flyway runs automatically on startup and creates the schema.
- `ddl-auto=validate` is intentional; do not switch to `update/create`.
- For production, set a strong `APP_JWT_SECRET` and use HTTPS (Render provides HTTPS).
- Free-tier services may sleep; first request can be slow.

---

## 10. Project structure

```text
.
├── Dockerfile
├── docker-compose.yml
├── Makefile
├── pom.xml
├── render.yaml
├── README.md
├── PROJECT_DOCS.md
└── src
    ├── main
    │   ├── java/com/ledgerflow/api
    │   │   ├── auth/          # register/login
    │   │   ├── common/error/  # RFC7807 global exception handler
    │   │   ├── config/        # OpenAPI config
    │   │   ├── idempotency/   # idempotency entity/repo
    │   │   ├── ledger/        # immutable ledger entity/repo
    │   │   ├── security/      # JWT + Spring Security config
    │   │   ├── transfer/      # transfer controller/service (core)
    │   │   ├── user/          # user entity/repo
    │   │   └── wallet/        # wallet/transactions endpoints
    │   └── resources
    │       ├── application.yml
    │       └── db/migration/V1__init.sql
    └── test/java/com/ledgerflow/api/transfer
        └── TransferConcurrencyIntegrationTest.java
```
