# KLX Learning Hub (TalentFlow) — Backend API

Backend service for **KLX Learning Hub (TalentFlow)**, an enterprise learning governance and compliance platform built with **Spring Boot 4.2**, **Java 25**, and **PostgreSQL 16**.

It implements end-to-end training compliance (`PIFOR` & mandatory rules), multi-source HR/training data ingestion, employee movement processing (`M000`–`M008`), 28-column IFCAM directory synchronization & change reporting, sequential training request approvals, certification tracking, audit logging, and a grounded role-scoped AI assistant.

---

## Tech Stack

- **Runtime & Framework:** Java 25, Spring Boot 4.2, Virtual Threads
- **Database & Migrations:** PostgreSQL 16, Flyway (`V1`–`V7`), Hibernate (`ddl-auto=validate`)
- **Security:** Stateless JWT authentication with explicit single-role sessions (`EMPLOYEE`, `MANAGER`, `TRAINING`, `FINANCE`) and token revocation
- **API & Contracts:** REST (`/api/v1`), RFC 7807 Problem Details, OpenAPI / Swagger UI (`dev` & `test` profiles), Spring Boot Actuator (`/actuator/health`)
- **Code Quality & Testing:** Spotless (Palantir Java Format), JUnit 5 + PostgreSQL integration suite (**70 tests**)
- **Delivery:** Multi-stage Docker image (non-root `appuser`), GitHub Actions CI/CD, GHCR publishing, optional VPS SSH deploy (with Tailscale support)

---

## Modular Architecture

```text
src/main/java/com/talentflow_api/
├── ai/               Grounded AI assistant (/api/v1/ai/ask) with role guardrails & interaction log
├── assignments/      Mandatory & bulk course assignments, acceptance, and self-enrolment
├── audit/            Persistent audit trail (/api/v1/audit/events) and domain event outbox
├── auth/             JWT issuance, role selection, revocation, and dev demo user seeding
├── catalogue/        Training catalogue CRUD, activation/deactivation, and search
├── certifications/   Certification registry, expiry tracking, and renewal alerts
├── common/           Shared exceptions, RFC 7807 handler, pagination, and utilities
├── compliance/       PIFOR & obligation calculation engine, KPIs, business parameters, CSV export
├── config/           Security, CORS, OpenAPI, and async/virtual-thread configuration
├── ifcam/            IFCAM 28-column directory export, change report CSV, and M000–M008 movements
├── imports/          Multi-source CSV/XLSX ingestion (10+ dataset types) with batch diagnostics
├── notifications/    In-app notification feed, read state, and manager/training reminders
├── organization/     Employees, organizational hierarchy, managers, and reminder dispatch
└── requests/         Training requests, sequential manager/training/finance approval workflow
```

### Flyway Migrations (`src/main/resources/db/migration/`)

| Version | File | Scope |
| --- | --- | --- |
| `V1` | `V1__baseline_schema.sql` | Core tables for auth, organization, catalogue, imports, and learning activities |
| `V2` | `V2__indexes_and_business_checks.sql` | Performance indexes and relational integrity constraints |
| `V3` | `V3__seed_reference_data.sql` | Roles, business parameters, and baseline reference data |
| `V4` | `V4__compliance_engine.sql` | Obligations, PIFOR snapshots, KPI summaries, and compliance tracking |
| `V5` | `V5__requests_certifications_notifications.sql` | Training requests, sequential approvals, certifications, and notifications |
| `V6` | `V6__ifcam_movements_audit_ai.sql` | IFCAM sync runs, directory snapshots, movements, audit trail, and AI logs |
| `V7` | `V7__assignments_reminders_catalogue_write.sql` | Assignments, bulk assignments, reminders, and catalogue write support |

---

## Core API Endpoints (`/api/v1`)

| Area | Key Endpoints |
| --- | --- |
| **Auth** | `POST /auth/login`, `POST /auth/logout`, `GET /auth/me` |
| **Imports** | `POST /imports/{sourceType}`, `GET /imports/batches`, `GET /imports/batches/{id}` |
| **Catalogue** | `GET/POST /catalogue/courses`, `PUT /catalogue/courses/{id}`, `POST /catalogue/courses/{id}/{activate,deactivate,enrol}` |
| **Assignments** | `GET/POST /assignments`, `POST /assignments/bulk`, `POST /assignments/{id}/accept`, `POST /assignments/accept-all` |
| **Compliance & KPIs** | `GET /compliance/obligations`, `GET /compliance/obligations/export.csv`, `GET /compliance/kpis`, `POST /compliance/recompute` |
| **Employees** | `GET /employees`, `GET /employees/{id}`, `POST /employees/{id}/remind` |
| **Requests & Approvals** | `GET/POST /requests`, `POST /requests/{id}/{approve,reject}` |
| **Certifications** | `GET /certifications`, `GET /certifications/expiring` |
| **IFCAM & Movements** | `GET/POST /ifcam/sync-runs`, `GET /ifcam/sync-runs/{id}/{directory.csv,change-report.csv}`, `GET/POST /movements` |
| **Notifications & Audit** | `GET /notifications`, `GET /audit/events` |
| **AI Assistant** | `POST /ai/ask` |
| **Health** | `GET /actuator/health` |

---

## Demo Accounts (`dev` profile)

Default password in `dev`: `ChangeMe-dev-only`. Login requires selecting a single active `role`:

| Role | Email |
| --- | --- |
| `EMPLOYEE` | `adriana.esteves.00279@example.invalid` |
| `MANAGER` | `adriana.ramos.01875@example.invalid` |
| `TRAINING` | `pedro.almeida.luar.00030@example.invalid` |
| `FINANCE` | `pedro.almeida.luar.00030@example.invalid` |

---

## Running Locally

### Prerequisites
- **JDK 25** (e.g., Eclipse Temurin 25)
- **PostgreSQL 16** (local service or Docker)

### Environment Variables

See `.env.example` for the full template. Key variables:

- `SPRING_PROFILES_ACTIVE` (`dev` locally, `prod` in production)
- `DB_URL` (e.g. `jdbc:postgresql://localhost:5432/talentflow`)
- `DB_USERNAME` / `DB_PASSWORD`
- `JWT_SECRET` (required in `prod`, minimum 32 bytes)
- `SERVER_PORT` (default `8080`)

### Start the API

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

- API base URL: `http://localhost:8080/api/v1`
- Health check: `http://localhost:8080/actuator/health`
- Swagger UI (`dev` profile): `http://localhost:8080/swagger-ui.html`

---

## Code Quality & Tests

```bash
# Check formatting (Spotless / Palantir Java Format)
./mvnw -B spotless:check

# Auto-format code
./mvnw -B spotless:apply

# Run full test suite against PostgreSQL 16
./mvnw -B test
```

---

## Docker & CI/CD

- **`Dockerfile`**: Two-stage Temurin 25 JDK → JRE build running as non-root `appuser` with `/actuator/health` healthcheck.
- **`docker-compose.prod.yml` & `DEPLOY.md`**: Production deployment stack pulling published GHCR images alongside PostgreSQL 16.
- **`.github/workflows/backend-ci.yml`**:
  - Runs Spotless check + PostgreSQL 16 test suite on pushes and PRs to `main`, `master`, `dev`, and `develop`.
  - On merge/push to `master`, builds and pushes `ghcr.io/<owner>/talentflow-api:latest` (and `:<sha>`) to GitHub Container Registry, and optionally connects via Tailscale + SSH to update the VPS when deployment secrets are configured.
