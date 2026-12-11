// Tests for the post-login Action tenant/actions/guest-login/code.js (2.0-I6a; D-164, D-167, D-378, D-380).
// Run: npm test. fetch is replaced by a fake Management API; nothing leaves the machine.
import { test, beforeEach, afterEach } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
const action = require("../tenant/actions/guest-login/code.js");
const NS = "https://goldenhills/";
const SECRETS = { AUTH0_DOMAIN: "t.example", LINK_CLIENT_ID: "lid", LINK_CLIENT_SECRET: "lsecret" };
const MEMBER = { user_id: "sms|m1", phone_number: "+919876543212", app_metadata: { guest_id: "g-1", member_email: "asha@example.com" }, identities: [{ provider: "sms" }] };

function event({ client = "guest-web", connection = "google-oauth2", user = {} } = {}) {
  const base = connection === "sms"
    ? { user_id: "sms|m1", phone_number: "+919876543212", app_metadata: { guest_id: "g-1", member_email: "asha@example.com" },
        given_name: "Asha", family_name: "Rao", identities: [{ provider: "sms", user_id: "m1" }] }
    : { user_id: "google-oauth2|77", email: "Asha@Example.com", email_verified: true, given_name: "Asha", family_name: "Rao",
        app_metadata: {}, identities: [{ provider: "google-oauth2", user_id: "77" }] };
  return { client: { name: client }, connection: { name: connection }, secrets: SECRETS, session: { id: "sess-1" }, user: { ...base, ...user } };
}

function recorder() {
  const r = { denied: null, access: {}, id: {}, primary: null, cache: new Map() };
  r.api = {
    access: { deny: (m) => { r.denied = m; } },
    accessToken: { setCustomClaim: (k, v) => { r.access[k] = v; } },
    idToken: { setCustomClaim: (k, v) => { r.id[k] = v; } },
    authentication: { setPrimaryUser: (id) => { r.primary = id; } },
    cache: { get: (k) => (r.cache.has(k) ? { value: r.cache.get(k) } : undefined), set: (k, v) => { r.cache.set(k, v); } },
  };
  return r;
}

let calls, search, linkStatus, realFetch, realLog;
beforeEach(() => {
  calls = []; search = [MEMBER]; linkStatus = 201;
  realFetch = globalThis.fetch; realLog = console.log; console.log = () => {};
  globalThis.fetch = async (url, init = {}) => {
    calls.push({ url, method: init.method || "GET", body: init.body ? JSON.parse(init.body) : null });
    if (url.endsWith("/oauth/token")) return { ok: true, status: 200, json: async () => ({ access_token: "mgmt", expires_in: 86400 }) };
    if (url.includes("/api/v2/users?")) return { ok: true, status: 200, json: async () => search };
    if (url.endsWith("/identities")) return { ok: linkStatus < 300, status: linkStatus, json: async () => [] };
    throw new Error("unexpected " + url);
  };
});
afterEach(() => { globalThis.fetch = realFetch; console.log = realLog; });

async function run(e) { const r = recorder(); await action.onExecutePostLogin(e, r.api); return r; }

test("a member signing in with a WhatsApp code gets guest_id, phone and the stored email as claims", async () => {
  const r = await run(event({ connection: "sms" }));
  assert.equal(r.denied, null);
  assert.equal(r.access[NS + "guest_id"], "g-1");
  assert.equal(r.access[NS + "phone"], "+919876543212");
  assert.equal(r.access[NS + "email"], "asha@example.com");
  assert.equal(r.id[NS + "guest_id"], "g-1");
  assert.equal(r.access[NS + "sid"], "sess-1");
  assert.equal(calls.length, 0, "no Management API call for a code sign-in");
});

test("Google with a verified email equal to one member's email is linked to that member (D-164)", async () => {
  const r = await run(event());
  const linkCall = calls.find((c) => c.url.endsWith("/identities"));
  assert.ok(linkCall, "link requested");
  assert.match(linkCall.url, /users\/sms%7Cm1\/identities$/);
  assert.deepEqual(linkCall.body, { provider: "google-oauth2", user_id: "77" });
  assert.equal(r.primary, "sms|m1");
  assert.equal(r.access[NS + "guest_id"], "g-1", "the member's guest id, not a new guest");
  assert.equal(r.access[NS + "phone"], "+919876543212");
  assert.match(decodeURIComponent(calls.find((c) => c.url.includes("/users?")).url), /member_email:"asha@example.com"/);
});

test("Google with an UNVERIFIED email is never linked", async () => {
  const r = await run(event({ user: { email_verified: false } }));
  assert.equal(calls.length, 0);
  assert.equal(r.primary, null);
  assert.equal(r.access[NS + "guest_id"], undefined);
});

test("two members with the same email: no guess, no link", async () => {
  search = [MEMBER, { ...MEMBER, user_id: "sms|m2" }];
  const r = await run(event());
  assert.equal(r.primary, null);
  assert.ok(!calls.some((c) => c.url.endsWith("/identities")));
});

test("no matching member: an ordinary Google guest with its own claims", async () => {
  search = [];
  const r = await run(event());
  assert.equal(r.primary, null);
  assert.equal(r.access[NS + "email"], "asha@example.com");
  assert.equal(r.access[NS + "email_verified"], true);
});

test("a linking failure still lets the guest sign in (separate account)", async () => {
  linkStatus = 400;
  const r = await run(event());
  assert.equal(r.denied, null);
  assert.equal(r.primary, null);
});

test("an already linked Google sign-in is not searched again", async () => {
  const r = await run(event({ user: { user_id: "sms|m1", app_metadata: MEMBER.app_metadata,
    identities: [{ provider: "sms", user_id: "m1" }, { provider: "google-oauth2", user_id: "77" }] } }));
  assert.equal(calls.length, 0);
  assert.equal(r.access[NS + "guest_id"], "g-1");
});

test("the website refuses the staff database connection", async () => {
  const r = await run(event({ connection: "staff-db" }));
  assert.match(r.denied, /WhatsApp code or with Google/);
});

test("staff and machine logins are not touched", async () => {
  const r = await run(event({ client: "erp-web", connection: "staff-db" }));
  assert.equal(r.denied, null);
  assert.deepEqual(r.access, {});
});
