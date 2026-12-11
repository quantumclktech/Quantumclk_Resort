// Tests for the post-login Action tenant/actions/staff-login/code.js (2.0-I3; 2.0 plan §2, §2A, §4; D-190, D-191).
// Run: npm test (Node's built-in test runner; the Action is plain CommonJS, loaded as Auth0 would).
import { test } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
const action = require("../tenant/actions/staff-login/code.js");
const ROLES = "https://goldenhills/roles";

/** A login event shaped like Auth0's post-login event (only the fields the Action reads). */
function event({ client = "erp-web", connection = "staff-db", roles = [], appMetadata = {}, mfaDone = false,
  mfaAt = null, acr = [], protocol = "oidc-basic-profile" } = {}) {
  return {
    transaction: { acr_values: acr, protocol },
    client: { name: client, client_id: "id-" + client },
    connection: { name: connection, strategy: connection === "staff-db" ? "auth0" : "sms" },
    authorization: { roles },
    user: { user_id: "auth0|u1", app_metadata: appMetadata },
    authentication: { methods: mfaDone ? [{ name: "pwd" }, { name: "mfa", ...(mfaAt ? { timestamp: mfaAt } : {}) }] : [{ name: "pwd" }] },
  };
}

/** Records what the Action asked Auth0 to do. */
function recorder() {
  const r = { denied: null, idClaims: {}, accessClaims: {}, mfa: null };
  r.api = {
    access: { deny: (reason) => { r.denied = reason; } },
    idToken: { setCustomClaim: (k, v) => { r.idClaims[k] = v; } },
    accessToken: { setCustomClaim: (k, v) => { r.accessClaims[k] = v; } },
    multifactor: { enable: (provider, options) => { r.mfa = { provider, ...options }; } },
  };
  return r;
}

async function run(e) {
  const r = recorder();
  await action.onExecutePostLogin(e, r.api);
  return r;
}

test("staff roles go into the access and ID token under the namespaced claim", async () => {
  const r = await run(event({ roles: ["MANAGER"] }));
  assert.equal(r.denied, null);
  assert.deepEqual(r.accessClaims[ROLES], ["MANAGER"]);
  assert.deepEqual(r.idClaims[ROLES], ["MANAGER"]);
});

test("a staff account without any ERP role cannot sign in", async () => {
  const r = await run(event({ roles: [] }));
  assert.match(r.denied, /no ERP role/i);
  assert.equal(r.accessClaims[ROLES], undefined);
});

test("roles that are not ERP staff roles are ignored, and alone they are not enough", async () => {
  const r = await run(event({ roles: ["SOMETHING_ELSE"] }));
  assert.match(r.denied, /no ERP role/i);
  const r2 = await run(event({ roles: ["SALES_EXECUTIVE", "SOMETHING_ELSE"] }));
  assert.deepEqual(r2.accessClaims[ROLES], ["SALES_EXECUTIVE"]);
});

test("an employee the ERP has disabled is refused even if the block flag was missed", async () => {
  const r = await run(event({ roles: ["SALES_EXECUTIVE"], appMetadata: { erp_status: "DISABLED" } }));
  assert.match(r.denied, /disabled/i);
  assert.equal(r.accessClaims[ROLES], undefined);
});

test("the staff app only accepts the staff connection", async () => {
  const r = await run(event({ connection: "sms", roles: ["ADMIN"] }));
  assert.match(r.denied, /staff/i);
});

test("ADMIN must pass the authenticator-app OTP on every login (no remembered device)", async () => {
  const r = await run(event({ roles: ["ADMIN"] }));
  assert.deepEqual(r.mfa, { provider: "any", allowRememberBrowser: false });
});

test("MANAGER uses the authenticator app, remembered on a device for 7 days", async () => {
  const r = await run(event({ roles: ["MANAGER"] }));
  assert.deepEqual(r.mfa, { provider: "any", allowRememberBrowser: true });
});

test("the strictest rule wins when someone holds several roles", async () => {
  const r = await run(event({ roles: ["MANAGER", "ADMIN"] }));
  assert.equal(r.mfa.allowRememberBrowser, false);
});

test("SALES_EXECUTIVE uses the authenticator app (7-day remember) until WhatsApp OTP exists (2.0-I6, D-366)", async () => {
  const r = await run(event({ roles: ["SALES_EXECUTIVE"] }));
  assert.deepEqual(r.mfa, { provider: "any", allowRememberBrowser: true });
  assert.equal(r.denied, null);
});

test("website logins are left alone: no staff claims, no staff checks", async () => {
  const r = await run(event({ client: "guest-web", connection: "sms", roles: [] }));
  assert.equal(r.denied, null);
  assert.deepEqual(r.accessClaims, {});
  assert.equal(r.mfa, null);
});

test("machine-to-machine and unknown apps are not touched", async () => {
  const r = await run(event({ client: "deploy-cli", connection: "staff-db", roles: [] }));
  assert.equal(r.denied, null);
  assert.deepEqual(r.accessClaims, {});
});

// Step-up (D-191, Q-211): access-service reads the OTP time from https://goldenhills/mfa_time in the access token.
const MFA_TIME = "https://goldenhills/mfa_time";
const MFA_ACR = "http://schemas.openid.net/pape/policies/2007/06/multi-factor";
const nowSec = () => Math.floor(Date.now() / 1000);

test("an ADMIN sign-in always has an OTP, so its token says when: now", async () => {
  const before = nowSec();
  const r = await run(event({ roles: ["ADMIN"] }));
  assert.ok(r.accessClaims[MFA_TIME] >= before && r.accessClaims[MFA_TIME] <= nowSec());
  assert.equal(r.idClaims[MFA_TIME], undefined);
});

test("a step-up sign-in forces the OTP even on a remembered browser and gets the time", async () => {
  const r = await run(event({ roles: ["MANAGER"], acr: [MFA_ACR] }));
  assert.equal(r.mfa.allowRememberBrowser, false);
  assert.ok(r.accessClaims[MFA_TIME] >= nowSec() - 1);
});

test("a remembered browser without an OTP gets no time; an earlier OTP in the session keeps its own time", async () => {
  const plain = await run(event({ roles: ["SALES_EXECUTIVE"] }));
  assert.equal(plain.accessClaims[MFA_TIME], undefined);
  const earlier = await run(event({ roles: ["SALES_EXECUTIVE"], mfaDone: true, mfaAt: "2026-12-11T10:00:00.000Z" }));
  assert.equal(earlier.accessClaims[MFA_TIME], Date.parse("2026-12-11T10:00:00.000Z") / 1000);
});

test("a token refresh never claims a fresh OTP, not even for an ADMIN", async () => {
  const r = await run(event({ roles: ["ADMIN"], protocol: "oauth2-refresh-token" }));
  assert.equal(r.accessClaims[MFA_TIME], undefined);
  assert.deepEqual(r.accessClaims["https://goldenhills/roles"], ["ADMIN"]);
});

test("website logins never get the OTP time", async () => {
  const r = await run(event({ client: "guest-web", connection: "sms" }));
  assert.equal(r.accessClaims[MFA_TIME], undefined);
});
