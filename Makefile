.PHONY: up up-db down build test run

# Start full stack (PostgreSQL + API)
up:
	docker compose up --build

# Start PostgreSQL only (for local mvn spring-boot:run)
up-db:
	docker compose up -d postgres

# Stop all services
down:
	docker compose down

# Build the application (skip tests)
build:
	mvn -DskipTests clean package

# Run tests (requires PostgreSQL running: make up-db)
test:
	mvn clean test

# Run API locally (requires PostgreSQL running: make up-db)
run:
	mvn spring-boot:run
