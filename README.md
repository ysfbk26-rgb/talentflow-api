# KLX Learning Hub

Phase 1 is the backend technical foundation for the KLX Learning Hub: a modular Spring Boot service on Java 25 and PostgreSQL. Business behavior for the 17 functional areas (imports, compliance calculation, IFCAM synchronization, approvals, notifications, dashboards, and AI) is intentionally not implemented yet. The schema, security scaffolding, and module boundaries are in place so those phases can be added without reshaping the model.

## Layout

```
.
├── backend/                 Java 25 / Spring Boot service
├── docker-compose.yml       Local PostgreSQL 16
├── .env.example             Environment variable template
├── ARCHITECTURE.md          Module boundaries and persistence rules
└── frontend/                Reserved for the Angular client (not created in this phase)
```

## Stack

- Java 25
- Spring Boot 4.2
- PostgreSQL 16
- Flyway
- Hibernate with `ddl-auto=validate`
- Stateless JWT (one selected role per token)
- Virtual threads
- RFC 7807 problem details
- OpenAPI UI in dev and test

## Prerequisites

- JDK 25 (Temurin 25.0.5 was used to build this repository)
- Docker, for the local database, or a PostgreSQL 16 instance reachable at `localhost:5432`

## Run locally

```bash
docker compose up -d
cp .env.example .env
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

The dev profile creates three local sessions. They are not production credentials. The password is `DEMO_PASSWORD` (default `ChangeMe-dev-only`). Each login selects exactly one role:

| Email | Roles that can be selected |
| --- | --- |
| `adriana.esteves.00279@example.invalid` | `EMPLOYEE` |
| `adriana.ramos.01875@example.invalid` | `MANAGER` |
| `pedro.almeida.luar.00030@example.invalid` | `TRAINING` or `FINANCE`, in separate sessions |

```bash
curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"pedro.almeida.luar.00030@example.invalid","password":"ChangeMe-dev-only","role":"TRAINING"}'
```

- API: `http://localhost:8080`
- OpenAPI UI: `http://localhost:8080/swagger-ui.html`
- Health: `http://localhost:8080/actuator/health`
- Angular origin allowed by CORS: `http://localhost:4200`

Production requires `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and a `JWT_SECRET` of at least 32 bytes. The prod profile does not seed demo users and does not expose Swagger.

## Tests

The suite starts the Spring context against PostgreSQL, applies Flyway, and checks that Hibernate `ddl-auto=validate` accepts the migrated schema. It also checks reference data and the JWT role selection.

```bash
cd backend
./mvnw test
```

Point the test profile at another database with `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`. The default database is `learninghub_test` on `localhost:5432` with user `klx` / password `klx`.

## What this phase contains

- 12 modules under `com.talentflow_api`: `common`, `config`, `auth`, `organization`, `catalogue`, `imports`, `compliance`, `requests`, `ifcam`, `certifications`, `audit`, `ai`
- 44 tables, matching JPA entities and Spring Data repositories
- Flyway `V1` (schema aligned with Hibernate), `V2` (email, reporting, and partial unique indexes plus business checks), `V3` (roles, section 3.4 parameters, IFCAM structures, PIFOR rules, approval sequence)
- Security foundation: BCrypt, stateless JWT, `@EnableMethodSecurity`, and a current-user abstraction

People, catalogue rows, provider activity, and the previous IFCAM directory are loaded by a later import phase. They are not seeded here.
