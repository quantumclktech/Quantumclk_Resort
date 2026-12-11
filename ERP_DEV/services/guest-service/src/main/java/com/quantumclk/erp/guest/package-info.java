/**
 * guest-service: guest and member identity for the Golden Hills Resort website (Auth0, 2.0-I6a; ADR-006).
 *
 * <p>SOW ERP-05 "membership portal"; decisions D-119…D-122, D-378…D-380. Auth0 owns sign-in (6-digit WhatsApp code or
 * Google) and sessions. When access-service verifies a Loyalty Membership, this service finds or creates the member's
 * Auth0 account in the WhatsApp-code connection "sms" by mobile number, stores our guest_id, email and Member ID on it,
 * and sends the welcome email (D-379). It keeps a small account record in guest_db (guest_id = our id, idp_subject =
 * the Auth0 user id). It stores no passwords or codes and no membership data (memberships live in access-service,
 * D-120). Design: docs/04-modules/membership.md, docs/02-architecture/api.md.
 */
package com.quantumclk.erp.guest;
