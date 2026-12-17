# LedgerFlow API

Concurrency-safe digital wallet and peer-to-peer transfer REST API (Java 21, Spring Boot 3, PostgreSQL).

## Documentation

All project documentation is in the [`docs/`](./docs) folder:

- [Project Overview & Setup](./docs/README.md)
- [Full Project Documentation (API + architecture + deploy)](./docs/PROJECT_DOCS.md)
- [How LedgerFlow Works](./docs/HOW_LEDGERFLOW_WORKS.md)
- [Money Flow (Double-Entry Ledger)](./docs/MONEY_FLOW.md)
- [Security](./docs/SECURITY.md)
- [IoC & DI Guide](./docs/IOC_DI_GUIDE.md)
- [Missing Features / Roadmap](./docs/MISSING_FEATURES.md)

## Quick start

```bash
docker compose up --build
```

Then open:
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- OpenAPI: `http://localhost:8080/v3/api-docs`
