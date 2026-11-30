# Phase 3 — Restaurant ERP (Digital Dining, POS & Kitchen)

- Status: **Draft for Ashish's review (docs only).** No code. Build starts only after (a) Ashish approves this plan, (b) the client confirms the ERP-11 add-on and CR-004 (and CR-005 for inventory), and (c) the Phase 2 dependencies in §16.1 are live.
- Phase: **Phase 3 = Restaurant** (Ashish, 2026-11-30, D-326). In the SOW's numbering, Phase 3 is "Core Development". For this project, Phase 3 is the restaurant work that comes after the Phase 2 core.
- Decisions D-326 … D-341 · questions Q-178 … Q-198 · risks R-027 … R-031 · change requests CR-004, CR-005.
- Builds on: [2.0 Auth0](../phase-2/2.0-identity-auth0-PLAN.md), [2.2 RBAC](../phase-2/2.2-rbac-PLAN.md), [2.3/2.4 pms-service](../phase-2/2.4-frontoffice-housekeeping-PLAN.md), [2.5 billing-service](../phase-2/2.5-billing-payments-folio-PLAN.md), [2.7 loyalty](../phase-2/2.7-loyalty-rfid-PLAN.md), [2.8 operations-service](../phase-2/2.8-maintenance-facilities-spa-PLAN.md), [2.9 reporting-service](../phase-2/2.9-reports-admin-cms-PLAN.md), [2.10 VPS](../phase-2/2.10-nonfunctional-golive-PLAN.md), [2.11 support](../phase-2/2.11-remote-support-operations-PLAN.md).
- Sources:
  - SOW **ERP-11** (all lines), §2.2, §3.1, §18 (POS boundary), §21 (folio), §22 (Dining role), §23 (Dining reports), §24, §25, §30.
  - Client **SRS** §1, §2.1 (meal plans), §3.1 (six F&B cost centres), §3.2 (banquet per-plate), **§9 Module 5 (Dining POS + QR portal)**, §10 (F&B roles), §11.1 (RBAC, delete only Owner/MD), §11.2 (WhatsApp + email, zero SMS).
  - Discovery extract (dining outlets, meal plans).
  - Loyalty booklet extract (V5, V10, C3, C4 dining vouchers).
  - **Teammate's proposal** `Golden_Hills_Restaurant_ERP_Implementation_Proposal.docx` v1.0 (28 Nov 2026), which is the functional base of this plan.
  - The older internal draft `MODULE-2-RESTAURANT-ERP-PLAN.pdf` (2026-10-20, from before the fresh start; folio-pending and signed-QR ideas reused).
- Audience: developers who will build the restaurant, and Ashish as reviewer. Client-facing wording comes later, from this plan.

---

## Context

The teammate's proposal is strong on restaurant operations: outlets, tables, captain POS, KDS, billing controls, recipe inventory, rosters, reports and a clear SOW/SOW+/Proposed scope marking. But its technical half described a different platform from ours: NestJS, Keycloak, RabbitMQ, AWS ECS, 11 microservices and its own billing system. It also gave a 20–25 day timeline that a team of 1–2 developers can't meet.

**This plan keeps every feature from the proposal** (Ashish: "don't remove any of the new features"), **adds the client's SRS requirements it missed**, and **rebuilds the architecture on our approved stack**.

### What changed from the teammate's proposal

| Area | Teammate's proposal v1.0 | This plan | Why |
|---|---|---|---|
| Backend | NestJS (Node.js) | **Java 21 + Spring Boot 4.1**, Maven, Flyway, springdoc | ADR-001, D-115: one stack company-wide |
| Services | 11 microservices, 11 databases | **One `dining-service`** (`dining_db`) with 8 internal modules, boundaries enforced by tests, so it can be split later | D-327: 1–2 developers and one VPS. Order → KOT → status must be one transaction |
| Identity | Keycloak | **Auth0** (staff + guests) + PIN quick-switch on registered devices | D-166, D-194 |
| Events | RabbitMQ | **Kafka** (outbox + idempotent consumers + `.dlq`) | D-212 |
| Real time | WebSocket | **SSE** fed by Kafka, through the gateway and Caddy | D-329 (Ashish) |
| Billing / payments | Own `billing_db`: invoices, payments, refunds, room charge | **billing-service** issues every restaurant invoice, payment, refund and folio posting | D-328 (Ashish), D-158 |
| Card terminal | Pine Labs: record the reference only | **Pine Labs integrated** through the `PaymentTerminal` adapter, with manual record as fallback | D-159 |
| Hosting | AWS ECS / RDS / Amazon MQ / ElastiCache | **VPS + Docker Compose + Caddy**, standby replica, Indian region | D-184, D-299, D-300 |
| Analytics | Own analytics service + Metabase | **reporting-service** read models (D-181). Metabase kept as an **optional** read-only tool on `reporting_db`, behind the VPN | D-335 |
| Notifications | Own notification service; SMS optional | **notification-service** (existing). WhatsApp + email. **No SMS** (client SRS §11.2) | Client source wins |
| Staff scheduling | Own staff service | `staffing` module in dining-service, keyed by access-service employee ids. It hands over to the HR module when ERP-14 is built | D-336 |
| Inventory | Separate service, "Proposed" | `inventory` module (own schema), **stage 3.I, gated by CR-005** | D-331 (Ashish) |
| KOT | Screens, printing optional | **KDS first + thermal printer fallback** through a local print agent | D-330 (Ashish) |
| Timeline | 20–25 working days | **74–94 developer-days**: about 12–14 weeks with 2 developers, after the Phase 2 dependencies | D-337 |

### Added from the client's SRS (missing in the proposal)

| SRS item | Where in this plan |
|---|---|
| Each F&B outlet is a **separate POS cost centre**; Pure Veg has its own POS terminal and routing | §3, §5 (outlet = cost centre, own invoice series) |
| **Zero room-service surcharge** (menu price only) | §6.5, a hard rule in pricing |
| **Any** dining discount, bill void or order cancellation needs **F&B Manager approval** | §6.6, §10 |
| **Liquor** billed separately from food GST (food at 5 %, liquor outside GST) | §6.6, §12 (separate liquor invoice, Q-180) |
| **In-room all-in-one QR portal** with 7 tiles | §6.5 (all 7 tiles, D-334) |
| **Meal plans** CP / MAP / AP and the breakfast window 07:00–10:30 | §6.7 (meal-plan entitlements) |
| **Banquet per-plate billing**, no hall rental, banquet advance | §6.8 (with Q-193) |
| **Day-outing package** meals (breakfast + lunch + snacks) | §6.7 |
| **Delete only by Owner/MD**; nothing financial is ever deleted | §10, §11 |
| F&B org chart: **F&B Manager, Captains, Stewards; Banquet Manager, Supervisors** | §10 roles |
| Booklet dining vouchers: **V5 breakfast, V10 buffet, C3 lunch buffet 1+1, C4 brunch 1+1** | §6.7 (redeemed at the outlet through loyalty) |

---

## 1. Decisions (D-326 … D-341)

| ID | Decision | Who / why |
|---|---|---|
| D-326 | **Phase 3 = Restaurant ERP (ERP-11).** Plans live in `docs/03-phases/phase-3/`. The teammate's proposal is the functional base; **all its features are kept**; the architecture is rewritten for our stack | Ashish ("this is phase3"; "don't remove any of the new features") |
| D-327 | **One `dining-service`** (Spring Boot 4.1, Java 21, `dining_db`, Flyway) with modules `outlet` (outlets + tables), `menu`, `order`, `kitchen`, `guestqr`, `inventory`, `staffing`, `printing`. Each module has its own Postgres **schema** and package. **ArchUnit tests** forbid cross-module repository access, so a module can become its own service later without a rewrite | Ashish ("our tech stack which fixes things properly"). Same reasoning as pms-service (D-232) and operations-service (D-180) |
| D-328 | **billing-service owns all money.** dining-service keeps a *check* (the running bill, not an invoice). On "Bill", it sends the check to billing-service, which issues the invoice (outlet series), applies the tax engine, takes payments (cash / UPI QR / Pine Labs / Razorpay), posts room charges to the folio, and handles refunds, credit notes and cashier shifts | Ashish (recommended). One tax engine, one set of payment rules |
| D-329 | **Real time = SSE fed by Kafka.** Screens subscribe to `/api/v1/dining/stream?outlet=…&station=…`; on reconnect they reload the full state (the database is the truth). Caddy and the gateway are configured not to buffer SSE | Ashish (recommended) |
| D-330 | **KDS first + printer fallback.** Kitchen screens are primary. A small **print agent** per outlet (Java, runs on the counter PC) prints KOTs and bills on ESC/POS thermal printers where the outlet wants paper, and always during a KDS outage | Ashish (recommended) |
| D-331 | **Inventory is built as stage 3.I** (raw materials, stores, purchases, recipes, deduction, wastage, counts, low stock), exactly as in the proposal. Gated by **CR-005**: client approval in writing before build | Ashish ("include, gated by CR") |
| D-332 | **Guest ordering without an app.** Table QR and in-room QR open a web page in the **landing-page Next.js app** (`/q/<token>`), with no login. Members may sign in (Auth0 email OTP/Google, D-194) to see benefits | Proposal's "Next.js QR menu" + SRS "no app required" |
| D-333 | **Signed, versioned QR tokens.** A token names the outlet + table or the room and has a version. Reprinting raises the version and kills old codes. A room token **cannot charge the room by itself**: room orders need an occupied-room check + guest confirmation (surname + 4-digit code shown on the TV/key card, Q-181) or staff confirmation | Proposal §9.5 + old draft |
| D-334 | **All 7 room-portal tiles are in Phase 3** (Ashish: keep everything). (1) room-service food, (2) laundry request, (3) housekeeping request, (4) maintenance ticket, (5) quick-call to reception, (6) directory/amenities/attractions/emergency, (7) feedback + coupon offers. Tiles 2–5 create **operations-service tickets** (D-179) or pms-service requests; 6 reads **content-service** (D-182); 7 uses loyalty (offers) and a simple feedback form. A tile whose backend isn't live shows "Call reception" | Ashish + SRS §9 |
| D-335 | **Reports in reporting-service** (D-181) from dining events. **Metabase optional**, read-only on `reporting_db`, reachable only through the VPN (D-311), only if Ashish approves (Q-196) | Keeps the proposal's feature without a second reporting stack |
| D-336 | **Restaurant staffing** (rosters, shift templates, allocation to outlet/station/counter, manual attendance, late arrival, overtime records, leave records) is a module of dining-service, keyed by access-service employee ids. **No payroll** (SOW §17/§30). When ERP-14 HR is built, HR becomes the master for attendance and leave, and this module keeps rostering only | Proposal §9.9 kept; SOW boundary kept |
| D-337 | **Timeline basis: 1–2 developers.** Estimate is 74–94 developer-days (§16). The proposal's "20–25 working days" is withdrawn | Ashish (team = 1–2) |
| D-338 | **Staff sign-in:** Auth0 for every person. **Shared POS/KDS devices** are registered devices (device certificate + device id). On a registered device, a staff member switches user with a personal **4–6 digit PIN** (hashed, lockout after 5 tries). Every action is recorded against the person, not the device | Proposal §9.1 adapted to Auth0 |
| D-339 | **Approvals:** every discount, void, item cancellation after "sent to kitchen", complimentary (NC) bill and refund needs an **F&B Manager** (or GM) approval, given in place by **supervisor PIN override**. Value limits for GM escalation are configurable (Q-182). Nobody approves their own request | SRS §9 + proposal §6.11 |
| D-340 | **Pure Veg segregation is enforced by configuration:** its own kitchen stations, store, counter, printer and invoice series. Non-veg items can't be added to a Pure Veg menu (food type check) | SRS §3.1 + proposal §2.1 |
| D-341 | **Feature flag** `module.dining.enabled` (default off) and per-outlet flags (`qrDineIn`, `roomService`, `printing`, `inventory`). Flags live in the 2.9 admin settings | Rule 2: add-ons behind flags |

**Rules that don't change** (engineering rules #1, #4, #5, #6, #16):
- Money is **integer paise**.
- Prices, totals and tax are **always recalculated on the server**.
- Order lines **snapshot** name, variant, price and tax category.
- Nothing financial is deleted: corrections go through credit notes and adjustments.
- Every write is idempotent and audited.
- Integrations sit behind adapters.
- No card data touches our servers.

---

## 2. Scope

Markers: **SOW** = written in the SOW · **SOW+** = in the SOW at a general level, detailed here · **SRS** = client SRS · **Proposed** = needs client approval (CR).

| # | Capability | Marker | Stage |
|---|---|---|---|
| 1 | Six outlets, settings, hours, meal periods, capacity, stations, channels, devices | Proposed (CR-004) / SRS §3.1 | 3.1 |
| 2 | Floor plan, table states, reservation marker, transfer, merge | Proposed (CR-004) / SRS §9 | 3.2 |
| 3 | Menu: categories, items, variants, add-ons, outlet prices, availability, images, meal-period menus, QR codes | SOW (ERP-11) + SOW+ | 3.3 |
| 4 | Captain POS: dine-in, room service, takeaway, rounds, notes, cancellations, guest/room/member link | SOW + Proposed | 3.4 |
| 5 | KDS + KOT: station routing, priority, timers, status, sold-out, chef dashboard, reprint | SOW + SOW+ | 3.5 |
| 6 | Printing: KOT + bill printers through the print agent | Proposed | 3.5 |
| 7 | Billing through billing-service: split, discounts, NC, payments, room charge, liquor bill, buffet / per-plate | SOW (ERP-07, §21) + SRS | 3.6 |
| 8 | Meal-plan, day-outing and booklet-voucher redemption | SRS §2.1, §3.3 + 2.7 | 3.6 |
| 9 | Table QR menu + ordering; in-room QR portal with 7 tiles; order status page | SOW (ERP-11) + SRS §9 | 3.7 |
| 10 | Restaurant inventory | Proposed (CR-005) | 3.I |
| 11 | Restaurant staffing | SOW+ (ERP-14 subset) | 3.8 |
| 12 | Reports, dashboards, exports, optional Metabase | SOW (ERP-08, §23) + Proposed | 3.9 |
| 13 | Notifications: e-bill, room-service status, alerts, daily summary | SOW §24 / ERP-12 | 3.10 |
| 14 | Continuity: offline hold, downtime KOT/bill book, late entry | Proposed | 3.4, 3.11 |

**Out of scope:**
- accounting-software integration (CR-003 covers the Tally export)
- payroll
- delivery marketplaces
- guest mobile app (the SRS mentions a "Resort Mobile App" for members; there isn't one in the SOW, Q-191)
- supplier POs with approvals, forecasting, AI analytics (proposal §16, future)
- hardware supply and cabling (SOW §30)

---

## 3. Outlets (from SRS §3.1, all to be confirmed: Q-178)

| # | Outlet | Hours (SRS) | Kitchen / counter | System settings |
|---|---|---|---|---|
| 1 | **Pure Veg Restaurant** | 07:00–23:00 | Dedicated kitchen, store, counter, printer | `foodType=VEG_ONLY`, own series (D-340), table + QR |
| 2 | **Non-Veg Restaurant** (Indian, Italian, Pan-Asian, live grill) | 07:00–23:00 | Several stations (tandoor/grill, Indian, Continental, Asian) | Station routing, table + QR; the 100-pax hall is in this building |
| 3 | **Bar Lounge** | 07:00–23:00 (licence hours Q-179) | Bar station | Liquor invoice separate (Q-180); measured stock in ml (3.I) |
| 4 | **Resto-Bar Cafe** | 12:00–23:00 | Kitchen + bar | Mixed routing; split billing; room folio posting |
| 5 | **Courtyard Cafe** | 07:00–23:00 | Coffee + patisserie | Quick service; takeaway; QR; folio posting |
| 6 | **Banquet & Day-Outing Dining** | Breakfast 07:00–10:30, lunch 12:30–15:30 (proposal; Q-178) | Buffet / catering kitchen | Per-plate + buffet covers; meal-plan breakfast; day-outing meals |

**Room service** is an order **channel**, fulfilled by the kitchen the resort assigns (Q-184), not a seventh outlet. A new outlet is set up by configuration, not code.

---

## 4. How it fits

```
 Staff web (React+Vite, web/)            landing-page (Next.js)          Outlet PC
 ├ Captain POS (PWA, tablet/phone)       └ /q/<token>  table + room QR     └ print-agent (Java)
 ├ Cashier counter                           portal (7 tiles)                 ESC/POS KOT + bill
 ├ KDS (wall screen, PWA)                        │ HTTPS                          │ HTTPS (device cert)
 ├ Manager portal / Admin                        │                                │
 │   HTTPS REST + SSE                            ▼                                ▼
 └──────────────────────────────► api-gateway (Spring Cloud Gateway) ◄──────────────────
                                   Auth0 JWT check · Redis blocklist · rate limits · SSE pass-through
                                              │
                                              ▼
                ┌───────────────────── dining-service (dining_db) ─────────────────────┐
                │ outlet+tables · menu · order · kitchen · guestqr · printing           │
                │ inventory (3.I, CR-005) · staffing                                     │
                │ outbox → Kafka  ·  SSE hub (Kafka consumer → per-outlet streams)        │
                └──────┬──────────────┬───────────────┬──────────────┬──────────────────┘
       REST (sync)     │              │               │              │  events (Kafka)
                       ▼              ▼               ▼              ▼
              billing-service    pms-service     loyalty-service   operations-service
              invoice, tax,      in-house check, member lookup,    tickets for laundry/
              payments, folio    room, stay,     voucher redeem,   HK/maintenance tiles
              (Pine Labs,        meal plan       benefits
              Razorpay, UPI)
                       │
                       ▼
    reporting-service (dining facts) · notification-service (WhatsApp/email) · content-service (directory)
    access-service (employees, devices) · Auth0 (identity) · Redis (menu cache, rate limits, SSE fan-out)
```

**Sync vs async:**

| Need | Style | Example |
|---|---|---|
| The user waits for an answer | REST with timeout + idempotency key | Room in-house check, issue invoice, redeem voucher, create ticket |
| Others react later | Kafka event (outbox) | Order completed → inventory deduction, reports, notifications |
| A screen must change now | SSE | New KOT, item ready, table state, sold-out |

**When billing-service is down:** the check stays `BILL_PENDING`; the cashier sees "billing offline". A downtime bill-book number is recorded and entered later (§6.11). **When pms-service is down:** room charge is refused ("pay at outlet or wait") and never posted blind. Both come from the old draft's "folio_pending" rule: no charge is ever silently lost.

---

## 5. Data model (`dining_db`, one schema per module)

| Schema.table | Key fields |
|---|---|
| `outlet.outlet` | code, name, type (RESTAURANT/BAR/CAFE/BANQUET), food_type (VEG_ONLY/MIXED), cost_centre, **invoice_series** (billing ref), hours, meal_periods, capacity, flags (qrDineIn, roomService, printing, inventory), status |
| `outlet.station` | outlet, name (e.g. TANDOOR, BAR), printer_id, kds_device_id |
| `outlet.area`, `outlet.dining_table` | area (floor/lawn); table code, seats, shape, x/y, **qr_token_version**, status |
| `outlet.table_session` | tables (merge group), covers, opened_by, opened_at, closed_at, status |
| `outlet.table_status_history`, `outlet.reservation_marker` | append-only history; name, time, party size, phone (masked) |
| `outlet.device` | type (POS/KDS/COUNTER/PRINT_AGENT), outlet, cert fingerprint, last_seen, status |
| `menu.menu`, `menu.category` | outlet(s), meal period, display order, active |
| `menu.item` | code, name, description, **food_type** (VEG/NON_VEG/EGG), **tax_category** (FOOD/LIQUOR/BEVERAGE, from the 2.5 tax table), allergens, prep_minutes, image key |
| `menu.variant`, `menu.addon_group`, `menu.addon` | default flag, kitchen label; min/max select; addon price |
| `menu.outlet_price` | outlet, variant/addon, price_paise, effective_from/to |
| `menu.availability` | outlet, item/variant, status (AVAILABLE/SOLD_OUT/TIME_LIMITED), reason, back_at |
| `menu.station_route` | item/category → station per outlet |
| `order.order` | outlet, channel (DINE_IN/ROOM/TAKEAWAY/QR_TABLE/QR_ROOM/BANQUET), table_session / room_no + stay_ref / member_ref, covers, status, priority, created_by, **idempotency_key** |
| `order.order_round` | order, round_no, sent_at, sent_by |
| `order.order_line` | round, item/variant **snapshots** (name, price_paise, tax_category), qty, notes, **line status** (NEW/SENT/PREPARING/READY/SERVED/CANCELLED) |
| `order.line_modifier`, `order.status_history`, `order.cancel_request` | add-ons with price snapshot; append-only history; reason, requested_by, approved_by, wastage flag |
| `order.check` | order(s), lines included, split_no, status (OPEN/BILL_REQUESTED/BILL_PENDING/INVOICED/SETTLED/VOID), **billing_invoice_ref**, posting_state |
| `kitchen.kot` | outlet, station, **kot_no** (sequence per outlet per day), order, round, type (NEW/ADD/CANCEL/REPRINT), priority, status, timers |
| `kitchen.kot_item`, `kitchen.reprint_log` | order_line, qty, status; who and why |
| `guestqr.qr_session` | token id + version, outlet/table or room, stay_ref, verified_by (GUEST_CODE/STAFF), expires_at, rate-limit counters |
| `guestqr.guest_request` | tile (LAUNDRY/HK/MAINT/CALL/FEEDBACK), payload, downstream ref (operations ticket id), status |
| `printing.print_job` | device, type, payload ref, status, attempts |
| `inventory.*` (3.I) | material, unit + conversion, store (per kitchen; Pure Veg store; bar in ml), supplier_ref, purchase, goods_receipt, **stock_ledger** (append-only), stock_level, batch/expiry, recipe (versioned, per variant/addon), wastage, transfer, count, adjustment (approval) |
| `staffing.*` | shift_template, shift, roster (publish), allocation (outlet/section/station/counter), attendance (manual), late/overtime record, leave record — employee ids from access-service |
| `common.outbox`, `common.processed_event`, `common.audit` | D-212 pattern; append-only audit (before/after, actor, device, reason) |

**Constraints in the database** (not only in code):
- unique `(outlet, business_date, kot_no)`
- unique `idempotency_key`
- a check can be invoiced only once (unique `billing_invoice_ref`)
- the stock ledger is append-only (trigger)
- money columns are `bigint` paise with `CHECK >= 0` where it applies

---

## 6. Flows

### 6.1 Captain order (dine-in)
1. Choose the table and open the session (covers; optional guest/room/member through RFID or member number).
2. Add items, variants, add-ons and notes. The menu comes from the Redis cache; sold-out items are greyed.
3. **Send.** The round is confirmed **once**, even if the device retries (idempotency key). The KOT goes to each station: SSE to the KDS and a print job if printing is on.
4. Ready alerts reach the captain (SSE). The captain marks items **Served**.
5. Further rounds become new ADD KOTs.
6. **Bill.** Creates the check and goes to billing (§6.6).
7. **Settled.** The order becomes `COMPLETED`, the table goes to `CLEANING`, then `AVAILABLE`.

If the device is offline, an unsent round is **held on the device**, clearly marked "NOT IN KITCHEN", and sent when the connection returns. If the kitchen hasn't acknowledged within 60 s (configurable), the POS warns the captain (proposal §8.5).

### 6.2 Order and item lifecycle
`CREATED → SENT → PREPARING → READY → SERVED → COMPLETED`, plus `CANCELLED`. **Each item has its own status**, so starters can be served while mains are still cooking.

| Change | Before kitchen accepts | After accept | After ready / served |
|---|---|---|---|
| Add items | free | new round | new round |
| Cancel an item | captain, with a reason | **F&B Manager approval** (D-339) | approval + **wastage** record |
| Edit price / discount | not allowed on the line | at billing, with approval | at billing, with approval |

Illegal transitions return `409` and are never silently ignored.

### 6.3 KDS and KOT
- Queue by outlet and station. A new-ticket sound and flash.
- KOT number is sequential per outlet per business day. Tickets are marked ADD / CANCEL / REPRINT in a clear colour.
- Priority: NORMAL / RUSH / VIP / ROOM; only managers can change it.
- Timer against the item's prep time: green, then amber at 80 %, then red when over.
- Actions: accept, start, item ready, ticket ready, delayed (with a reason), recall, reprint (logged).
- Chef dashboard: pending load, oldest ticket, average prep time, **sold-out toggle**. A `STOCK_LOW` event *suggests* sold-out; it never forces it.
- **Disconnect:** a red banner; on reconnect the full queue reloads. The **printer prints automatically when the KDS has been offline for more than 30 s** (D-330).

### 6.4 Table QR ordering
1. The guest scans the table QR. The server checks the token (signature, version, table active, outlet open). A `qr_session` opens.
2. The guest browses the menu (veg/non-veg marks, images, availability, tax shown) and submits an order.
3. The order goes into the **captain's confirmation queue**. Nothing is cooked until a captain confirms (per-outlet setting; Q-184).
4. The guest sees the status page (Received → Preparing → Ready → Served).

QR order creation is rate-limited per session and IP, with a maximum basket value per order (configurable). No staff data or guest personal data is exposed.

### 6.5 Room QR portal (7 tiles) and room service
- **Verification once per stay:**
  - The token gives the room; pms-service confirms the room is **occupied**.
  - The guest enters their **surname + a 4-digit stay code** (printed on the key-card sleeve or shown at check-in, Q-181), or staff confirm by phone.
  - The verified session lasts until check-out.
- **Food tile:**
  - The order goes to the assigned room-service kitchen (Q-184) and the captain/desk confirmation queue.
  - Status runs to Out for delivery → Delivered.
  - Billed at **menu price, no surcharge** (SRS).
  - The guest chooses **charge to room** (if allowed) or pay on delivery (UPI QR / terminal).
- **Laundry / Housekeeping / Maintenance tiles:** create operations-service tickets (D-179) with room, stay and category. The guest sees the ticket status.
- **Quick-call:** a high-priority alert to the reception screen (SSE) plus a ticket.
- **Directory:** content from content-service (D-182): amenities, timings, attractions, emergency numbers.
- **Feedback + coupons:** a short feedback form (stored as `guest_request` and sent to reporting) and **coupon offers** from loyalty-service (active offers for this guest/member). ERP-13 automation stays an add-on.

### 6.6 Billing (through billing-service, D-328)
1. **Bill request:** dining builds the check (lines, snapshots, covers, outlet) and calls `POST /internal/v1/invoices/from-check` with an idempotency key = check id.
2. billing-service applies the **tax engine by tax category and outlet** (food vs liquor, Q-180), rounding and the outlet **invoice series**.
3. If the check has **liquor and food**, billing issues **two invoices** (or one with separate sections, per the CA's answer, Q-180).
4. **Split:** by item, equal parts, by seat or by amount. Split totals must equal the original (database check). Each split is its own invoice.
5. **Discounts / NC / void:** need a supervisor PIN override (D-339); limits are configurable; all of it is audited. Member benefits and coupons come from loyalty-service.
6. **Payments** happen in billing-service:
   - cash, inside the cashier shift (D-160)
   - UPI dynamic QR, confirmed by webhook
   - Pine Labs terminal (D-159)
   - Razorpay link (D-158)
   - partial and split tender are allowed
   - a guest's screen is **never** proof of payment
7. **Charge to room:** billing posts the charge to the folio as category `DINING`, with source_ref = check id (unique, never posted twice). Eligibility: in-house, charging allowed, under the credit limit (Q-181). A pending posting is never shown as settled.
8. **Settled:** billing publishes `billing.invoice-settled`, dining closes the check and the order, and the table is released.
9. **Counter session = billing-service cashier shift.** The day-end report reconciles cash, UPI, card and room charge per outlet.

The **interim room-charge register** from the proposal isn't needed: pms-service and billing-service (Phase 2) are prerequisites. If the folio is unreachable, the charge stays `POSTING_PENDING` and is retried. It is never lost.

### 6.7 Meal plans, day-outing and booklet vouchers
- **Meal plans** (SRS §2.1): when a CP/MAP/AP guest is linked (room), the covers for the included meal are billed at **₹0 against the plan entitlement** (per guest per day, per meal period, at the allowed outlets; Q-183). Anything over the entitlement is billed normally.
- **Day-outing:** a day-outing wristband/ticket number gives breakfast + lunch + snacks entitlements (SRS §3.3).
- **Booklet vouchers** (2.7, D-172):
  - V5 complimentary breakfast, V10 buffet, C3 lunch buffet 1+1, C4 weekend brunch 1+1.
  - Staff identify the member (RFID / member no.); loyalty-service takes one off **atomically**; the leaf is collected.
  - The bill shows the voucher as a 100 % or 1+1 discount line with the voucher reference.

### 6.8 Banquet and buffet
- **Per-plate billing:** number of plates × agreed rate, with a minimum guarantee. The banquet advance is held on the event folio in billing-service (advance %, Q-193). There is **no hall rental** (SRS §3.2).
- **Buffet covers** are counted at the door (captain enters covers); there is no per-dish ordering.
- **Inventory:** buffet consumption is a **kitchen issue to the buffet** (3.I), not recipe deduction.

### 6.9 Tables: transfer, merge, reservation marker
| Operation | Rule |
|---|---|
| Transfer | The whole session (orders + open check) moves to an AVAILABLE table. KOTs show the new table; the old table goes to CLEANING |
| Merge | Sessions join under one primary table; existing orders stay traceable. **Tables with an invoiced check cannot merge** |
| Reservation marker | RESERVED with name, time and party size. It is released on no-show after N minutes (setting). This is not a reservation engine |
| Blocked | maintenance / event hold, manager only |

Table states: `AVAILABLE → OCCUPIED → CLEANING → AVAILABLE`; `AVAILABLE ⇄ RESERVED → OCCUPIED`; `AVAILABLE ⇄ BLOCKED`.

### 6.10 Opening and day-end close (per outlet)
- **Opening:** the manager checks the roster, opens the outlet, reviews stock alerts and marks unavailable items. The cashier opens a shift (billing).
- **Close:** it is blocked while orders are open or checks are unbilled (the list is shown). Shifts close in billing, with variance approval. The day-end report goes to the manager and by scheduled email (D-183).

### 6.11 Continuity (no internet, VPS down)
| Case | What happens |
|---|---|
| Wi-Fi drop on a tablet | Menu cached. An unsent round is held and marked "NOT IN KITCHEN" |
| KDS disconnected | Banner + automatic paper KOT through the print agent (if the agent can reach the VPS) |
| Internet / VPS down | **Downtime pack** (D-250 style): numbered manual KOT book and bill book. Cash or a standalone Pine Labs sale. **"Back from downtime"** screen to enter orders and bills afterwards, marked `LATE_ENTRY` with the paper number |
| Later option | Local edge node at the resort that keeps order-to-kitchen running offline (proposal §7.4). Its own ADR if ever needed |

### 6.12 Inventory (stage 3.I, CR-005)
- On `dining.order-completed`, the recipe version for each item/variant/add-on × qty, with unit conversion, is posted to the **outlet kitchen's store ledger**. Deduction happens **once per order** (processed_event).
- A cancel before preparation consumes nothing. A cancel after preparation is recorded as **wastage**. Complimentary items consume stock like sold items.
- **A sale is never blocked by stock.** A negative balance is flagged for investigation.
- Purchases, receipts, issues, transfers, counts and adjustments. Adjustments over a value need approval. Low-stock publishes `inventory.stock-low`. Bar stock is in ml with peg sizes; the Pure Veg store is separate.

### 6.13 Staffing (D-336)
- Shift templates; weekly roster with copy-week and publish; allocation to outlet, section, station or counter, with clash warnings.
- Manual attendance board, late arrival and overtime records, leave records.
- Staff see their own schedule.
- The POS checks "on shift" for captains and cashiers (a warning, not a block, Q-190).
- Biometric import only if the device API is confirmed (SRS §10).

---

## 7. Events (Kafka, D-212)

Topics are per domain, keyed by order or outlet id, with a common envelope: id, type, version, time, outlet, source, correlation id.

| Event | Producer | Consumers |
|---|---|---|
| `dining.order-sent` (= ORDER_CREATED / ITEMS_ADDED) | order | kitchen, reporting |
| `dining.order-item-cancelled` | order | kitchen, inventory, reporting |
| `dining.kot-accepted` / `kot-item-ready` / `order-ready` / `kot-delayed` | kitchen | order (SSE to captain), notification (room service) |
| `dining.order-completed` | order | inventory, reporting, outlet (tables) |
| `dining.table-status-changed` / `table-transferred` / `tables-merged` | outlet | SSE, reporting |
| `dining.item-availability-changed` / `menu-published` / `price-changed` | menu | SSE, guest QR cache, reporting |
| `dining.guest-request-created` | guestqr | (sync call to operations); reporting |
| `inventory.stock-low` / `stock-received` / `stock-adjusted` / `wastage-recorded` | inventory | notification, menu (suggest sold-out), reporting |
| `staffing.roster-published` / `attendance-recorded` | staffing | notification, reporting |
| consumed: `billing.invoice-settled`, `billing.room-charge-posted/failed`, `billing.refund-succeeded` | billing | order (close), reporting |
| consumed: `pms.stay-checked-out` | pms | guestqr (end room sessions), order (flag open room orders) |

The SSE hub is a Kafka consumer group inside dining-service that pushes to connected screens. Redis pub/sub fans out across instances.

---

## 8. APIs (OpenAPI; behind the gateway; `/api/v1/dining/**`)

| Area | Endpoints (summary) |
|---|---|
| Outlets | `GET/POST/PATCH /outlets`, `/outlets/{id}/stations`, `/devices` (register/retire) |
| Tables | `GET /outlets/{id}/floor`, `POST /tables/{id}/open|transfer|merge|status`, `/reservation-markers` |
| Menu | `/menus`, `/categories`, `/items` (+variants/addons), `/prices`, `PATCH /availability`, `POST /qr-codes` (issue/revoke) |
| Orders | `POST /orders` (Idempotency-Key), `POST /orders/{id}/rounds`, `POST /lines/{id}/cancel-requests`, `POST /approvals/{id}`, `GET /orders?outlet&status&channel` |
| Kitchen | `GET /kitchen/queue?outlet&station`, `POST /kots/{id}/accept|start|ready|recall|reprint`, `PATCH /kots/{id}/priority` |
| Checks | `POST /orders/{id}/checks` (bill, split), `GET /checks/{id}` (state incl. billing refs) |
| Stream | `GET /stream?outlet&station` (SSE, `Last-Event-ID` supported) |
| Guest (public) | `GET /api/v1/public/dining/q/{token}` (menu), `POST …/orders`, `POST …/verify-room`, `POST …/requests`, `GET …/orders/{id}/status` |
| Inventory (3.I) | `/materials`, `/stores`, `/purchases`, `/receipts`, `/recipes`, `/stock-movements`, `/counts`, `/levels` |
| Staffing | `/shift-templates`, `/rosters` (publish), `/allocations`, `/attendance`, `/leave` |
| Print agent | `GET /print-jobs?device` (long-poll), `POST /print-jobs/{id}/done` (device cert) |

**Errors:** standard envelope with request id. **Lists:** paged with bounded size. **Concurrency:** `If-Match` on edits.

---

## 9. Screens

| App | Users / device | Screens |
|---|---|---|
| **Captain POS** (PWA in `web/`, `#/pos`) | Captain, Steward; tablet/phone | Floor view, order pad (big touch targets), notes, rounds, ready alerts, QR/room confirmation queue, bill request, PIN switch |
| **Cashier counter** (`#/counter`) | Cashier; counter PC | Open checks, split, discounts (override), payment panel (billing-service UI component), room charge, shift open/close |
| **KDS** (`#/kds`, kiosk mode) | Chef, kitchen staff; wall screen | Station queue, timers, actions, sold-out, chef dashboard. No hover-only actions; readable at 2 m |
| **Manager portal** (`#/dining/...`) | F&B Manager, Inventory Manager | Live order board, approvals, floor editor, menu & prices, availability, rosters, inventory workspace, outlet reports, day-end |
| **Admin** (in the ERP admin area) | Super Admin, GM | Outlets, series mapping, flags, devices, approval limits, consolidated dashboard, audit |
| **Guest QR portal** (landing-page `/q/[token]`) | Guests; own phone | Menu, cart, verify room, order status, 7 tiles; English first (other languages, Q-197) |

All of these use the existing design system and React shell. **No new UI framework** (no Tailwind, no React Router, matching the old draft's rule) unless an ADR approves it.

---

## 10. Roles and permissions (extends 2.2; CR-002 / CR-004)

| Role (new where marked) | Maps to (SRS §10 / SOW §22) | Scope |
|---|---|---|
| `SUPER_ADMIN` / `OWNER` | Owner / MD | All outlets; **only role that can delete** (SRS §11.1), and never financial or audit rows |
| `GM` (Resort Manager) | General Manager | All outlets: view, approve above limits, export |
| `DINING_MANAGER` | F&B Manager | Assigned outlets: configure, approve, close the day |
| `BANQUET_MANAGER` (new) | Banquet Manager / Supervisors | Banquet outlet, per-plate events |
| `CAPTAIN` (new, split of DINING_STAFF) | Restaurant Captains | Own outlet + shift: tables, orders |
| `STEWARD` (new, split of DINING_STAFF) | Stewards / Waitstaff | Take orders (if allowed), serve, view |
| `CASHIER` (new) | Accounts at the counter | Checks, payments, shift; **no menu/price edit; can't approve own refund** |
| `CHEF` / `HEAD_CHEF` (new) | Kitchen | KDS, availability; Head Chef maintains recipes |
| `INVENTORY_MANAGER` (new) | Stores | Inventory (3.I) |
| `RECEPTION` | Front Office | View dining charges on the folio; quick-call alerts |

**Permission codes** (2.2 style):
- `dining.outlet_manage`
- `dining.table_manage`
- `dining.menu_manage`
- `dining.availability_set`
- `dining.orders_write`
- `dining.orders_cancel_request`
- `dining.approve` (discount / void / cancel / NC)
- `dining.kds_operate`
- `dining.bill`
- `dining.charge_to_folio`
- `dining.day_close`
- `dining.reports`
- `dining.export`
- `inventory.*`
- `staffing.*`
- `dashboard.dining`

The default matrix is the proposal's §6.10 matrix with these role names; it can be changed in configuration.

**Enforcement layers** (proposal §6.11): identity (Auth0) → permission → **outlet scope** (assignment checked on every request) → business rule (state, value limit, on shift, maker ≠ checker) → audit.

---

## 11. Security

- **Tokens:** Auth0 access token of 5 min; staff idle and max session per 2.0; the gateway checks the Redis blocklist (leavers are cut off at once).
- **Shared devices:** registered device + PIN switch (D-338); auto-lock after 2 min idle on POS.
- **Guest surface:** the only unauthenticated API.
  - signed, versioned tokens
  - rate limits (gateway + per session)
  - basket cap
  - request size limit
  - no personal data in URLs
  - room charge only after verification (D-333)
- **Server-side prices and totals** always. Client totals are ignored.
- **Webhooks and payments** are handled by billing-service (2.5 rules).
- **Audit** (append-only): price changes, availability, cancellations, approvals, discounts, voids, NC, reprints, transfers/merges, stock adjustments, exports, device registration, PIN resets.
- **Personal data:** guest name/phone only where needed; masked in lists; retention per 2.10; DPDP.
- **Network:** the print agent talks out to the VPS over HTTPS with a device certificate. There are no inbound ports at the resort. The staff Wi-Fi is separate from guest Wi-Fi (client responsibility).

---

## 12. Money and tax

- Tax categories per item: **FOOD**, **BEVERAGE (non-alcoholic)**, **LIQUOR**. Rates come only from billing-service's effective-dated tax table, entered from the **client CA's confirmation** (Q-180).
- SRS note: food at 5 % GST; liquor billed outside GST (State excise/VAT). The restaurant GST rate can depend on the declared room tariff, so **no rate is hard-coded**.
- **No service charge** unless the client asks (Q-180). **No room-service surcharge** (SRS).
- Invoice series per outlet (and per liquor bill if required). The series are gap-free per financial year in billing-service (2.5).
- Rounding happens once, in billing-service.

---

## 13. Non-functional targets (to confirm in testing)

| Measure | Target |
|---|---|
| Send → KOT on screen | ≤ 2 s p95 on the resort network (SSE) |
| Common POS actions | ≤ 500 ms p95 server time |
| Peak | all 6 outlets in service + 1 banquet of 500 covers. k6 test: 40 POS devices, 12 KDS, 200 guest QR sessions |
| Availability | ≥ 99.5 % in operating hours (the VPS + standby, 2.10) |
| Recovery | RPO ≤ 15 min, RTO ≤ 4 h (2.10 numbers) |
| Sizing | dining-service adds about 1.5 GB RAM and 1 vCPU at peak to the 2.10 sizing; to be checked by the load test |

---

## 14. Hardware and site readiness (client supplies; SOW §30)

| Item | Need (counts after a site walk, Q-185) |
|---|---|
| Captain devices | Android tablets/phones, Chrome current, cases, charging |
| KDS | 1 screen per station (about 8–10), protected from heat, grease and water |
| Counters | 1 PC per billing counter (Pure Veg separate) + **Pine Labs terminal** each |
| Printers | 80 mm ESC/POS thermal (network/USB): bill printer per counter; KOT printer where wanted; models approved before purchase |
| Network | Wi-Fi in kitchens, lawns and dining areas; staff VLAN separate from guests; 4G/5G failover; UPS for network and counters |
| QR | Printed table cards and room cards (from the system, with version) |

---

## 15. Client questions (Q-178 … Q-198)

| ID | Question | Default until answered |
|---|---|---|
| Q-178 | Confirm the six outlets, hours and service style. Does Banquet & Day-Outing use tables, buffet covers or both? Is the 100-pax hall served by the Non-Veg kitchen? | SRS list as configured, all "to be confirmed" |
| Q-179 | Bar licence hours (the SRS shows 07:00), liquor menu units (peg sizes), happy hours | Bar hours = configuration; ordering blocked outside them |
| Q-180 | **Tax (CA):** restaurant GST rate and ITC position; liquor VAT and invoice format (separate bill or section); GSTIN, place of supply, series per outlet, e-invoicing; service charge yes/no | Configurable categories; no service charge |
| Q-181 | Room charge: who may charge, guest verification method (stay code / signature), credit limit, walk-in day guests | In-house only, stay code, limit ₹10,000 placeholder |
| Q-182 | Approvals: F&B Manager for **all** discounts/voids/cancels (SRS). Above what value does the GM approve? Who approves NC bills? | Everything F&B Manager; GM above ₹5,000 placeholder |
| Q-183 | Meal-plan rules: what CP/MAP/AP includes, at which outlets, breakfast window 07:00–10:30, unused meals; day-outing meals; voucher use at which outlets | Breakfast at Banquet + Courtyard only |
| Q-184 | Which outlets allow guest QR ordering, and is captain confirmation required? Which kitchen does room service, and what hours? | QR menu only at all outlets, ordering on with confirmation at the cafes |
| Q-185 | Device, printer and terminal counts and models; screen-only or paper KOT per outlet | Screens + paper at the bar |
| Q-186 | **Resource request:** menus with prices, item photos, table layouts per outlet, recipes (for 3.I), opening stock | Seed with labelled sample data in dev only |
| Q-187 | Cash handling, who closes the day, float amount | Billing-service shift rules (D-160) |
| Q-188 | E-bill channel (WhatsApp/email) and consent wording; WhatsApp business number (ERP-12) | Email only until WhatsApp is approved |
| Q-189 | **CR-005:** approve restaurant inventory? Stores, units, suppliers list, count frequency | Stage 3.I not started |
| Q-190 | ERP-14 confirmed? Shift rules for F&B; biometric device model/API; should POS block off-shift staff? | Warning only; manual attendance |
| Q-191 | The SRS says members use a "Resort Mobile App". The SOW has no app. Confirm the web portal is enough | Web portal only |
| Q-192 | Feedback form questions and where feedback should go (GM email, reports) | 3 ratings + comment → reporting |
| Q-193 | Banquet: per-plate rates, minimum guarantee, advance %, cancellation | Configurable; advance from billing-service |
| Q-194 | Room-service delivery: tray pickup, door-hanger breakfast orders? | Not built |
| Q-195 | Data retention for orders / KOTs / guest requests | Same as invoices (8 years for financial; 2 years operational) |
| Q-196 | **Ashish:** approve Metabase (optional, read-only on reporting_db, VPN only) | Not deployed |
| Q-197 | Guest portal languages (English, Kannada, Hindi?) | English |

**Internal (Ashish), Q-198:** new libraries need approval before they're added (Rule 3): ArchUnit (tests), escpos-coffee (print agent, MIT), Testcontainers Kafka module (tests). No other new runtime libraries are planned.

---

## 16. Work units and timeline

### 16.1 Before Phase 3 can start (Phase 2 dependencies)
2.10-N1…N3 (VPS + hardening + backups) · 2.0 (Auth0) · 2.2-R1…R4 (RBAC) · 2.1-A1 (Kafka + outbox library) · **2.5 billing-service** (invoice from check, tax engine, payments, folio, shifts) · pms-service in-house/stay API · 2.7 loyalty (vouchers) · 2.8 operations tickets (for the room tiles) · 2.9 reporting-service + content-service · notification-service.

### 16.2 Units (developer-days)
| Unit | Content | Days | Depends on |
|---|---|---|---|
| 3.0 | ADR-005 (dining-service, SSE, print agent, QR tokens), CR-004/005 sent, flags, schema + API + event contracts, screen flows, seed data | 4–5 | plan approval |
| 3.1 | Outlets, settings, hours, stations, devices, Pure Veg rule | 3–4 | 3.0 |
| 3.2 | Floor plan, table states, reservation marker, transfer, merge | 4–5 | 3.1 |
| 3.3 | Menu: catalogue, variants, add-ons, outlet prices, availability, images, meal-period menus, QR issue | 6–8 | 3.1 |
| 3.4 | Captain POS + orders: rounds, notes, cancellations + approvals, PIN switch, offline hold, live order board | 8–10 | 3.2, 3.3 |
| 3.5 | KDS + KOT + SSE hub + print agent + printers | 6–8 | 3.4 |
| 3.6 | Billing integration: checks, split, overrides, payments UI, room charge, liquor bill, NC, buffet / per-plate, meal-plan + vouchers, shift + day-end | 8–10 | 3.4, 2.5, 2.7 |
| 3.7 | Guest QR: table ordering, room portal (7 tiles), verification, status page | 6–8 | 3.4, 2.8, 2.9 |
| 3.8 | Staffing: templates, rosters, allocation, attendance, leave | 5–6 | 3.1 |
| 3.9 | Reports in reporting-service (sales, outlet comparison, payments, dining ops, staff KPIs, inventory), exports, dashboards; Metabase if approved | 5–6 | 3.6 |
| 3.10 | Notifications: e-bill, room-service status, manager alerts, daily summary | 3–4 | 3.6 |
| 3.I | Inventory (CR-005) | 10–12 | 3.6, CR-005 |
| 3.11 | Hardening: k6 load, outage drills, security tests, downtime pack + late entry, docs (User/Admin guides), UAT script, training material | 6–8 | all |
| **Total** | | **74–94** | |

**Calendar (estimate, not a promise):**
- **2 developers:** about 12–14 weeks build + 2 weeks UAT/pilot.
- **1 developer:** about 18–22 weeks.
- The **MVP** (3.0–3.7 + the 3.11 core) is 45–58 days, which is about 7–8 weeks with 2 developers.

**Rollout:** pilot at **Courtyard Cafe + Non-Veg Restaurant** for 1 week, then Pure Veg (segregation), the Bar (liquor bill) and Banquet.

**Milestones:**
| Milestone | Evidence |
|---|---|
| M1 baseline | 3.0 approved |
| M2 menu + tables in staging | |
| M3 order → kitchen demo | |
| M4 bill → folio / payment demo | |
| M5 guest QR + reports | |
| M6 UAT sign-off | |
| M7 pilot go-live | |
| M8 all outlets | |

---

## 17. Verification and acceptance

**Tests first** (Rule 3.4) for: order state machine, KOT numbering, split totals, approval rules, QR token checks, room-charge idempotency, recipe deduction, RBAC per role and outlet.

| # | Check |
|---|---|
| 1 | Captain sends a round; the KOT shows on the right station's KDS in ≤ 2 s; a retry of the same request doesn't create a second KOT |
| 2 | KDS cable pulled → banner; after 30 s the KOT prints; reconnect reloads the queue |
| 3 | Cancel after accept without F&B Manager PIN → refused; with PIN → done, audited, wastage recorded |
| 4 | Bill with food + liquor → invoices per the CA's rule; split in 3 → totals equal; second "Bill" click → same invoice |
| 5 | Charge to room for a checked-out room → refused; for an in-house room → one folio line; replay → no duplicate |
| 6 | Pure Veg menu refuses a non-veg item; Pure Veg KOT never reaches the non-veg kitchen |
| 7 | Guest table QR order waits for captain confirmation; old (revoked) QR version → "please rescan"; 30 orders/min from one session → rate-limited |
| 8 | Room QR food order without verification → can't charge the room; laundry tile creates an operations ticket |
| 9 | CP guest breakfast → ₹0 against the entitlement; second breakfast the same day → billed; voucher C3 → 1+1 line, balance −1 |
| 10 | Day-end blocked with open checks; shift variance needs approval |
| 11 | Role tests: cashier can't edit prices; chef can't see bills; captain sees only own outlet |
| 12 | (3.I) 10 butter-chicken portions completed → 2.5 kg chicken deducted once even if the event is replayed; negative stock flagged, sale not blocked |
| 13 | k6 peak test passes the §13 targets |
| 14 | `mvn -B verify`, web tests + lint + build, landing typecheck + build green; docs, OpenAPI, traceability and runbooks updated |

---

## 18. Risks

| ID | Risk | Mitigation |
|---|---|---|
| R-027 | Phase 3 depends on many Phase 2 services; a delay there delays the restaurant | §16.1 gate; menu/tables/KDS (3.1–3.5) can start against mocks of billing/pms |
| R-028 | Kitchen Wi-Fi or internet failure in service | Site survey, failover, printer fallback, downtime pack + late entry |
| R-029 | Room-charge abuse from a room QR | Verification (D-333), credit limit, staff confirmation, audit, revocable tokens |
| R-030 | SOW §18: "full standalone POS beyond approved requirements = additional scope"; the client may expect it inside the price | CR-004 states the POS depth clearly; commercial terms agreed before build |
| R-031 | Inventory value depends on accurate recipes and counts | CR-005 includes recipe sign-off by the chef; variance reports; start with high-value items |

---

## 19. Traceability: teammate's proposal → this plan

| Proposal section | Kept as |
|---|---|
| §1–2 summary, outlets, objectives, journey | Context, §3 |
| §3 SOW traceability R-01…R-11, SOW/SOW+/Proposed markers | §2 (markers kept, SRS marker added) |
| §4 operating model, day in the life | §6.10 |
| §5 functional modules | dining-service modules (D-327) |
| §6 roles + matrix + RBAC layers | §10 (names aligned to 2.2 and SRS §10) |
| §7 architecture principles, 5 frontends, continuity | §4, §9, §6.11 |
| §8 stack, gateway, events, outbox, idempotency, SLOs | §4, §7, §13 (stack swapped to ours) |
| §9.1–9.11 services | §5, §6, §8 (one service, same features) |
| §10 integrations (Keycloak/Clerk, Razorpay, S3/R2, RabbitMQ, SES/Resend, WhatsApp, Metabase) | Auth0, billing-service (Razorpay + Pine Labs), S3-compatible bucket for images, Kafka, notification-service (resort SMTP), WhatsApp via ERP-12, optional Metabase |
| §11 security | §11 |
| §12 database-per-service | Schema per module in `dining_db` (one database, split later if needed) |
| §13 AWS deployment | VPS (2.10) |
| §14 timeline 20–25 days | §16 (74–94 dev-days) |
| §15 client questions | §15 (extended) |
| §16 future | §2 out of scope / later |
