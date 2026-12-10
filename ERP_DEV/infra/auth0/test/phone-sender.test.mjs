// Tests for the custom phone provider Action tenant/actions/phone-sender/code.js (2.0-I6a; D-381, D-382).
// Run: npm test. fetch and console.log are replaced per test; nothing leaves the machine.
import { test, beforeEach, afterEach } from "node:test";
import assert from "node:assert/strict";
import { createRequire } from "node:module";

const require = createRequire(import.meta.url);
const action = require("../tenant/actions/phone-sender/code.js");

const WA = {
  PHONE_MODE: "whatsapp", DEV_TENANT_ID: "goldenhills-dev", WHATSAPP_PHONE_NUMBER_ID: "111",
  WHATSAPP_ACCESS_TOKEN: "tok", WHATSAPP_OTP_TEMPLATE: "gh_login_code", WHATSAPP_OTP_TEMPLATE_LANG: "en_US",
  WHATSAPP_API_VERSION: "unset",
};
const MOCK = { ...WA, PHONE_MODE: "mock", WHATSAPP_ACCESS_TOKEN: "unset" };

function event({ secrets = WA, tenant = "goldenhills-dev", type = "otp_verify", code = "123456" } = {}) {
  return { tenant: { id: tenant }, secrets, notification: { message_type: type, recipient: "+919876543212", code, delivery_method: "text", as_text: `Your code is ${code}` } };
}

let calls, logs, realFetch, realLog, reply;
beforeEach(() => {
  calls = []; logs = []; reply = { ok: true, status: 200, text: async () => "{}" };
  realFetch = globalThis.fetch; realLog = console.log;
  globalThis.fetch = async (url, init) => { calls.push({ url, init, body: JSON.parse(init.body) }); return reply; };
  console.log = (m) => logs.push(String(m));
});
afterEach(() => { globalThis.fetch = realFetch; console.log = realLog; });

test("whatsapp: the code goes out as the authentication template (body + copy-code button)", async () => {
  await action.onExecuteCustomPhoneProvider(event());
  assert.equal(calls.length, 1);
  assert.equal(calls[0].url, "https://graph.facebook.com/v23.0/111/messages");
  assert.equal(calls[0].init.headers.Authorization, "Bearer tok");
  const b = calls[0].body;
  assert.equal(b.to, "919876543212");
  assert.equal(b.template.name, "gh_login_code");
  assert.equal(b.template.language.code, "en_US");
  assert.deepEqual(b.template.components[0].parameters, [{ type: "text", text: "123456" }]);
  assert.equal(b.template.components[1].sub_type, "url");
  assert.ok(!logs.join(" ").includes("123456"), "the code is never logged in whatsapp mode");
  assert.ok(!logs.join(" ").includes("9876543212"), "the full number is never logged");
});

test("whatsapp: Meta refusing the message fails the delivery (Auth0 shows the error)", async () => {
  reply = { ok: false, status: 400, text: async () => '{"error":{"message":"Template name does not exist"}}' };
  await assert.rejects(action.onExecuteCustomPhoneProvider(event()), /WhatsApp refused the message \(400\).*Template name/);
});

test("whatsapp: notices without a code (blocked account) are skipped, not sent", async () => {
  await action.onExecuteCustomPhoneProvider(event({ type: "blocked_account", code: undefined }));
  assert.equal(calls.length, 0);
});

test("whatsapp: a missing secret is an error, not a silent drop", async () => {
  await assert.rejects(action.onExecuteCustomPhoneProvider(event({ secrets: { ...WA, WHATSAPP_ACCESS_TOKEN: "unset" } })), /WHATSAPP_ACCESS_TOKEN is missing/);
});

test("mock: on the dev tenant the code is logged and nothing is sent", async () => {
  await action.onExecuteCustomPhoneProvider(event({ secrets: MOCK }));
  assert.equal(calls.length, 0);
  assert.match(logs[0], /DEV ONLY.*\+91 98\*+12: code 123456/);
});

test("mock: refused on any other tenant (a code must never reach a production log)", async () => {
  await assert.rejects(action.onExecuteCustomPhoneProvider(event({ secrets: MOCK, tenant: "goldenhills-prod" })), /only on the dev tenant/);
  assert.equal(logs.length, 0);
});

test("an unknown mode is an error", async () => {
  await assert.rejects(action.onExecuteCustomPhoneProvider(event({ secrets: { ...WA, PHONE_MODE: "" } })), /unknown PHONE_MODE/);
});
