# Golden Hills Resort ERP — Documentation

**Phase 1: Guest Acquisition, Identity & Sales Lead Operations.** Built so far: employee identity and accounts (Auth0 since 2.0; Keycloak removed in 2.0-I8a),
Loyalty Membership registration and verification, the member website sign-in, and Sales Admin lead and membership performance.

Start here:
1. [00-onboarding/DAY-ONE.md](00-onboarding/DAY-ONE.md): get the repo running locally
2. [02-architecture/ARCHITECTURE.md](02-architecture/ARCHITECTURE.md): services, data ownership, layout
3. [02-architecture/api.md](02-architecture/api.md): API contracts
4. [02-architecture/identity/AUTHENTICATION.md](02-architecture/identity/AUTHENTICATION.md): staff sign-in on Auth0: onboarding, roles, MFA, step-up, sign-out, account changes
5. [02-architecture/identity/MEMBER-LOGIN.md](02-architecture/identity/MEMBER-LOGIN.md): member website sign-in (WhatsApp code or Google)
   - [02-architecture/identity/AUTH0-SETUP.md](02-architecture/identity/AUTH0-SETUP.md): the Auth0 tenant from zero, `.env` names, test users
6. [04-modules/membership.md](04-modules/membership.md): Loyalty Membership
7. [04-modules/leads.md](04-modules/leads.md): website inquiries and leads (2.6a)
8. [04-modules/rooms.md](04-modules/rooms.md): rooms, room status, blocks, the room board (2.3)
9. [04-modules/housekeeping.md](04-modules/housekeeping.md): housekeeping roles, inspection queue, phone view (2.3-M5)
10. [06-user-guides/user-guide.md](06-user-guides/user-guide.md): User Guide for resort staff (draft; room board and housekeeping so far)

| Folder | Contents |
|---|---|
| `00-onboarding/` | DAY-ONE guide, GLOSSARY |
| `01-requirements/` | REQUIREMENTS, TRACEABILITY, CHANGE_REQUESTS |
| `02-architecture/` | ARCHITECTURE, api.md (contracts), `identity/` (AUTHENTICATION, MEMBER-LOGIN, AUTH0-SETUP, SECURITY-TESTS; tool reference: `infra/auth0/README.md`), `adr/` |
| `04-modules/` | Module behaviour (membership, leads, rooms, housekeeping) |
| `06-user-guides/` | Client-facing guides (User Guide draft) |

Dev repository only (not part of production releases): `01-requirements/source-extracts/` (text extracts of client documents),
`03-phases/` (phase and increment plans and reports) and `logs/` (STATE, DEVLOG, DECISIONS, OPEN_QUESTIONS, RISKS, RESOURCES_LOG, **LESSONS**: mistakes made and the rules that prevent them; read it before decisions).
Decision numbers such as D-131 refer to `logs/DECISIONS.md` there.
