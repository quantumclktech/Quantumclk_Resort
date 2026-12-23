// The read-only drift-check app (2.2-R5 slice 5, D-435). It runs in GitHub Actions, so it must never be able to change
// the tenant or read app secrets. Runs offline: reads tenant.yaml and starts run.mjs only where it stops before any call.
import { test } from "node:test";
import assert from "node:assert/strict";
import { spawnSync } from "node:child_process";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { load } from "../scripts/tenant-rules.mjs";

const here = dirname(fileURLToPath(import.meta.url));
const DEV = {
  AUTH0_DOMAIN: "goldenhills-dev.us.auth0.com",
  ERP_WEB_URLS: ["http://localhost:5173/erp/"], ERP_WEB_ORIGINS: ["http://localhost:5173"],
  GUEST_WEB_URLS: ["http://localhost:3000/"], GUEST_WEB_ORIGINS: ["http://localhost:3000"],
};
const tenant = load(join(here, "..", "tenant", "tenant.yaml"), DEV);
const app = tenant.clients.find((c) => c.name === "drift-check");
const grants = tenant.clientGrants.filter((g) => g.client_id === "drift-check");

test("drift-check is a machine app with the client-credentials grant only", () => {
  assert.ok(app, "drift-check is missing from tenant.yaml");
  assert.equal(app.app_type, "non_interactive");
  assert.deepEqual(app.grant_types, ["client_credentials"]);
});

test("drift-check may only read the Management API, and never app secrets", () => {
  assert.equal(grants.length, 1, "one grant, on the Management API only (none on erp-api or guest-api)");
  assert.equal(grants[0].audience, "https://goldenhills-dev.us.auth0.com/api/v2/");
  assert.ok(grants[0].scope.length > 0);
  for (const s of grants[0].scope) assert.match(s, /^read:/, `${s} is not a read scope`);
  assert.ok(!grants[0].scope.includes("read:client_keys"), "read:client_keys would expose every app's secret");
});

test("drift-check covers what the drift check compares", () => {
  for (const s of ["read:clients", "read:connections", "read:roles", "read:resource_servers", "read:actions"]) {
    assert.ok(grants[0].scope.includes(s), `missing ${s}`);
  }
});

test("drift-check is enabled for no sign-in connection", () => {
  for (const c of [...(tenant.databases ?? []), ...(tenant.connections ?? [])]) {
    assert.ok(!(c.enabled_clients ?? []).includes("drift-check"), `${c.name} lists drift-check`);
  }
});

test("run.mjs with --read-only-client refuses anything but drift, before any network call", () => {
  for (const mode of ["import", "export"]) {
    const r = spawnSync(process.execPath, [join(here, "..", "scripts", "run.mjs"), mode, "--read-only-client"],
      { encoding: "utf8", env: { PATH: process.env.PATH } });
    assert.equal(r.status, 2, `${mode}: ${r.stderr}`);
    assert.match(r.stderr, /--read-only-client works only with drift/);
  }
});

test("run.mjs drift --read-only-client asks for the drift app's credentials, not the deploy app's", () => {
  const r = spawnSync(process.execPath, [join(here, "..", "scripts", "run.mjs"), "drift", "--read-only-client"],
    { encoding: "utf8", env: { PATH: process.env.PATH, AUTH0_DOMAIN: "goldenhills-dev.us.auth0.com",
      AUTH0_DEPLOY_CLIENT_ID: "x", AUTH0_DEPLOY_CLIENT_SECRET: "y", AUTH0_DRIFT_CLIENT_ID: "", AUTH0_DRIFT_CLIENT_SECRET: "" } });
  assert.equal(r.status, 2, r.stderr);
  assert.match(r.stderr, /AUTH0_DRIFT_CLIENT_ID is missing/);
});

// Without read:connections_options Auth0 leaves connection options out of the export; that scope would also reveal
// connection secrets, so the read-only check skips the option fields and says so (Ashish 2026-12-22, D-438).
test("drift can skip connection options, and only them, for the read-only app", async () => {
  const { drift } = await import("../scripts/tenant-rules.mjs");
  const wanted = { databases: [{ name: "staff-db", enabled_clients: ["erp-web"], options: { brute_force_protection: true, disable_signup: true } }] };
  const live = { databases: [{ name: "staff-db", enabled_clients: ["erp-web"], options: {} }] };
  assert.equal(drift(wanted, live, here, here).length, 2);
  assert.deepEqual(drift(wanted, live, here, here, { skipConnectionOptions: true }), []);
  const moved = { databases: [{ name: "staff-db", enabled_clients: ["erp-web", "guest-web"], options: {} }] };
  assert.equal(drift(wanted, moved, here, here, { skipConnectionOptions: true }).length, 1);   // app links still checked
});
