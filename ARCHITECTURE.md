# Architecture

KLX Learning Hub is a modular monolith. One Spring Boot process owns one PostgreSQL database and one persistence unit. Features are separated by package, not by deployable. That keeps transactions and foreign keys simple while making the boundary of each later phase obvious.

## Modules

All code lives under `com.talentflow_api`.

| Module | Responsibility |
| --- | --- |
| `common` | Identity base types, pagination, RFC 7807 errors, role enum, current-user port, audit and domain-event ports |
| `config` | Properties, JPA auditing, OpenAPI, correlation ids, editable business parameters |
| `auth` | Users, role assignments, stateless JWT, password encoding, login |
| `organization` | Current people, business units, email aliases, contract history, movements |
| `catalogue` | Providers, courses, learning paths and path assignments |
| `imports` | Import batches and row diagnostics, normalized learning activity, platform entitlements |
| `requests` | Assignments, the fixed approval sequence, approver identities, notifications |
| `certifications` | Registration, validation, and the explicit renewal link |
| `compliance` | Obligations and the current employee compliance projection |
| `ifcam` | Directory snapshots, the 28-column contract, change lines, exceptions, PIFOR reference data |
| `audit` | Append-only audit events and the domain-event outbox |
| `ai` | Stored assistant interactions and grounded recommendations |

## Package conventions

Each feature module uses the same shape:

- `domain` — entities and enums
- `repository` — Spring Data `JpaRepository` interfaces
- `service` — application services. Empty in this phase except authentication and the audit adapters
- `web` — HTTP records and controllers. Authentication is the only controller in this phase

`common` and `config` are the shared kernel. Feature modules may depend on `common`. They may reference another feature's entities when a foreign key is part of the model (a request points at a course, a certification, and an employee). They do not depend on another feature's `web` package.

Two dependency choices avoid cycles:

- `TrainingRequest` points at `Certification`. `Certification` does not point back at the request.
- PIFOR course mappings store `courseCode` and an optional `course` association, because the mapping is reference data and the catalogue is imported later.

A session carries exactly one of `EMPLOYEE`, `MANAGER`, `TRAINING`, or `FINANCE`. A person may be allowed to select more than one role (Training and Finance share a person in the demo), and the token contains only the role chosen at login. `hasRole` checks that single authority.

## Persistence

- Java fields are `camelCase`. Tables and columns are `snake_case`.
- Identifiers are UUIDs assigned by Hibernate (`GenerationType.UUID`).
- Associations are `LAZY`. `@ManyToOne` sets this explicitly because JPA's default is eager.
- `equals` / `hashCode` live on `IdentifiableEntity` and use the identifier plus the concrete class, so Hibernate proxies compare correctly and unsaved instances are not equal.
- `toString` prints the type and id. It does not touch associations or password hashes.
- Business aggregates extend `AuditableEntity` (`createdAt`, `createdBy`, `updatedAt`, `updatedBy`). The auditor is the authenticated email, or `system` when no user is bound.
- Audit events, outbox rows, import rows, change lines, and processing exceptions extend `AppendOnlyEntity`. Their timestamps are assigned in `@PrePersist`, so writing an audit row does not recurse through the auditor.
- Narrative columns are `varchar(4000)`. JSON payloads are `jsonb`. Instants are `timestamp(6) with time zone`. Money and hours use `numeric`.
- Enums are stored as strings. IFCAM category values `KLx_Int` and `KLx_Ext` use an attribute converter so the directory token is stored as specified.
- Hibernate `ddl-auto` is `validate`. Flyway owns the schema. `V1__baseline_schema.sql` is the relational shape Hibernate validates, including nullability, lengths, enum checks, unique keys, and foreign keys. `V2` adds indexes and business checks that Hibernate does not generate. `V3` seeds reference data.

### Indexes that later phases rely on

- Case-insensitive email match on HR `email`, `email_klx`, `client_email`, historical aliases (unique), unresolved activity emails, and directory mail.
- Employee manager, primary business unit, and KLx codes.
- Activity by employee and date, course and date, provider content, and request.
- Obligations by employee and status, with partial unique keys for one training obligation per employee and course and one certification obligation per employee and certification.
- Requests, assignments, certification expiry, notifications, audit lookup, import idempotency hash, and unpublished outbox rows.

### Business checks in `V2`

- An employee is not their own manager.
- A mandatory assignment has a target date. A recommendation response exists only on a recommendation.
- A training request names a course or a certification, and its cost is not negative.
- An active course has an external URL.
- A certification expires on or after the day it was obtained.
- Normalized progress, when present, is between 0 and 100.

### What is derived, and what is history

Obligation status and `employee_compliance_statuses` are projections. A later phase may update them when parameters or the reference date change. `audit_events`, approval decisions, notifications, and import diagnostics are history. Recalculation must not delete or rewrite them. The `AuditTrail` and `DomainEventPublisher` ports are the hooks for that rule. The audit module persists both.

## Reference data

`V3` loads the shared baseline that does not depend on the participant files:

- Roles `EMPLOYEE`, `MANAGER`, `TRAINING`, `FINANCE`
- Providers IFCAM, LinkedIn Learning, Pluralsight
- Approval sequence Manager, then Training, then Finance for a paid request only
- The 19 IFCAM structures, including the exact canonical name `Degroof- Petercam`, and the three BU aliases
- Nine PIFOR target groups, their sorted code lists, and the nine applicability rules evaluated in ascending priority
- Thirteen synthetic PIFOR-to-course mappings (`InitialDeadlineDays` 30) keyed by course code
- Section 3.4 parameters: reference date `2026-12-10`, short-course threshold 20 hours, warning windows 15 / 30 / 60 days, EUR, IFCAM language `2`, domain `462`, `NEW-` prefix, profile `Apprenant`, import name `Generic`, and the PRM directory fallback

The PRM fallback is directory configuration. It does not create a manager relationship.

## Security

- Stateless sessions. CSRF is disabled because browsers do not send a cookie session.
- `POST /api/v1/auth/login` checks the password, then checks that the requested role is assigned, then issues an HMAC JWT whose `role` claim is that single role.
- Every other API route requires a bearer token. Health, info, and the OpenAPI UI are public. Production turns the OpenAPI UI off.
- Login and access failures are RFC 7807 problem details, including a `code` and the `X-Correlation-Id`.
- Method security is enabled. A test-only probe confirms `hasRole('TRAINING')`.
- When `JWT_SECRET` is absent, dev and test use a built-in local secret. The prod profile refuses to start without a secret of at least 32 bytes.
- `token_revocations` is reserved for later logout. Tokens issued in this phase do not yet carry a `jti`.

## Runtime

- `spring.threads.virtual.enabled=true`
- HikariCP pool `learning-hub`
- `open-in-view` is off
- CORS allows `http://localhost:4200` and exposes `X-Correlation-Id`
- Profiles: `dev` (demo users, SQL debug), `test` (validate + Flyway, no demo users), `prod` (required datasource and JWT secret, ECS console logs, no Swagger, no demo users)

## Out of scope for this phase

Loading the participant datasets, calculating compliance, generating the IFCAM directory and change report, sending notifications, and answering assistant questions. The tables those features write already exist.
