# PaySplit API

Spring Boot backend for PaySplit, an income-allocation application.

## Stack

- Java 21
- Spring Boot 3.5.7
- Maven
- Spring Web and Bean Validation
- Spring Security
- Spring Data JPA / Hibernate
- PostgreSQL
- Flyway
- JUnit 5, Mockito and Spring Security Test

## Requirements

- JDK 21
- Maven 3.9+
- Docker with Docker Compose (for local PostgreSQL)

## Run locally

1. Start PostgreSQL:

   ```bash
   docker compose up -d postgres
   ```

2. Run the API:

   ```bash
   ./mvnw spring-boot:run
   ```

   If the Maven wrapper has not yet been generated, use `mvn spring-boot:run`.

3. Check health:

   ```bash
   curl http://localhost:8080/api/v1/health
   ```

The API reads database settings from environment variables. Defaults are provided for local Docker Compose only; replace them with secure values in deployed environments.

## Environment variables

| Variable | Local default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/paysplit` | PostgreSQL JDBC URL |
| `DB_USERNAME` | `paysplit` | Database username |
| `DB_PASSWORD` | `paysplit_local_only` | Local database password |
| `SERVER_PORT` | `8080` | HTTP port |
| `CORS_ALLOWED_ORIGINS` | `http://localhost:3000` | Allowed frontend origin |

Never commit production credentials or real provider secrets.

## API

| Method | Endpoint | Purpose | Access |
|---|---|---|---|
| GET | `/api/v1/health` | Liveness check | Public |

Business endpoints will be added under `/api/v1` and protected by authentication and per-user authorisation.

## Financial safety

- Monetary values are stored as integer minor units (kobo for NGN).
- Allocation records must be written atomically.
- Deposit processing must be idempotent.
- Reusing an idempotency key with a different payload must be rejected.
- User ownership must be checked server-side for every private resource.
- Simulated allocation is never described as a completed bank transfer.

The initial release does not intercept salary payments or hold customer funds. Any future live transfer feature requires supported provider capabilities, appropriate authorisation and compliance checks, verified webhooks, reconciliation, and production credentials.

## Frontend and project overview

- Frontend and project entry point: https://github.com/belloxii/paysplit
- Architecture and required tool-choice writeup: https://github.com/belloxii/paysplit/tree/main/docs
