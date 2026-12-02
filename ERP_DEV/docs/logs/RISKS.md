# Risks (append-only)

| ID | Risk | Likelihood / impact | Mitigation | Owner |
|---|---|---|---|---|
| R-001 | Microservices + Kafka + Keycloak add setup work before the first feature | High / Medium | One compose file; DAY-ONE guide checked from a clean clone; increment 1 is foundation only | Dev |
| R-002 | Spring Boot 3.2.5 / Keycloak 24 get no security fixes | High / High | Q-020 upgrade recommendation | Ashish |
| R-003 | Guest identity design (Q-003) undecided; landing-page contract forces a compromise | High / Medium | Increment 2 blocked until decided; staff side goes first | Ashish |
| R-004 | A deactivated employee keeps access for at most 5 min (issued JWT) | Certain / Low | 5-min access tokens; sessions revoked at once | Accepted |
| R-005 | Keycloak `manage-users` can assign any realm role, including ADMIN | Low / High | Role allow-list + permission check + audit in access-service; FGAP v2 after an upgrade | Dev |
| R-006 | No SMTP provider yet means no onboarding outside dev | Medium / High | Q-024 early; Mailpit for dev | Ashish |
| R-007 | Sales role not in SOW (CR-001) may be disputed | Medium / Medium | CR-001 raised; client approval requested | Ashish |
| R-008 | Fresh start goes against Blueprint §18 "preserve the current ERP" | Certain / Low | ADR-003; full archive branch + tag | Ashish |
| R-009 | Resource folder moved; rule path stale | Certain / Low | Q-001 | Ashish |
| R-010 | Landing page build only checked in CI, not locally (node_modules symlink) | Medium / Low | First CI run on the branch confirms it | Dev |
| R-009 (update) | Closed on 2026-11-15: rule path updated (Q-001) | — | — | — |
| R-011 | Gateway rate limiter fails open if Redis is unreachable | Low / Medium | Health alert on Redis in the ops increment; services still check tokens | Dev |
| R-010 (update) | Closed 2026-11-15: landing-page build passes on a clean `npm ci` install (fresh-clone test) | — | — | — |
| R-002 (update) | Closed 2026-11-15: stack upgraded to supported releases (D-115) | — | — | — |
| R-AUTH0-1 | (2026-11-28, 2.0 plan) Auth0 vendor lock-in: direct replacement without a neutral layer (D-168) | Medium | Config-as-code; standard OIDC tokens in services; Auth0 code limited to admin clients and SPA auth files | Dev |
| R-AUTH0-2 | (2026-11-28, 2.0 plan) Auth0 cost/plan limits not budgeted in the SOW (Q-090) | Medium | Approval before I1; check user count vs plan at each gate | Dev |
| R-AUTH0-3 | (2026-11-28, 2.0 plan) One-shot cutover from Keycloak (D-168) | Medium | Staging rehearsal, backups, rollback window (2.0 plan §7) | Dev |
| R-AUTH0-4 | (2026-11-28, 2.0 plan) Identity data held outside India (Q-094) | Low/Medium | Region choice; privacy notice updated before production | Dev |
| R-AUTH0-5 | (2026-11-28, 2.0 plan) Dev and contract tests need internet; Keycloak Testcontainers tests replaced | Low | Local JWKS + WireMock for the default build | Dev |
| R-012 | (2026-11-28, 2.10 plan) Production still on a laptop via ngrok until the VPS work (N1–N3) is done: outage, data loss and security risk | High / High | Start 2.10-N1…N6 early in the execution plan; backups before anything else | Ashish |
| R-013 | (2026-11-28, 2.10 plan) VPS size unknown; ~13 services + data stores need ~32 GB RAM | Medium / High | Q-125; k6 sizing test (N8) | Ashish |
| R-014 | (2026-11-28, 2.0 §2A) Email OTP for Sales Executives is weaker than an authenticator app: a hacked mailbox gives both factors | Low / Medium | Work email only once the resort domain exists; Sales Executives have no admin or payment-verify rights; step-up only for TOTP roles; switch them to TOTP by config (D-190) | Ashish |
| R-015 | (2026-11-28, 2.7a) Payment provider down at the desk blocks membership sales | Medium / Medium | Fallback manual record with Manager check (D-199), "provider down" banner, reconciliation | Ashish |
| R-016 | (2026-11-30, 2.6a) WhatsApp approval/templates delayed or ERP-12 declined | Medium / Low | Email fallback; badge always on | Ashish |
| R-017 | (2026-11-30, 2.6a) Website inquiries fail today (no intake endpoint in lead-service), so real leads are lost until 2.6a-L0 ships | High / High | Build L0 first; site shows the desk number on error | Ashish |
| R-018 | (2026-11-30, 2.1) Channel-manager choice, credentials and OTA connectivity switch take weeks on the client side, delaying OTA go-live | High / High | Ask now (Q-041 + API docs); build A1–B5 on the mock | Ashish |
| R-019 | (2026-11-30, D-212) Kafka adds one more server to run on the single VPS (memory, upgrades, disk) | Medium / Medium | Single KRaft node, 7-day retention, outbox keeps events if it is down, monitoring + lag alerts (D-219) | Ashish |
| R-020 | (2026-11-30, D-221) Splitting ADMIN touches working Phase 1 code (lead-service, MeController, MembershipAdminController); a wrong mapping could lock out the Sales Admin or over-grant | Medium / High | Permission-based checks first, migration by explicit mapping (Q-154), generated permission tests (D-231), live check per role | Ashish |
| R-021 | (2026-11-30, D-232) pms-service becomes a large module; without discipline the modules get tangled, and the change reopens 3 approved plans (2.1, 2.3, 2.4) | Medium / Medium | Schema per module + ArchUnit module rules; notes added to 2.1/2.4/2.10; one skeleton unit; module APIs documented in the ADR | Ashish |
| R-022 | (2026-11-30, D-242) Aadhaar handling rules (Aadhaar Act / UIDAI offline-verification terms) are strict; wrong storage or no consent is a legal risk | Low / High | Store last 4 digits + hash only, consent recorded, no photo/address; the resort's lawyer checks the consent text (Q-142/Q-159) | Ashish |
| R-023 | (2026-11-30, 2.5 §13) GST/TDS rules interpreted wrongly in the design (advances, e-invoicing, number formats) | Medium / High | Everything is a dated setting or switch; CA sign-off before go-live (Q-073); GSTR-1 totals cross-checked in tests | Ashish |
| R-024 | (2026-11-30, D-274) Web NFC works only in Chrome on Android; iPhones can't read cards in the browser | Medium / Low | Android devices at facilities (Q-167); member no. and rotating QR as fallbacks | Ashish |
| R-025 | (2026-11-30, 2.11) A stolen/infected developer laptop becomes a door into production | Medium / High | Personal VPN keys, OTP on every tool, no permanent prod credentials, laptop rules, revoke within 1 h, monthly report (D-311, D-324) | Ashish |
| R-026 | (2026-11-30, 2.11) Personal data leaks into logs, traces or error reports | Medium / High | One scrubbing component with leak tests, PII off in SDKs, short retention, masked views (D-313) | Ashish |
| R-027 | (2026-11-30, Phase 3) Restaurant depends on many Phase 2 services; their delay delays it | Medium / High | §16.1 gate; 3.1–3.5 start against mocks | Ashish |
| R-028 | (2026-11-30, Phase 3) Kitchen Wi-Fi/internet failure during service | Medium / High | Site survey, failover, printer fallback, downtime pack + late entry | Client + Ashish |
| R-029 | (2026-11-30, Phase 3) Room-charge abuse from a room QR | Medium / Medium | Verification (D-333), credit limit, revocable tokens, audit | Ashish |
| R-030 | (2026-11-30, Phase 3) SOW §18 treats a full POS beyond approved requirements as extra scope; client may expect it in price | Medium / High | CR-004 states POS depth; commercial terms before build | Ashish |
| R-031 | (2026-11-30, Phase 3) Inventory accuracy depends on recipes and counts | High / Medium | Chef recipe sign-off, variance reports, start with high-value items (CR-005) | Client |
| R-032 | (2026-11-30, D-342) Sign-in depends on WhatsApp delivery: Meta verification delay, template rejection, number blocked, or a user without WhatsApp means no OTP. Also replaces R-014's email concern for Sales Executives (a stolen phone now gives both factors) | Medium / High | Start Meta verification first (client checklist Part 2); Google sign-in as second path; fallback decided in Q-200; delivery checked in the 2.0-I1 spike (Q-199); Sales Executives keep no admin/payment rights | Ashish |
| R-033 | (2026-12-02, 2.0-I1) The dev tenant is on a trial/free plan: features seen in the spike may change when the trial ends, and the paid plan may differ. | Medium | Every setting is in `infra/auth0`; repeat the spike checks on the paid tenant; note the trial end date shown in the Auth0 dashboard | Claude (config), Ashish (plan) |
