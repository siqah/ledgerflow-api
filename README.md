
# LedgerFlow API

A concurrency-safe digital wallet and peer-to-peer transfer REST API built with **Java 21**, **Spring Boot 3**, and **PostgreSQL**. Designed to prevent race conditions, duplicate charges, and balance discrepancies under high-concurrency traffic.

## Key Features
- **Double-Entry Ledger:** Tracks all debits and credits immutably using `BigDecimal` precision.
- **Concurrency Safety:** Prevents double-spending and negative balances during simultaneous transfers using JPA pessimistic locking (`SELECT ... FOR UPDATE`).
- **Idempotent Transfers:** Enforces `Idempotency-Key` headers on payment endpoints so network retries never duplicate transactions.
- **Stateless Authentication:** Secures user wallets and transaction histories using Spring Security and JWT.
- **One-Command Setup:** Containerized with Docker Compose and versioned with Flyway database migrations.

## Tech Stack
- **Language & Framework:** Java 21, Spring Boot 3 (Web, Data JPA, Security, Validation)
- **Database:** PostgreSQL 16, Flyway
- **Documentation & Testing:** OpenAPI / Swagger UI, JUnit 5, Mockito
- **Infrastructure:** Docker, Docker Compose
