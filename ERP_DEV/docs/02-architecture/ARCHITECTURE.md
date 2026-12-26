# Architecture Overview — Golden Hills Resort ERP (Phase 1)

- Status: **Proposed. Waiting for Ashish's review** (Milestone 1, 2026-11-15).
- Baseline: Phase 1 Blueprint (extract), which Ashish adopted on 2026-11-15. Decisions: [ADR-001](adr/ADR-001-microservices-and-stack.md), [ADR-002](adr/ADR-002-keycloak-employee-identity.md) (superseded by [ADR-006](adr/ADR-006-auth0-identity.md)), [ADR-003](adr/ADR-003-fresh-start-archive.md).
- Audience: developers joining the project. Read [DAY-ONE](../00-onboarding/DAY-ONE.md) first.

## 1. What Phase 1 delivers

A working path from the public website to the sales team (Blueprint §8, §20):

1. A visitor browses the **landing page** (`landing-page/`, Next.js, unchanged), registers or logs in as a guest, and submits an inquiry.
2. The inquiry becomes a **lead**.
3. **Employees** sign in to the staff ERP with Auth0 (ADR-006; Keycloak removed in 2.0-I8a), and an **Admin** onboards and deactivates employees.
4. A **Sales Executive** sees the lead queue and claims a lead. Only one executive can win a claim.

Not in Phase 1 (Blueprint §8, confirmed by Ashish on 2026-11-15): confirmed bookings, room allocation, payment collection, OTA, folio, POS, housekeeping, membership/RFID and HR. The follow-ups, status machine, SLA escalation, notifications, reassignment, conversion requests and CMS are **Phase 1 features scheduled for a later increment** (see phase1_plan.md §6).

## 2. System diagram

```mermaid
flowchart LR
  subgraph Browser
    LP["landing-page (Next.js) :3000"]
    WEB["web — staff ERP (React+TS+Vite) :5173"]
  end
  KC["Auth0 (hosted)\nstaff-db (employees) · sms + Google (guests)"]
  GW["api-gateway (Spring Cloud Gateway) :8082\nJWT check · rate limit · correlation id · CORS"]
  subgraph Services["Spring Boot services (each own DB + Flyway)"]
    ACC["access-service :8091\nemployees · Auth0 Management API · /me"]
    GST["guest-service :8092\nmember accounts (Auth0)"]
    LEAD["lead-service :8093\ninquiries · lead queue · claim · outbox"]
    NOTI["notification-service :8094\n(later increment)"]
  end
  PG[("PostgreSQL 18\naccess_db · guest_db · lead_db · notification_db")]
  KAFKA[["Kafka 3.7 (KRaft)"]]
  REDIS[("Redis 8\ngateway rate limits")]
  SMTP["SMTP (Mailpit in dev)"]

  LP -- "/api/v1/portal/**" --> GW
  WEB -- "OIDC code+PKCE" --> KC
  WEB -- "Bearer JWT /api/v1/**" --> GW
  GW --> ACC & GST & LEAD
  GW -.-> REDIS
  ACC -- "Admin REST API (client credentials)" --> KC
  KC --> SMTP
  ACC & GST & LEAD & NOTI --> PG
  LEAD -- "outbox → LeadCreated" --> KAFKA --> NOTI
  KC --> PG
```

**The gateway listens on `:8082`.** That is the URL the unchanged landing page already calls (`portal-client.ts` falls back to `http://localhost:8082/api/v1/portal`), so the public site works with no code or config change.

## 3. Services (Blueprint §4: build a service only when it has a real use case)

| Service | Owns | Phase 1 increment | Port |
|---|---|---|---|
| `api-gateway` | Routing, JWT validation, rate limits (Redis), request-size limits, correlation IDs, CORS. **No business logic, no DB** | 1 | 8082 |
| `access-service` | Employee profiles, Auth0 account provisioning and status sync, `/me`, account audit. Blueprint "Access Control" service. Long-term ownership of employee records versus the future HR & Workforce service: Q-028 | 1 | 8091 |
| `guest-service` | Guest and member accounts on Auth0 (by mobile; WhatsApp code or Google), welcome email, guest profile (Blueprint §6 Guest & CRM) | Loyalty Membership increment (D-119…D-122; supersedes D-114). See [MEMBER-LOGIN.md](identity/MEMBER-LOGIN.md) | 8092 |
| `lead-service` | Inquiries/leads, public reference, activity history, atomic claim, transactional outbox | 2 | 8093 |
| `notification-service` | Email adapter, delivery attempts, retries, dead-letter queue | Later increment (with SLA) | 8094 |
| `billing-service` | Folios, charges, tax engine, payments, invoices, refunds, cashier shifts, company accounts ([ADR-010](adr/ADR-010-billing-service.md)) | 2.5-B2 (Wave 3) | 8095 |
| `pms-service` | Rooms, reservations, front office/stays, housekeeping as modules ([ADR-009](adr/ADR-009-pms-service.md), D-232). Skeleton built in 2.3-M2 slice 1; rooms module from slice 2 | 2.3-M2 (Wave 2) | 8096 |
| `channel-service` | Channel-manager adapter, OTA sync (2.1 stage B) | 2.1-B1 (Wave 4) | 8097 (reserved) |
| CMS | Public content | Not scaffolded. The landing page is static today; Blueprint Q-015 (CMS in Phase 1?) is open | — |

Each service is its own Maven project (its own `pom.xml`, Dockerfile, tests and CI job; Blueprint ADR-015). No service touches another service's database (Blueprint §2).

## 4. Data ownership (Blueprint §6)

| Database | Owner | DB user | Contents |
|---|---|---|---|
| `access_db` | access-service | `access_svc` | `employee`, `audit_event`, `idempotency_key`, `property`, `department`, `employee_assignment` (2.2-R3), `role_assignment_rule`, `role_request`, `identity_repair` (2.2-R6a-F1, D-449) (2.2-R6a), `temporary_grant` (2.2-R6b, D-455) ([AUTHENTICATION §9](identity/AUTHENTICATION.md)) |
| `guest_db` | guest-service | `guest_svc` | `guest_account` (our `guest_id`, Auth0 `idp_subject`, email, names, mobile, source, welcome sent) + append-only `audit_event`. **No passwords, no membership data** (D-120); consent later |
| `lead_db` | lead-service | `lead_svc` | `lead`, `lead_activity`, `outbox_event`, `idempotency_key` |
| `notification_db` | notification-service | `notification_svc` | Delivery attempts (later) |
| `pms_db` | pms-service | `pms_svc` | Schemas `rooms`, `reservations`, `frontoffice`, `housekeeping`, shared `pms` (outbox, processed_event, idempotency, audit, job_run) (ADR-009, from 2.3-M2) |
| `billing_db` | billing-service | `billing_svc` | Folios, charges, tax rules, payments, invoices … (2.5 §3, ADR-010, from 2.5-B2) |

One PostgreSQL 18 cluster with a separate database and a separate least-privilege user per service (Blueprint §6 allows this for the first environment). Flyway migrations per service. No hard deletes: use status changes.

## 5. Communication

- **Synchronous:** REST/JSON via the gateway. Service-to-service calls (rare in Phase 1) use timeouts, bounded retries and propagate `X-Correlation-Id`.
- **Asynchronous:** Kafka. Phase 1 events: `LeadCreated` (increment 2), with `LeadClaimed` and the others added along with their features. Every event has the Blueprint §5 envelope (`eventId, eventType, eventVersion, occurredAt, producer, correlationId, aggregateId`). Events are written to the `outbox_event` table **in the same transaction** as the business change, then published by a relay. Consumers keep processed `eventId`s, so a repeated event is handled once.
- **A lead must never be lost** if Kafka is down. The DB commit is what counts; the outbox catches up later (Blueprint §9 Journey E).

## 6. Security architecture

Full detail: [identity/AUTHENTICATION.md](identity/AUTHENTICATION.md) (staff), [identity/MEMBER-LOGIN.md](identity/MEMBER-LOGIN.md) (members), [identity/AUTH0-SETUP.md](identity/AUTH0-SETUP.md) (tenant setup), [identity/SECURITY-TESTS.md](identity/SECURITY-TESTS.md) (every check and its test).
- Staff: Auth0 database connection `staff-db`, OIDC Authorization Code + PKCE, tokens kept in memory, 5-minute access tokens, refresh-token rotation.
- Every service is an OAuth2 resource server. It checks:
  - the JWT signature (JWKS), `iss`, `exp`;
  - `aud=erp-api`, and `azp` = the staff app (staff and website share one issuer, D-369).

  Roles come from the Action claim `https://goldenhills/roles`, permissions from `permissions` (Auth0 RBAC). Every request goes through the checks authenticated → permission → record scope → transition → audit.
- Deactivation is immediate: the gateway refuses blocklisted employees (Redis; fail closed). A role, department or OTP change refuses the person's older tokens at their next call (2.2-R5, D-434). Risky actions need an OTP from the last 5 minutes, read from the Action claim `https://goldenhills/mfa_time` (D-191, D-409).
- Guests: separate Auth0 connections (`sms` WhatsApp code, Google) and API `guest-api` (2.0-I6a).
- Secrets come only from environment variables or a secrets manager; gitleaks runs in CI.
- HTTPS everywhere outside local dev.

## 7. Repository layout

```text
ERP_Resort/
├── landing-page/                      public website (Next.js) — UNCHANGED in Phase 1
├── ERP_DEV/
│   ├── services/
│   │   ├── api-gateway/               README now; code in increment 1
│   │   ├── access-service/            README now; code in increment 1
│   │   ├── guest-service/             member accounts + welcome email (Loyalty Membership)
│   │   └── lead-service/              README now; code in increment 2
│   ├── web/                           staff ERP (React) — README now; code in increment 1
│   ├── infra/                         docker-compose, Auth0 tenant config (auth0/), DB init, proxy
│   └── docs/
│       ├── README.md                  documentation index
│       ├── 00-onboarding/             DAY-ONE, GLOSSARY
│       ├── 01-requirements/           REQUIREMENTS, TRACEABILITY, CHANGE_REQUESTS, source-extracts/
│       ├── 02-architecture/           this file, api.md, identity/, adr/
│       ├── 03-phases/phase-1/         phase1_plan.md
│       └── logs/                      STATE, DEVLOG, DECISIONS, OPEN_QUESTIONS, RISKS, RESOURCES_LOG
├── .github/workflows/ci.yml           secret scan · landing-page check · per-service builds
├── AGENTS.md, .opencode/              agent operating rules (erp-prp)
└── archive (git only)                 branch archive/hotel-draft, tag archive-hotel-draft-2026-11-15
```

`notification-service/` isn't created until its increment starts (Blueprint §4: no empty placeholder services).

## 8. Local environment (increment 1, slice S1 — built)

```bash
docker compose --env-file ERP_DEV/.env -f ERP_DEV/infra/docker-compose.yml up -d --wait
```

This starts PostgreSQL 18 (host port **5433**, because a system PostgreSQL often owns 5432), Redis 8 (:6379, password required) and Mailpit (SMTP :1025, UI http://localhost:8025) and the Caddy proxy (:8088). Sign-in is on the Auth0 dev tenant (hosted). All ports bind to 127.0.0.1. Kafka joins in 2.1-A1 slice 2 (one KRaft node, events per [ADR-008](adr/ADR-008-events-kafka-outbox.md)). Exact steps: [DAY-ONE §5](../00-onboarding/DAY-ONE.md).

## 9. Observability (Blueprint ADR-014, increment 1 baseline)

- JSON structured logs with `correlationId`, `actorId` and `service`. Never log tokens, passwords, action links or full guest messages.
- Spring Boot Actuator `health/readiness/liveness`, plus Micrometer metrics. Prometheus, Grafana and OpenTelemetry tracing are added when staging exists (ops increment; listed in phase1_plan).

**Member tokens at the gateway (D-126):** `/api/v1/portal/**` is passed through without reading the bearer token; guest-service and access-service validate the website's Auth0 tokens themselves (aud `guest-api`, azp = website app; [MEMBER-LOGIN.md](identity/MEMBER-LOGIN.md) §4). Staff paths keep the gateway's `erp-api` token check.
