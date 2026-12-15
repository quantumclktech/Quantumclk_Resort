# Change Requests

Items outside the signed SOW. Each one needs the client's approval before it is treated as contracted scope (SOW: changes to roles, screens or workflows may be treated as Change Requests). Append-only.

## CR-001 — Sales Executive role and lead pipeline in the staff ERP
- Raised: 2026-11-15 · Status: **Proposed. Needs client confirmation** (Q-027)
- What: a `SALES_EXECUTIVE` staff role, the lead queue and claim, and (later) follow-ups and SLA, as described in the Phase 1 Blueprint §10.
- Why: the Blueprint makes it the core of Phase 1, and Ashish adopted it on 2026-11-15.
- SOW reference: §22 lists the roles Super Admin, Resort Manager, Reception, Membership, Accounts, Housekeeping, Dining, Spa/Facilities, HR and Marketing, with **no sales role**. §4 ERP-01 includes "Inquiry and contact forms" and "Gallery and enquiry management", which partly covers inquiry handling.
- Client context (SRS §10): the client's org chart has *Reservation Desk Associates* (Front Office) and *Marketing Executives*. The new role probably maps to one of these (Q-027).
- Impact: one more role and its screens. No effect on core modules. Effort is already in the Phase 1 plan.

## CR-002 — Staff roles beyond SOW §22 (RBAC splits)
- Raised: 2026-11-27 · Status: **Proposed. Needs client confirmation** (Q-050)
- What: extra realm roles that split SOW §22 roles: `OWNER` (read-only split of Super Admin), `RESERVATIONS_MANAGER` (split of Reception: rates, inventory, OTA), `HOUSEKEEPER` (split of Housekeeping: own tasks only), `MAINTENANCE` (SOW §18 maintenance work), `DINING_MANAGER` / `DINING_STAFF` (split of Dining, only if ERP-11 is enabled).
- Why: least privilege and separation of duties (e.g. the owner sees everything but cannot take payments; a housekeeper sees only their own rooms). See `03-phases/phase-2/2.2-rbac-PLAN.md` §3, D-147.
- SOW reference: §22 role table and permission controls; §18 maintenance; §19 housekeeping.
- Impact: more roles and permission tests; no new screens beyond the modules themselves. A role is only created when its module is built.

### CR-002 note — 2026-12-15
- Internally approved by Ashish for the target design (D-415, ADR-007): `OWNER`, `RESERVATIONS_MANAGER`, `HOUSEKEEPER`, `MAINTENANCE`. `DINING_MANAGER` / `DINING_STAFF` are not covered (ERP-11 add-on). **Client approval still pending (Q-050)**; status above unchanged. If the client rejects a split, its permissions fold back into the SOW role it came from (ADR-007, Consequences).

### CR-001 note — 2026-11-30
- Adds role **`SALES_ADMIN`** (sales oversight: Sales Performance, lead reassign, fallback membership verification, creates Sales Executives only), split from `ADMIN`, which becomes the SOW §22 Super Admin only (D-221, `03-phases/phase-2/2.2-rbac-PLAN.md` §12). Still needs client confirmation with the rest of CR-001 (Q-027).

## CR-003 — Tally-ready accounting export
- Raised: 2026-11-30 · Status: **Proposed. Needs client confirmation** (Q-162)
- What: an export of invoices, receipts, credit notes and payments as Tally-importable vouchers (ledger mapping set up by the resort's accountant).
- Why: the resort's accountant most likely keeps the books in Tally; today the ERP gives Excel/CSV only (C-10).
- SOW reference: exclusions list "external accounting-software integration"; ERP-07 / ERP-08 reports and exports.
- Impact: one export format + a ledger-mapping settings screen + tests against a sample Tally import; no live connection to Tally. See `03-phases/phase-2/2.5-billing-payments-folio-PLAN.md` §13 (D-262).

## CR-004 — Restaurant POS depth for ERP-11 (Phase 3)
- Raised: 2026-11-30 · Status: **Proposed. Needs client confirmation** of the ERP-11 add-on and this depth
- What: six outlet cost centres, floor plan and table operations, captain POS with rounds and approvals, KOT numbering + printing, split bills, counter shifts and day-end, all-in-one room QR portal (7 tiles), meal-plan/voucher redemption at outlets, restaurant staffing.
- Why: client SRS §3.1 and §9 ask for a full multi-outlet dining POS; teammate's proposal v1.0. Plan: `docs/03-phases/phase-3/PHASE-3-RESTAURANT-PLAN.md`.
- SOW reference: ERP-11 (optional add-on) lists menu/QR, room-service and dine-in ordering, tracking, kitchen dashboard, availability, guest/room association, admin panel. §18: "Any full standalone POS … beyond the approved requirements shall be treated as additional scope".
- Impact: about 64–82 developer-days (Phase 3 without 3.I); hardware by the client.

## CR-005 — Restaurant inventory (Phase 3 stage 3.I)
- Raised: 2026-11-30 · Status: **Proposed. Needs client confirmation** (Q-189)
- What: raw materials, units, stores (Pure Veg store, bar in ml), purchases and receipts, versioned recipes with automatic deduction, wastage, transfers, counts, approved adjustments, low-stock alerts, variance reports.
- Why: teammate's proposal §9.8; Ashish chose to include it gated by a CR (D-331). Not in the SOW or the client SRS.
- SOW reference: none for restaurant stock; §30 exclusions do not forbid it.
- Impact: 10–12 developer-days + client data (recipes, opening stock).

## CR-006 — WhatsApp Business Platform used for sign-in OTPs
- Raised: 2026-11-30 · Status: **Decided by Ashish (D-342). Client to confirm the WhatsApp cost** (Q-202)
- What: one-time codes for member, guest and non-TOTP staff sign-in are sent over WhatsApp (Meta WhatsApp Business Platform) instead of email. Needs a Meta business portfolio, a verified business, a dedicated sender number and an approved authentication template.
- Why: Ashish's instruction ("we are using whatsapp for sending the otps not email").
- SOW reference: WhatsApp is the optional add-on **ERP-12** (Marketing/WhatsApp Automation). Using it for OTP makes part of it required for the core sign-in (§25.2 secure login).
- Impact: Meta message charges paid by the resort; Meta verification lead time before go-live; 2.0 and 2.7a plans changed; marketing/lead WhatsApp messages stay under ERP-12 and need separate confirmation.
