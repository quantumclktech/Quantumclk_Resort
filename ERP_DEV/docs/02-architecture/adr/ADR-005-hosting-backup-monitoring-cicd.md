# ADR-005: Hosting, backups, monitoring and CI/CD

- Status: **Accepted** (2026-11-30, Ashish). Written in unit 2.10-N1.
- Builds on: [2.10 plan](../../03-phases/phase-2/2.10-nonfunctional-golive-PLAN.md) (D-184…D-187, review fixes D-299…D-310), [sizing](../../03-phases/phase-2/2.10-hosting-storage-sizing.md), [ADR-004](ADR-004-data-and-platform.md) (data), [2.11 remote support](../../03-phases/phase-2/2.11-remote-support-operations-PLAN.md) (VPN, GlitchTip, D-311…D-324), libraries D-344.
- New choices in this ADR: D-356 (staging on the 8 GB VPS), D-357 (files on a disk volume), D-358 (pgBackRest), D-359 (k6), D-360 (private repo and images).
- Audience: whoever builds units 2.10-N2…N6 and runs the servers; Ashish, who approves.

## Context

Production still runs on a laptop behind an ngrok tunnel (R-012). Phase 2 adds Kafka, about 12 services, real payments and personal data, so it needs a real server, backups that can be restored, monitoring that wakes someone up, and a repeatable deploy. Most of the direction was decided in the 2.10 review; this record puts it in one place and settles what was left open: the staging server, file storage, the backup tool, the load-test tool and the performance targets.

---

## 1. Servers and environments

| Environment | Server | Size | Runs | Data |
|---|---|---|---|---|
| **dev** | laptop + Ashish's **8 GB VPS** (dev infrastructure: Postgres, Redis, Kafka, Mailpit, Keycloak until the Auth0 cutover) | laptop 7.6 GB; VPS 8 GB / 100 GB | the service being edited runs on the laptop and reaches the VPS through an SSH tunnel on the usual local ports | fake |
| **staging / UAT** | **the same 8 GB VPS at first** (D-356), its own Compose project | slim (§1.1) | every service, web, landing | **fake only**; production data is never copied down |
| **production** | **production VPS**, India region (D-184, D-300) | 8 vCPU / **32 GB** / 200 GB NVMe | everything + monitoring | real |
| **production standby** | second VPS, other data centre, same region (D-299) | 4 vCPU / 8–16 GB / 200 GB | Postgres streaming replica (manual failover, ≤ 30 min) | real (replica) |

All servers: Ubuntu LTS, Docker Engine + Compose v2, managed by QuantumCLK. Kubernetes is not used (one host per environment is enough for a 36-room resort).

### 1.1 Staging on the shared 8 GB VPS (D-356)
Ashish chose to start staging on the VPS he is bringing instead of a separate 16 GB server. That is safe only with these rules:
- **Separate Compose project, network and volumes** for dev and staging. Staging has its own databases and DB users (one per service, as everywhere) and its own secrets.
- **Nothing public except Caddy 80/443 for the staging hostnames.** Postgres, Redis, Kafka and Mailpit listen on `127.0.0.1` or the internal Docker network only; developers reach them through SSH tunnels or the VPN (D-311).
- **Memory budget** (container limits; JVMs with `-XX:MaxRAMPercentage`, Kafka heap 512 MB):

  | Part | Budget |
  |---|---|
  | Shared infra (Postgres 1.5 GB, Kafka 1 GB, Redis 128 MB, Mailpit 64 MB, Caddy 64 MB) | ~2.8 GB |
  | Keycloak (only until the Auth0 cutover, W1) | 0.7 GB |
  | Staging services, ~300 MB each (Wave 1: gateway, access, guest, lead = 4) | 1.2 GB → grows with each wave |
  | Staging web + landing (Next.js production server) | 0.4 GB |
  | Light monitoring for staging (node exporter + Prometheus, 7-day retention; no Loki/Tempo) | 0.4 GB |
  | OS + headroom | ~1.5 GB |

- **Move staging to its own 16 GB VPS** (the planned size) when any of these happens: memory above 85 % for a day, the OOM killer runs, or Wave 3 starts (billing + front office bring the service count to ~10). This is a planned step, not a surprise.

### 1.2 Network and access (production; staging the same, smaller)
```
Internet ──443──► Caddy (TLS, HSTS, security headers, body limits)
                    ├─ www.<domain>  → landing (Next.js)
                    ├─ erp.<domain>  → staff web (static files)
                    └─ api.<domain>  → api-gateway → services (internal network only)
Grafana, GlitchTip, Postgres, Redis, Kafka → internal only; people reach them through WireGuard (D-311)
SSH → keys only, `deploy` user, allow-list; no root login
```
The gateway's visitor-IP setting `TRUSTED_PROXY_HOPS` (D-350) is **1** on a VPS where Caddy is the only proxy (2 today: ngrok → Caddy). A wrong value either puts every visitor in one rate-limit bucket or lets a client fake its address, so it is part of each server's checklist.

---

## 2. Files: disk volume behind an `ObjectStore` interface (D-357)

ADR-004 left "MinIO or provider storage" to this ADR. Decision: **neither for now**.
- Files (website images, payment proofs, ID scans, PDFs) are stored on a **Docker volume on the VPS**, through a small `ObjectStore` interface in each service that owns files (`put / get / delete / exists`, key = random id, metadata row in Postgres as ADR-004 §A says).
- **Private files are encrypted** before they touch the disk (AES-256-GCM with a per-environment key, exactly how payment proofs already work in access-service). Public website images are stored plain.
- **restic** backs the volume up nightly, encrypted, off-site (§3).
- Why: the resort's files are small (sizing §3: a few GB a year); a disk volume needs no extra service or credentials and is already proven in Phase 1. MinIO's free edition stopped being packaged and maintained in 2025, and provider S3 adds a cost and keys we don't need yet.
- Later: if files outgrow the disk or a second app server is added, an S3 implementation of the same interface replaces it with no change to callers.

---

## 3. Backups and recovery (D-185 + D-358)

| What | Tool and schedule | Where |
|---|---|---|
| PostgreSQL (all service DBs, one server) | **pgBackRest** (D-358): nightly **full** backup + **continuous WAL archiving** (point-in-time restore); repository encryption on; `pgbackrest check` after each backup and `verify` weekly | off-site S3-compatible storage in a **different Indian region** (Q-127), object lock where the provider offers it |
| File volume, configs, Caddy data | **restic**, nightly, encrypted | same off-site storage, separate repository |
| Kafka | **not backed up**: it only carries messages; the outbox tables are the truth (D-302) | — |
| Secrets | team password-manager vault, two holders + sealed offline copy of the RFID master key (D-301) | — |

- Retention **30 days** (more if Q-127 says so). Targets **RPO ≈ 5 minutes, RTO ≈ 4 hours** (D-185); with the standby replica (D-299) a server failure is ≤ 30 minutes.
- **Why pgBackRest over WAL-G:** built-in repository encryption and retention rules, and `check`/`verify` commands that prove a backup is usable, which the monthly restore test and the alerts rely on. Needs a version that supports PostgreSQL 18 (checked and pinned in N5).
- **Monthly restore test** (automated, N5): restore to a throwaway VM, check row counts, the latest booking and a sample invoice, check the vault secrets' hashes, start Kafka empty and let the outboxes re-send, then destroy the VM and log the result.
- Every production deploy takes a fresh backup first (§5).
- Staging is backed up only by its Compose files and seed scripts (fake data; `reset-training-data`, D-305).

---

## 4. Monitoring, logs and errors (D-186 + D-344)

| Need | Tool | Where it runs |
|---|---|---|
| Metrics + dashboards | Prometheus + Grafana (Spring Actuator/Micrometer, node exporter, Postgres exporter, cAdvisor) | production; staging light |
| Logs | Loki (structured JSON with correlation id; personal data already scrubbed) | production |
| Alerts | Alertmanager → email + the on-call channel (Q-128) | production |
| Errors with stack traces | GlitchTip (self-hosted, Sentry SDKs; D-312) | production |
| Traces | OpenTelemetry + Grafana Tempo (D-344), switched on when Kafka flows exist | production |
| Uptime from outside | an external uptime service checking website, ERP, API health and webhooks (provider chosen in N6; free tier is enough) | outside the VPS |

Retention: logs 30 days, metrics 90 days, alert history 1 year (D-304). The alert list is in the 2.10 plan §6. Budget on production: about 2–3 GB RAM (included in the 32 GB).

---

## 5. CI/CD (D-187 + D-360)

- **GitHub Actions** (the existing `ci.yml` stays: tests, gitleaks; the dependency-review job was removed on 2026-12-12, D-404, because the repo's Dependency graph setting cannot be turned on by the team) plus, from N4:
  - multi-stage Dockerfiles (JRE base, **non-root**, health check) for each service, the staff web and the landing site;
  - **Trivy** image scan (fails on critical) and an **SBOM** (Trivy produces it; no extra tool);
  - images pushed to **GHCR, private** (D-360), tagged `vX.Y.Z` and the git sha; base images pinned by digest.
- **Staging:** deploys automatically on a release tag: the job SSHes in as `deploy` with a deploy key, `docker compose pull && up -d` in dependency order, Flyway runs at service start, then smoke tests.
- **Production:** the same job behind a **GitHub Environment with manual approval by Ashish**; pre-deploy pgBackRest backup → deploy → smoke tests → **automatic rollback to the previous tags** if they fail. Migrations stay backward-compatible (expand → deploy → contract), so image rollback is safe.
- **Dependabot** weekly (Maven, npm, Docker, Actions), security fixes immediately (D-303).
- **Blockers before N4 (Ashish, D-309):** the GitHub token needs the `workflow` scope; the VPS `deploy` user needs our SSH public key; the repo must be **private** (D-360).
- The plain source copy per release in the production repo (D-142) may continue; it is no longer the deploy mechanism.

---

## 6. Test tools and performance targets (D-359)

- **Playwright** (approved D-344): E2E journeys on staging (N8).
- **k6** (approved now, D-359): a performance smoke test against **staging** only, never production. It runs from CI or a developer machine; nothing is installed on the servers.
- **Targets** (proposal; confirmed or adjusted with the first k6 run in N8):

  | Scenario | Load | Target |
  |---|---|---|
  | Staff screens (reads) | 25 concurrent staff | p95 < 300 ms |
  | Writes (booking, check-in, payment record) | same | p95 < 800 ms |
  | Public website + availability search | 50 concurrent visitors | p95 < 1 s, 0 errors |
  | Booking race (same room, 20 parallel) | burst | **exactly one** booking, never an oversell |

  Why these numbers: 36 rooms and a small staff; the risk is not volume but correctness under bursts (weekend check-ins, OTA updates).

---

## 7. Consequences

- One VPS per environment with Compose keeps operations simple; scaling beyond one host is not planned for this resort.
- The shared 8 GB staging VPS saves cost now, but it **will** need the 16 GB move around Wave 3. Staging measurements on it are not a guide to production performance; k6 targets are checked on staging as it is at that time and noted as such.
- Files on a volume tie the file-owning services to one host. Accepted; the `ObjectStore` interface keeps the S3 path open.
- More moving parts on production (monitoring, GlitchTip, backups): each one is a Compose service with limits, health checks and an alert when it stops.

## 8. Open items (blocking production, not this ADR)

- **Q-125** production VPS provider, region and who pays; **Q-126** domains and DNS; **Q-127** off-site backup storage provider; **Q-128** alert channel and on-call. Staging needs only Ashish's VPS details (provider, OS, region, SSH key login; never passwords in chat, D-346).
- D-309 blockers (token scope, deploy key) and D-360 (private repo) before N4.

## 9. Work that follows (2.10)

N2 containers + Compose (prod and staging profiles) · N3 VPS provisioning + hardening, staging first on the 8 GB VPS, retire ngrok · N4 CI/CD · N5 backups + restore test · N6 monitoring. Order per the [execution plan](../../03-phases/phase-2/PHASE-2-EXECUTION-PLAN.md). The dev-infrastructure part of N3 (Postgres, Kafka, Redis on the 8 GB VPS) is done early in Wave 1, because Kafka does not fit on the laptop.
