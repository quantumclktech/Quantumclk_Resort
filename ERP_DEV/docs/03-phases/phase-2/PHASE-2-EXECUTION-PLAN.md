# Phase 2 Execution Plan: build order for all sub-phases

- Status: **Approved by Ashish on 2026-11-30 (docs only).** No code yet. Execution starts later, when Ashish says so, with Wave 0, unit **2.6a-L0**.
- Inputs: approved plans 2.0 … 2.11 (incl. 2.6a, 2.7a, 2.11 approved 2026-11-30, D-343), [ADR-004](../../02-architecture/adr/ADR-004-data-and-platform.md) Accepted, libraries approved (D-344).
- Audience: developers starting implementation, and Ashish, who approves the order.
- This plan sets **order and gates only**. Each unit's scope, design, tests and definition of done are in its own sub-plan. No new scope is added here.

## 1. How to read this plan

- **Unit** = one row in a sub-plan's unit table (for example `2.3-M2`). One unit = one `feature/<unit>-<slug>` branch from `develop`, the Rule 3 loop (tests first where logic matters → thin slices → verify → docs → logs → ask to commit).
- **Wave** = a group of units that can start once the previous wave's **exit gate** is met. Inside a wave, the order of the list is the recommended order; units on different lines with no arrow between them may run in parallel if two developers are free.
- **Client gate** = a client answer or credential the unit needs. Until it arrives the unit is built against a **mock adapter or placeholder config** (Rule 2) and finished later; it never blocks the next wave unless marked **BLOCKING**.
- Changes from the original plans that apply everywhere:
  - **D-232:** reservation, room, stays and housekeeping live in **one `pms-service`** (modules kept apart in code). Where a plan says reservation-service or room-service, read the matching pms-service module.
  - **D-212:** Kafka from the start; the first ADR unit sets topics, outbox relay and DLQ once for every service.
  - **D-166 / D-342:** identity is **Auth0** with **WhatsApp OTP** + Google. 2.2 RBAC is built on Auth0 RBAC (where 2.2 says Keycloak mappers, read Auth0 Actions).

## 2. Waves at a glance

```
 W0 Quick fixes on today's build ──► W1 Foundation (hosting, CI, Auth0, RBAC, ADRs)
        ──► W2 Rooms + reservations core (pms-service)
        ──► W3 Front office, housekeeping, billing
        ──► W4 Online booking, CRM, leads, OTA (mock)
        ──► W5 Membership, loyalty, RFID
        ──► W6 Maintenance, facilities, spa
        ──► W7 Reports, admin, CMS, support tooling
        ──► W8 Hardening, UAT, migration, go-live
 Parallel tracks: client credentials → real adapters (B6/B7, B12/B13, M4) · RFID hardware (L1 spike → L9/L10)
 Phase 3 Restaurant: built by the second developer; we review, test and later integrate
```

## 3. The waves

### Wave 0: quick fixes on the current build (start now)
Small, safe units that fix live problems without waiting for Auth0.

| Order | Unit | Why now | Client gate |
|---|---|---|---|
| 1 | **2.6a-L0** Inquiry intake (portal inquiries, consent, honeypot, rate limit, reference, acknowledgement) | Urgent: R-017 (website enquiries fail today, real leads are lost) | Q-024 SMTP (Mailpit in dev) |
| 2 | **2.7a-M0** Baseline live test of Phase 1 membership (D-202) | Proof before changing anything | — |
| 3 | **2.7a-M1** Server-side payment-method allow-list + consent capture | Closes two Phase 1 weak spots | Q-142 consent text (placeholder marked) |
| ∥ | **2.10-N1** ADR: hosting, backups, monitoring, CI/CD | Needed by every later deploy | Q-125 server (BLOCKING for production only; staging uses the existing VPS) |

**Exit gate W0:** L0 live on staging; M0 results recorded; N1 ADR accepted.

### Wave 1: foundation
Nothing domain-specific is built until identity, RBAC, event transport and deployment are in place.

| Order | Units | Notes | Client gate |
|---|---|---|---|
| 1 | **2.10-N2 → N3 → N4** containers, staging VPS hardening, CI/CD | Retires ngrok; every later unit deploys to staging | Q-125 |
| 2 | **2.0-I1 → I2, I3 → I4, I5, I6 → I7** Auth0 tenant, token switch, RBAC + Actions, access-service on Management API, staff web, guests + Google | I1 includes the **WhatsApp OTP spike** (Q-199): custom phone provider Action → WhatsApp Cloud API | Q-090 Auth0 owner/plan; WhatsApp (client checklist Part 2) — **BLOCKING for I8 cutover only** |
| 3 | **2.7a-M2** member sign-in: WhatsApp OTP + Google | Right after I6 | same as above |
| 4 | **2.0-I8 → I9** migration + cutover, remove Keycloak; security pack + Playwright | Cutover only after WhatsApp sender is verified, else stay on staging | Q-096 |
| 5 | **2.2-R1 → R2 → R3 → R4 → R5** RBAC ADR, `erp-security`, departments, permission catalogue + `/me`, system roles | On Auth0 RBAC. *2026-12-15:* nine roles approved by Ashish ([ADR-007](../../02-architecture/adr/ADR-007-rbac-model.md), D-415); R5 creates only SALES_ADMIN and MEMBERSHIP, every other role is created with its first module (D-417) | Q-050, Q-051, Q-053 (placeholders from 2.2 §5; now ADR-007 §5) |
| 6 | **Platform ADR pack:** 2.1-A1 (pms-service, Kafka topics/relay/DLQ), 2.3-M1, 2.5-B1 | One ADR session, three records | — |
| ∥ | **2.10-N5, N6** backups + monitoring; **2.11-R1 → R2, R3** VPN, structured logging | Ops base before real data | Q-127 |
| ∥ | **2.7-L1** loyalty ADR + **RFID hardware spike** | Starts early: hardware lead time | Q-103, Q-165 reader purchase |

**Exit gate W1:** staff and members sign in on Auth0 in staging (WhatsApp OTP or the documented fallback, Q-200); Keycloak removed or scheduled; RBAC R5 done; Kafka running in staging; CI green with deploys; backups restore-tested once.

### Wave 2: rooms and reservations core (pms-service)

| Order | Units | Client gate |
|---|---|---|
| 1 | **2.3-M2** room master → **2.3-M3** status engine (tests first) | Q-058 room list, Q-063 room mix (dev seed until then) |
| 2 | **2.1-A2** reservations module skeleton → **A3** rate plans/calendar → **A4** inventory + availability (tests first, concurrency) | Q-047 rates, Q-049 allotment |
| 3 | **2.3-M4** blocks + stock saga (now one transaction inside pms-service) · **M5** room board · **M6** daily job/DND · **M7** internal APIs + reports | Q-059…Q-061 |
| 4 | **2.1-A5** reservations create/modify/cancel + calendar UI | Q-077 cancellation tiers |
| ∥ | **2.2-R6** Staff & Access UI → **R7** approval policies | Q-052 thresholds |

**Exit gate W2:** a reservation can be made for a real room type, availability never oversells under the concurrency tests, the room board shows live status.

### Wave 3: front office, housekeeping and billing

| Order | Units | Client gate |
|---|---|---|
| 1 | **2.4-F1** stay statuses + business date + `FolioPort` stub | Q-065 times |
| 2 | **2.5-B2** folio + charges + tax engine (tests first) → **B3** payments, cash, cashier shifts | **Q-073 GST rates from the CA** (placeholder rates in dev; **BLOCKING for go-live**) |
| 3 | **2.4-F2** registration + ID capture → **F3** room assignment (tests first) → **F4** check-in → **F5, F6, F7** → **F8** night audit | Q-067, Q-068, Q-069 |
| 4 | **2.4-H1 → H2 → H3, H4** housekeeping tasks, board, minibar/lost & found, reports | Q-070 |
| 5 | **2.5-B4** gateway (mock) · **B5** terminal (mock) → **B6** invoices → **B7** refunds → **B8** company accounts/AR → **B9** reconciliation → **B10** finance reports | Q-076, Q-078, Q-080, Q-081 |
| 6 | **2.6-W5** minimal notification-service (email; WhatsApp adapter from 2.0 reused for OTP only) | Q-085 |

**Exit gate W3:** full desk cycle in staging: walk-in → check-in → charges → check-out with invoice and payment (mocks) → night audit.

### Wave 4: online booking, CRM, leads and OTA

| Order | Units | Client gate |
|---|---|---|
| 1 | **2.6-W1 → W2 → W3 → W4**, **W6** booking engine | Q-082, **Q-083 policy texts (BLOCKING for production booking)** |
| 2 | **2.6-C1 → C2 → C3 → C4 → C5, C6** guest CRM | Q-087, Q-088 |
| 3 | **2.6a-L1 → L2 → L3 → L4 → L5** lead management | Q-146…Q-151 (defaults set) |
| 4 | **2.1-B1 → B2, B3 → B4, B5** channel-service on the **mock** channel manager | Q-045, Q-046 |
| ∥ | **2.1-B6 → B7** real channel manager + pilot | **Q-041…Q-044 channel manager + OTA listings** (parallel track) |

**Exit gate W4:** a guest books and pays an advance on the website (Razorpay mock/sandbox), staff see it in Guest 360; a mock OTA booking flows in and inventory flows out.

### Wave 5: membership, loyalty and RFID

| Order | Units | Client gate |
|---|---|---|
| 1 | **2.5-B11** membership fee into billing → **2.7-L2** membership move + lifecycle | Q-030 fee, Q-097 validity, Q-106 renewal |
| 2 | **2.7a-M3** sale flow on billing → **M5** fallback + cancel/refund → **M6** data migration + E2E | Q-144 |
| 3 | **2.7-L3** booklet → **L4** redemption (tests first) → **L5** stay vouchers → **L6** member area | Q-098 voucher rules |
| 4 | **2.7-L7** points engine (ships off) · **L8** RFID backend · **L11** facility verify · **L12** reports | Q-101 points |
| ∥ | **2.7-L9** firmware → **L10** cards + commissioning | Q-103 artwork, Q-167 devices |

**Exit gate W5:** a Gold Membership is sold, paid (mock or real), activated, the member signs in with WhatsApp OTP and redeems a voucher; RFID verify works on the test terminal.

### Wave 6: maintenance, facilities and spa

| Order | Units | Client gate |
|---|---|---|
| 1 | **2.8-O1 → O2 → O3** ticket core, assignment, escalation | Q-107, Q-108 |
| 2 | **O4** room/facility impact · **O5** vendors · **O6** preventive maintenance · **O7** guest requests | Q-109, Q-110, Q-111 |
| 3 | **O8 → O9** facilities + slots · **O10** spa · **O11** reports | Q-112, Q-114 |

**Exit gate W6:** a housekeeper reports an issue, the room is blocked, the ticket is fixed within SLA and the room returns to sale; a spa booking posts to the folio.

### Wave 7: reports, admin, CMS and support tooling

| Order | Units | Client gate |
|---|---|---|
| 1 | **2.9-P1 → P2 → P3, P4 → P5, P6 → P7** reporting | Q-117, Q-118, Q-119 |
| 2 | **2.9-P8** audit, health, flags, config panel | — |
| 3 | **2.9-P9 → P10, P11** CMS + website integration | Q-120, Q-121, Q-122 |
| 4 | **2.11-R4, R5** tracing, GlitchTip → **R6** support console → **R7** hotfix lane → **R8** masked views + break-glass → **R9** access report | Q-174, Q-177 |

**Exit gate W7:** owner and GM dashboards show real staging data; website content comes from the CMS; support console works over the VPN.

### Wave 8: hardening, UAT, migration and go-live

| Order | Units | Client gate |
|---|---|---|
| 1 | **2.2-R8** RBAC security pack · **2.10-N7** security pass · **N8** E2E + performance smoke | Q-135 |
| 2 | **2.10-N9** UAT kit → client UAT | Q-129 UAT people |
| 3 | **2.10-N10** data migration rehearsal | Q-089, Q-130 data files |
| 4 | **2.10-N11** documentation + training · **N12** go-live runbook, cutover, hypercare | Q-131 go-live date, Q-132, Q-133 |

**Go-live needs (BLOCKING):** production server (Q-125), CA-confirmed GST (Q-073), policy texts (Q-083), Razorpay live keys (Q-074), WhatsApp sender verified (D-342), room list and rates (Q-058, Q-047), UAT sign-off.

### Phase 3 Restaurant: built by the second developer, reviewed and integrated by us (D-345)
We do **not** build Phase 3. The second developer builds it. Our work is:
1. **Review** his branches/PRs against the [Phase 3 plan](../phase-3/PHASE-3-RESTAURANT-PLAN.md), ADR-001/ADR-004 and the engineering rules: correct scope, money in paise, billing owned by billing-service (D-328), Kafka events (D-329), RBAC permissions, tests present.
2. **Check that it works:** build it, run its tests, run it locally/staging and walk the main flows (order → kitchen → bill → room charge).
3. **Report** findings to Ashish (what is correct, what is wrong, what is missing). We do not change his code without Ashish's OK.
4. **Integrate** only after his work passes review and our Phase 2 pieces it needs exist: Auth0 + RBAC (W1), folio/billing (W3), guest/stay lookup (W3), loyalty redemption (W5). Integration is planned as its own unit when we get there.

Reviews can happen any time his work is ready; they do not move the Phase 2 waves. Client confirmation of ERP-11 (questionnaire 1.1) is still needed before it goes live.

## 4. Parallel tracks (outside the waves)

| Track | Steps | Lands in |
|---|---|---|
| Client paperwork | Send the three client documents now → registrations by the team guide → keys handed to Ashish | everything below |
| WhatsApp OTP | Meta verification + template (client checklist Part 2) | 2.0-I8 cutover, 2.7a-M2 |
| Payments | Razorpay activation → 2.5-B12; Pine Labs docs → 2.5-B13 → 2.7a-M4 | W3–W5 |
| OTA | Booking.com + MakeMyTrip listings → channel manager → 2.1-B6 → B7 | W4 or later |
| RFID hardware | 2.7-L1 spike (W1) → reader + cards bought → L9 → L10 | W5 |

## 5. Rules that apply to every unit
- Branch `feature/<unit>-<slug>` from `develop`; never commit to `main`/`develop` directly; ask before every commit; push only when Ashish says so.
- Tests first for availability, pricing/tax, folio, refunds, loyalty, RBAC, RFID.
- A unit is done only when: tests, lint, type-check, build pass; it runs on staging; module docs, API docs, traceability, DEVLOG and STATE are updated.
- No real credentials in the repo; adapters stay on mocks until the keys arrive.
- **When a unit needs a key, token, secret or API endpoint from Ashish:** stop and tell him (1) exactly which value, (2) where to get it (the registration-team guide section), and (3) the exact file and variable name to put it in: backend → `ERP_DEV/.env` (git-ignored; the name is first added to `ERP_DEV/.env.example` with an empty value), staff web → `ERP_DEV/web/.env`, website → `landing-page/.env`, staging/production → the server's env/secret store (2.10-N2). The value is never pasted into chat, docs or code.
- If a unit uncovers a scope change, stop and raise a Change Request.

## 6. First steps after approval
1. Create `feature/2.6a-L0-inquiry-intake` from `develop`.
2. Re-read 2.6a §L0, write failing tests for intake (consent, honeypot, rate limit, duplicate, reference counter).
3. Build, verify on staging, present for commit.
4. In parallel: send the three client documents (credentials checklist, requirements questions) to the client; the team starts registrations (WhatsApp first).
