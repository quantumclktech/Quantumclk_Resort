# ADR-010: billing-service: money and tax module, payment adapters, settlement format, invoice PDFs

- Status: **Accepted** (2026-12-26, unit 2.5-B1; approved by Ashish with the [platform ADR pack plan](../../03-phases/phase-2/2.1-A1-platform-adr-pack-PLAN.md)).
- Builds on: D-158 (billing-service), D-159 (Pine Labs terminal adapter), D-253 (e-invoicing behind a switch), D-255 (fees in reconciliation); [ADR-004](ADR-004-data-and-platform.md) §B.1 (paise), §B.5 (idempotency); [ADR-008](ADR-008-events-kafka-outbox.md); [2.5 plan](../../03-phases/phase-2/2.5-billing-payments-folio-PLAN.md).
- Decisions recorded here: D-461.
- Audience: developers building 2.5-B2…B14 and anyone posting charges to a folio.
- SOW: ERP-07 (payment and billing), §21 (integrated guest folio). Accounting software integration is excluded (C-10): export only.

## Context
The 2.5 plan sets the data model and flows and leaves to this ADR: the service's port and database, the money/tax module, the adapter contracts, the settlement import format and the PDF library. The service skeleton itself is built in 2.5-B2 (Wave 3).

## Decision

### 1. Service
| Item | Value |
|---|---|
| Name | `billing-service` (`services/billing-service`, package `com.quantumclk.erp.billing`) |
| Port | **8095** |
| Database / user | `billing_db` / `billing_svc` |
| Events | `billing.events` (PaymentSucceeded, FolioSettled, InvoiceIssued, RefundSucceeded …), outbox per ADR-008 |
| Other ports | **8097** reserved for channel-service (2.1-B1, Wave 4); 8094 stays notification-service |

### 2. Money and tax (one module, tests first in B2)
- `Money`: amount in **paise as `long`**, currency INR only; no `double`/`float` anywhere in billing (ArchUnit rule). Stored as `BIGINT`.
- Rounding: **half-up to the paise per tax line**; an optional invoice round-off to the rupee as its own line (2.5 §4.4).
- `TaxEngine`: picks the rule by charge category + per-unit slab + business date from the effective-dated `tax_rule` table; CGST+SGST or IGST by place of supply; inclusive or exclusive per rule.
- **No tax rate, slab or SAC code in code or seed data for production.** They are entered from the resort's CA confirmation (Q-073). Dev seed rows are marked placeholders.

### 3. Adapter contracts (interfaces in B2; mocks first, real adapters when credentials arrive)
| Port | Operations | Mock in | Real |
|---|---|---|---|
| `PaymentGateway` | createOrder(amount, ref) · status(ref) · refund(paymentRef, amount, key) · verifyWebhook(headers, body) | B4 | Razorpay, B12 (Q-074) |
| `PaymentTerminal` | pushSale(terminal, amount, ref) · status(ref) · void(ref) · refund(ref, amount) | B5 | Pine Labs, B13 (Q-075) |
| `EInvoiceProvider` | register(invoice) → IRN + QR · cancel(irn) | B14 | GSP/IRP, only if `tax.einvoice` is turned on (Q-161) |

Rules for all adapters: every call carries an idempotency key; amounts always from the server; timeouts end in a status query before any retry (never charge twice); keys only from environment/secret config; no card data ever (2.5 §9).

### 4. Settlement import format
Each provider's settlement file or API result is converted into one internal line shape before matching:
`provider, settlementRef, providerPaymentRef, settledOn (date), grossPaise, feePaise, feeGstPaise, netPaise, currency`.
Matching rule (D-255): gross equals the ERP payment, and net = gross − fee − GST on fee. One converter per provider; the mock settlement in B9 uses the same shape.

### 5. Invoice PDFs: OpenPDF
- **OpenPDF** (`com.github.librepdf:openpdf`, LGPL 2.1 / MPL 2.0): pure Java, no headless browser, small memory, draws the GST invoice layout from code. Version from Maven Central when B6 adds it.
- The PDF is built from the stored invoice snapshot, never from live data, so a reprint is identical. Fonts are embedded (₹ sign).
- Alternative OpenHTMLtoPDF (HTML templates) kept in mind if staff need to edit the layout themselves.

## Consequences
- Billing can be built and demonstrated entirely on mocks (B1–B11); only B12/B13 wait for the client.
- Rates stay out of code, so a CA correction is a data change with an audit row, not a release.
- OpenPDF layouts are code: a layout change needs a developer. Acceptable while the invoice sample (Q-078) is the only layout.

## Alternatives considered
- **Billing inside pms-service:** different security, audit and separation-of-duty needs (refunds, cashier shifts); kept separate (D-158, ADR-004 D-1).
- **`BigDecimal` rupees:** safe but inconsistent with ADR-004 §B.1; paise as `long` is simpler to sum and compare.
- **OpenHTMLtoPDF / a headless browser for PDFs:** easier templates, more memory and dependencies; not needed for one fixed layout.
