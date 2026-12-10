// Tests for scripts/connections.mjs: tenant.yaml decides which app may use which connection (D-167, I5 live test).
import { test } from "node:test";
import assert from "node:assert/strict";
import { changes, planViolations } from "../scripts/connections.mjs";

test("switches off apps Auth0 enabled by itself and on the ones tenant.yaml lists", () => {
  assert.deepEqual(changes(["erp-web"], ["erp-web", "guest-web", "deploy-cli"]),
    [{ name: "guest-web", status: false }, { name: "deploy-cli", status: false }]);
  assert.deepEqual(changes(["erp-web", "access-service"], ["erp-web"]), [{ name: "access-service", status: true }]);
  assert.deepEqual(changes([], []), []);
});

test("the staff ERP may only use the staff connection (D-167: no Google, no other login for staff)", () => {
  assert.deepEqual(planViolations({ "staff-db": ["erp-web", "access-service"], "google-oauth2": [] }), []);
  assert.equal(planViolations({ "staff-db": ["erp-web"], "google-oauth2": ["erp-web"] }).length, 1);
  assert.equal(planViolations({ "staff-db": ["access-service"] }).length, 1);   // and it must have staff-db
});

test("the website may only use the WhatsApp code and Google connections (2.0-I6a, D-167)", () => {
  const ok = { "staff-db": ["erp-web", "access-service"], sms: ["guest-web", "guest-service"], "google-oauth2": ["guest-web"] };
  assert.deepEqual(planViolations(ok), []);
  assert.match(planViolations({ ...ok, "staff-db": ["erp-web", "guest-web"] })[0], /guest-web may use only sms and google-oauth2/);
});
