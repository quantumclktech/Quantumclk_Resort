// Tests for scripts/tenant-rules.mjs: the security rules every deploy must pass, and the drift check (2.0-I9a,
// SECURITY-TESTS §2 and §6).
import { test } from "node:test";
import assert from "node:assert/strict";
import { mkdtempSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { badUrl, drift, load, resolve, ruleViolations } from "../scripts/tenant-rules.mjs";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const DEV = {
  AUTH0_DOMAIN: "goldenhills-dev.us.auth0.com",
  ERP_WEB_URLS: ["http://localhost:5173/erp/", "http://localhost:8088/erp/"],
  ERP_WEB_ORIGINS: ["http://localhost:5173", "http://localhost:8088"],
  GUEST_WEB_URLS: ["http://localhost:3000/", "http://localhost:8088/"],
  GUEST_WEB_ORIGINS: ["http://localhost:3000", "http://localhost:8088"],
};
const real = () => load(join(root, "tenant", "tenant.yaml"), DEV);

test("the real tenant.yaml passes every security rule with the dev URLs", () => {
  assert.deepEqual(ruleViolations(real()), []);
});

test("the real tenant.yaml also passes with https VPS and ngrok URLs (D-143)", () => {
  const vps = { ...DEV, ERP_WEB_URLS: ["https://erp.example.in/erp/", "https://abc.ngrok-free.dev/erp/"], ERP_WEB_ORIGINS: ["https://erp.example.in"] };
  assert.deepEqual(ruleViolations(load(join(root, "tenant", "tenant.yaml"), vps)), []);
});

test("no password, implicit or other grant: browser apps code + refresh, services client_credentials", () => {
  const t = real();
  t.clients.find((c) => c.name === "erp-web").grant_types.push("password");
  t.clients.find((c) => c.name === "guest-web").grant_types = ["implicit"];
  t.clients.find((c) => c.name === "access-service").grant_types.push("authorization_code");
  const broken = ruleViolations(t);
  assert.equal(broken.length, 3);
  assert.match(broken[0], /erp-web: grant types .*password/);
});

test("a browser app with a client secret is refused", () => {
  const t = real();
  t.clients.find((c) => c.name === "guest-web").token_endpoint_auth_method = "client_secret_post";
  assert.match(ruleViolations(t)[0], /guest-web: a browser app must not hold a client secret/);
});

test("sign-in URLs: https, or http only on this machine, never a wildcard", () => {
  for (const ok of ["https://erp.example.in/erp/", "http://localhost:5173/erp/", "http://127.0.0.1:8088"]) assert.equal(badUrl(ok), false, ok);
  for (const bad of ["http://erp.example.in/erp/", "https://*.ngrok-free.dev", "*", "javascript:alert(1)", "not a url", 42]) assert.equal(badUrl(bad), true, String(bad));
  const t = load(join(root, "tenant", "tenant.yaml"), { ...DEV, GUEST_WEB_URLS: ["https://*.example.in/"] });
  assert.match(ruleViolations(t)[0], /guest-web.callbacks: "https:\/\/\*\.example\.in\/"/);
});

test("brute-force protection on for staff and WhatsApp-code sign-in; staff self sign-up off", () => {
  const t = real();
  t.databases[0].options.brute_force_protection = false;
  t.databases[0].options.disable_signup = false;
  t.connections.find((c) => c.strategy === "sms").options.brute_force_protection = false;
  assert.deepEqual(ruleViolations(t), [
    "staff-db: brute-force protection must be on",
    "staff-db: self sign-up must be off (the ERP creates employees)",
    "sms: brute-force protection must be on",
  ]);
});

test("keywords fill lists as YAML lists and strings in place", () => {
  assert.equal(resolve("a: @@L@@\nb: ##S##", { L: ["x", "y"], S: "z" }), 'a: ["x","y"]\nb: z');
});

// Drift: a copy of the file stands in for the live export; each change below is a dashboard edit to catch.
function liveCopy() {
  const dir = mkdtempSync(join(tmpdir(), "drift-"));
  const t = real();
  for (const a of t.actions) {
    mkdirSync(join(dir, "actions", a.name), { recursive: true });
    writeFileSync(join(dir, a.code), readCode(a));
  }
  return { dir, t };
}
const readCode = (a) => readFileSync(join(root, "tenant", a.code), "utf8").replace(/\n/g, "\r\n"); // line endings don't count

test("no drift when the tenant matches the file", () => {
  const { dir, t } = liveCopy();
  assert.deepEqual(drift(real(), t, join(root, "tenant"), dir), []);
});

test("drift: Google switched on for the staff app, a callback added, a permission given, an action edited", () => {
  const { dir, t } = liveCopy();
  t.connections.find((c) => c.name === "google-oauth2").enabled_clients.push("erp-web");
  t.clients.find((c) => c.name === "erp-web").callbacks.push("https://evil.example/");
  t.roles.find((r) => r.name === "SALES_EXECUTIVE").permissions.push({ permission_name: "employees.manage", resource_server_identifier: "erp-api" });
  t.roles.push({ name: "SUPERUSER", permissions: [] });
  t.clients.push({ name: "dashboard-test-app" });
  writeFileSync(join(dir, "actions", "staff-login", "code.js"), "exports.onExecutePostLogin = async () => {};");
  const d = drift(real(), t, join(root, "tenant"), dir);
  assert.equal(d.length, 6, d.join("\n"));
  assert.ok(d.some((x) => x.startsWith("connection google-oauth2.enabled_clients")));
  assert.ok(d.some((x) => x.startsWith("app erp-web.callbacks")));
  assert.ok(d.some((x) => x.startsWith("role SALES_EXECUTIVE: permissions differ")));
  assert.ok(d.includes("role SUPERUSER: on the tenant but not in tenant.yaml"));
  assert.ok(d.includes("app dashboard-test-app: on the tenant but not in tenant.yaml"));
  assert.ok(d.includes("action staff-login: live code differs from tenant/actions/staff-login/code.js"));
});

test("drift: brute-force protection switched off and an app missing on the tenant", () => {
  const { dir, t } = liveCopy();
  t.databases[0].options.brute_force_protection = false;
  t.clients = t.clients.filter((c) => c.name !== "guest-linking");
  const d = drift(real(), t, join(root, "tenant"), dir);
  assert.deepEqual(d.sort(), ["app guest-linking: missing on the tenant", "connection staff-db.brute_force_protection: file true, tenant false"]);
});
