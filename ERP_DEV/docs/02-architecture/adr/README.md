# Architecture Decision Records

One file per decision: context → decision → consequences. A record is never rewritten after it is accepted; a change gets a new ADR that supersedes the old one.

| ADR | Title | Status |
|---|---|---|
| [ADR-001](ADR-001-microservices-and-stack.md) | Microservices per the Phase 1 Blueprint, same tech stack as before | Proposed (2026-11-15) |
| [ADR-002](ADR-002-keycloak-employee-identity.md) | Keycloak is the only identity provider for employees | Superseded by ADR-006 (Keycloak runs until the 2.0-I8 cutover) |
| [ADR-003](ADR-003-fresh-start-archive.md) | Fresh start on a new branch, previous ERP archived | Accepted (2026-11-15, executed) |
| [ADR-004](ADR-004-data-and-platform.md) | Data & platform architecture: Postgres as system of record, JSONB content, object storage, Redis non-durable, no MongoDB | Accepted (2026-11-30) |
| [ADR-005](ADR-005-hosting-backup-monitoring-cicd.md) | Hosting (VPS + Compose, staging on the 8 GB VPS), files on a volume, pgBackRest + restic, Prometheus/Grafana/Loki, CI/CD to private GHCR, k6 | Accepted (2026-11-30) |
| [ADR-006](ADR-006-auth0-identity.md) | Auth0 for staff and guests, one tenant per environment, config as code (`infra/auth0`), I1 spike evidence | Proposed (2026-12-02, 2.0-I1) |
| [ADR-007](ADR-007-rbac-model.md) | Staff RBAC on Auth0: permission checks only, nine approved staff roles, ownership rules (request/approve/execute), roles created with their first module | Accepted (2026-12-15, 2.2-R1) |
| [ADR-008](ADR-008-events-kafka-outbox.md) | Events between services: one Kafka KRaft node, transactional outbox + relay, idempotent consumers, DLQ after 3 tries, JSON envelope + schema files, shared `erp-events` module | Accepted (2026-12-26, 2.1-A1) |
| [ADR-009](ADR-009-pms-service.md) | pms-service (:8096, `pms_db`): rooms, reservations, front office, housekeeping as schema-per-module modules with ArchUnit rules | Accepted (2026-12-26, 2.3-M1) |
| [ADR-010](ADR-010-billing-service.md) | billing-service (:8095, `billing_db`): Money in paise + one TaxEngine, payment/terminal/e-invoice adapter contracts, settlement line format, OpenPDF | Accepted (2026-12-26, 2.5-B1) |

Records of the previous ERP (ADR-001/002 in the archive) are on branch `archive/hotel-draft` and do not apply to this baseline.
