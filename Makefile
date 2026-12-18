.PHONY: up up-db down build test test-frontend run

# Start PostgreSQL, the API, and the React app
up:
	docker compose up --build

# Start PostgreSQL only (for local mvn spring-boot:run and npm run dev)
up-db:
	docker compose up -d postgres

# Stop all services
down:
	docker compose down

# Build the API (skip tests)
build:
	mvn -DskipTests clean package

# Backend tests. Requires Docker; Testcontainers starts PostgreSQL.
test:
	mvn clean test

# Frontend typecheck, tests, and production build
test-frontend:
	npm --prefix frontend ci
	npm --prefix frontend run typecheck
	npm --prefix frontend test
	npm --prefix frontend run build

# Run the API locally (requires PostgreSQL: make up-db). Needs Java 21.
run:
	mvn spring-boot:run
