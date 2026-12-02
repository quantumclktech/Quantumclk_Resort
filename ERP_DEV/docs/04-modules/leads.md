# Module: Inquiries and leads (SOW ERP-01 inquiry forms, ERP-04 Guest Management / CRM)

Status: **2.6a-L0 Inquiry intake built** (2026-11-30). Next: L1 queue + claim (after Auth0, Wave 1). Plan: [2.6a](../03-phases/phase-2/2.6a-lead-management-PLAN.md). API: [api.md §2.1](../02-architecture/api.md). Service: [lead-service](../../services/lead-service/README.md).

## What it does (L0)

1. A guest fills a form on the website: **Plan your stay** (`/plan-ahead`), the **booking card** on each room page, or **Reserve your membership** (`/membership`). They tick the consent line.
2. The browser posts to `/api/v1/portal/inquiries`. Caddy → gateway (per-visitor limit) → lead-service.
3. lead-service checks the fields for the inquiry type, then either:
   - creates a **NEW** lead with the next reference `GHR-L-000123`, or
   - if the same guest sent one in the last 24 hours that is still open, adds this one to that lead's timeline and answers with the same reference.
4. The website shows the reference. After the save, the guest gets a "we received your inquiry" email.
5. A signed-in guest sees their own inquiries (`GET …/inquiries/me`).
6. Sales Admin sees the leads in **Employees → Sales Performance** (existing screen). The claim queue for executives comes in L1.

## Rules and why they exist

| Rule | Why | Source |
|---|---|---|
| Four inquiry types (STAY, GROUP_EVENT, MEMBERSHIP, GENERAL) with their own required fields | Not every question has dates; the old table forced dates and a room on everything | D-207 |
| Check-in "not in the past" uses the resort's date (Asia/Kolkata) | The server may run in UTC; at 2 a.m. IST the server's "today" is still yesterday | 2.6a §8 |
| References `GHR-L-000001…` from one counter row, taken in the same transaction as the insert | No gaps (a failed save gives the number back) and no duplicates under parallel submissions | Same pattern as membership numbers (D-117) |
| Same email (any case) or same last 10 phone digits with an open lead within 24 h → joins that lead | One guest = one lead; double clicks and "did it send?" retries don't flood the queue. Last 10 digits so `+91 98450 11223` and `9845011223` match | D-208 |
| The reply contains only the reference and what was just typed, never the stored lead | Otherwise anyone who knows someone's email could read their inquiry | D-348 note, 2026-11-30 |
| A repeat submission never links an older anonymous lead to the signed-in account | Same reason: knowing an email must not give access to someone's lead | 2026-11-30 |
| Consent is required and stored with the notice version | DPDP: we must be able to show what the guest agreed to. The text is a placeholder (Q-203) | 2.6a §1 #11 |
| Hidden honeypot field `website`: filled → "201" but nothing stored | Cheap bot filter without a captcha (Q-147 open) | D-208 |
| Max 5 inquiries per visitor IP per 10 minutes at the gateway; if Redis is down the form is refused (503) | A public form is a spam target; failing open would let a bot flood the sales queue | D-208 |
| The visitor IP is read from `X-Forwarded-For` at `TRUSTED_PROXY_HOPS` from the right (2 = tunnel → Caddy) | The TCP peer is always the proxy; the entry our own proxy appended can't be faked by the client | 2026-11-30 |
| The acknowledgement email is sent after commit, on its own thread; failure is logged and `ack_sent_at` stays empty | A slow or broken mail server must never lose or delay an inquiry. Mail health is not part of `/actuator/health` for the same reason | 2.6a §3.1 |
| Dev sample leads are marked `is_sample` | So fake numbers are never mistaken for real ones (KPI exclusion comes in L1/L5) | D-211 |

## Data (`lead_db`, V2)

`lead` (+ `type`, `source`, `event_type`, `guest_account_id`, `is_sample`, `version`, `ack_sent_at`, generated `phone_digits`; dates/room/guests nullable with CHECKs per type) · `lead_counter` · `lead_consent` · `lead_activity` (L0 writes `DUPLICATE_SUBMISSION`).

## Not built yet (later units)

Queue and claim, employee ids instead of usernames, outbox events (L1); pipeline + timeline UI (L2); badge, escalation, WhatsApp behind a flag (L3); reassign, conversion to booking (L4); anonymisation, retention (L5). Retry of failed acknowledgement emails is not built (`ack_sent_at IS NULL` finds them).
