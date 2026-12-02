# ADR-006: Auth0 is the identity provider for staff and guests (supersedes ADR-002)

- Status: **Proposed** (2026-12-02, unit 2.0-I1). Records decisions already taken by Ashish (D-166…D-169, D-190, D-342, D-361, D-362) plus the I1 spike results; becomes Accepted on his review.
- Supersedes: [ADR-002](ADR-002-keycloak-employee-identity.md) (Keycloak). Keycloak stays in use until the cutover in 2.0-I8 and is then removed.
- Plan: [2.0 identity plan](../../03-phases/phase-2/2.0-identity-auth0-PLAN.md). Config: [`infra/auth0/`](../../../infra/auth0/README.md).
- Audience: developers building 2.0-I2…I9; Ashish.

## Context

Phase 1 runs two Keycloak realms (`gh-staff`, `gh-guests`) with a custom Keycloak extension for the member welcome link. On 2026-11-28 Ashish chose a hosted provider instead (D-166): less to operate and patch, built-in MFA, attack protection and social login. On 2026-11-30 member and guest sign-in became **WhatsApp OTP + Google** (D-342). The Phase 1 Blueprint asked for "Keycloak using OAuth2/OIDC"; the product changes, the protocol does not, and the SOW only asks for secure role-based authentication.

## Decision

1. **Auth0 replaces Keycloak** for staff (ERP) and guests/members (website), by direct replacement, with no provider-neutral layer (D-166, D-168).
2. **One tenant per environment** (dev, staging, prod) (D-169). Development starts on a **free/trial tenant** `goldenhills-dev.us.auth0.com` (D-361); the paid tenant is built from the same files.
3. **Configuration as code**: everything in the tenant comes from [`infra/auth0/tenant/tenant.yaml`](../../../infra/auth0/tenant/tenant.yaml), applied with the Auth0 Deploy CLI 9.3.0 (D-362). Nothing is configured by hand in the dashboard; values that differ per tenant are keywords filled from `ERP_DEV/.env`. The CLI signs in as the machine-to-machine app `deploy-cli`, which the files never touch.
4. **Shape** (2.0 plan §2): APIs `erp-api` (RBAC, permissions in the access token) and `guest-api`; single-page apps `erp-web` and `guest-web` (code + PKCE, rotating refresh tokens, tokens in memory for staff); database connection `staff-db` without self sign-up; guests and members on a passwordless phone connection delivered on WhatsApp, plus Google for the website only (D-167).
5. **Token lifetimes keep today's behaviour**: access tokens 5 minutes; staff refresh 30 minutes idle and 10 hours max (Keycloak `gh-staff`); members 30 days (Keycloak `gh-guests`, D-127).
6. **MFA** (D-190): TOTP for ADMIN and MANAGER, phone OTP (WhatsApp) for other staff, enforced per role by a post-login Action (I3); "remember this device" 7 days.
7. **Attack protection on**: brute force, suspicious-IP throttling, breached-password detection.

## Evidence: 2.0-I1 spike on the dev tenant (2026-12-02)

Checked against the live tenant through the Management API; every test object was removed again.

| Question (2.0 §2A, Q-199) | Result |
|---|---|
| Actions available? | Yes: `post-login`, `custom-phone-provider`, `send-phone-message`, `password-hash-migration`, `pre-user-registration`, `post-change-password` and more |
| WhatsApp OTP delivery possible? | **Yes, in principle.** A stub Action on `custom-phone-provider` (Node 22) was created, built and deployed; a tenant phone provider `custom` was created on it and accepted a test send (202). The real Action posts to the WhatsApp Cloud API (needs the client's WhatsApp sender, Q-202) |
| Passwordless phone connection? | Needs a tenant phone provider first ("No phone provider configured"), i.e. exactly the custom provider above. Built in 2.0-I6 |
| TOTP factor | Enabled and disabled without error; now on |
| Legacy MFA phone provider | Retired by Auth0 ("deprecated feature"); the tenant phone provider is used for both login OTP and the MFA phone factor |
| Remember device 7 days | Supported: MFA session inactivity timeout 604800 s |
| Password-hash import (for I8) | The `password-hash-migration` trigger exists, so existing Keycloak passwords may be moved without a reset (to be proven in I8) |
| Password rules | **Gap on this plan:** only minimum length and the strength policy. Password history, dictionary and "no personal info" return `feature_not_entitled: password-advanced-options`. Keycloak has history (3) and not-username/email today |
| Phone code | 6 digits, valid 5 minutes (defaults) |

Not tested yet: per-role MFA from the Action (I3), invite-ticket lifetime and `result_url` (I4), the custom domain (I7). The tenant is on a trial or free plan, so some features may change when the trial ends; the same checks are repeated on the paid tenant.

## Consequences

- No identity server of our own to run or patch; the Keycloak extension and two realm files go away after I8.
- Vendor lock-in (R-AUTH0-1), cost and plan limits (R-AUTH0-2, Q-090) and identity data outside India (R-AUTH0-4, Q-094) are accepted risks. **New input for Q-090:** the production plan should include `password-advanced-options`, or Ashish accepts the gap (history and personal-info rules missing; breached-password detection on).
- Tests that call Auth0 need internet; unit and integration tests use local signing keys and WireMock instead (R-AUTH0-5).
- A trial tenant can expire: because every setting is in the repo, a new tenant is one `npm run deploy` away.
