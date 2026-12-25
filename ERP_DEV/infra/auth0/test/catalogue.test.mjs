// tenant.yaml against the permission catalogue (2.2-R4 plan §3.4 item 4, D-427). Runs offline: reads both files only.
// The catalogue (services/erp-security/src/main/resources/erp/permission-catalog.json) is the one list of permissions;
// Auth0 must declare exactly those codes on erp-api, roles may only bundle them, and machine-only codes stay out of
// staff roles. The role-size rule (ADR-007 §7) stays in roles.test.mjs.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { load } from "../scripts/tenant-rules.mjs";

const here = dirname(fileURLToPath(import.meta.url));
// Keywords filled with dev values, as in roles.test.mjs; scopes and roles don't depend on them.
const DEV = {
  AUTH0_DOMAIN: "goldenhills-dev.us.auth0.com",
  ERP_WEB_URLS: ["http://localhost:5173/erp/"], ERP_WEB_ORIGINS: ["http://localhost:5173"],
  GUEST_WEB_URLS: ["http://localhost:3000/"], GUEST_WEB_ORIGINS: ["http://localhost:3000"],
};
const tenant = load(join(here, "..", "tenant", "tenant.yaml"), DEV);
const catalogue = JSON.parse(readFileSync(
  join(here, "..", "..", "..", "services", "erp-security", "src", "main", "resources", "erp", "permission-catalog.json"), "utf8"));

/** Every way tenant.yaml disagrees with the catalogue, as readable messages (empty when they agree). */
export function catalogueViolations(tenant, catalogue) {
  const out = [];
  const codes = new Set(catalogue.permissions.map((p) => p.code));
  const machineOnly = new Set(catalogue.permissions.filter((p) => p.machineOnly).map((p) => p.code));
  const erpApi = (tenant.resourceServers ?? []).find((r) => r.identifier === "erp-api");
  const declared = new Set((erpApi?.scopes ?? []).map((s) => s.value));
  for (const c of declared) if (!codes.has(c)) out.push(`erp-api declares ${c}, which is not in the catalogue`);
  for (const c of codes) if (!declared.has(c)) out.push(`catalogue code ${c} is not declared on erp-api`);
  for (const role of tenant.roles ?? []) {
    for (const p of role.permissions ?? []) {
      if (p.resource_server_identifier !== "erp-api") continue;
      if (!codes.has(p.permission_name)) out.push(`role ${role.name} holds ${p.permission_name}, which is not in the catalogue`);
      if (machineOnly.has(p.permission_name)) out.push(`role ${role.name} holds ${p.permission_name}, which is machine-only`);
    }
  }
  return out;
}

test("tenant.yaml and the permission catalogue agree", () => {
  assert.deepEqual(catalogueViolations(tenant, catalogue), []);
});

test("the machine-only permission is granted to a machine client, not a role", () => {
  const machineOnly = catalogue.permissions.filter((p) => p.machineOnly).map((p) => p.code);
  assert.deepEqual(machineOnly, ["guests.provision"]);
  const grants = (tenant.clientGrants ?? []).filter((g) => g.audience === "erp-api").flatMap((g) => g.scope ?? []);
  for (const c of machineOnly) assert.ok(grants.includes(c), `${c} has no client grant on erp-api`);
});

test("role-bundles.json in erp-security equals the role bundles in tenant.yaml (2.2-R6a, D-446)", () => {
  const shipped = JSON.parse(readFileSync(
    join(here, "..", "..", "..", "services", "erp-security", "src", "main", "resources", "erp", "role-bundles.json"), "utf8"));
  const fromFile = Object.fromEntries(shipped.roles.map((r) => [r.name, [...r.permissions].sort()]));
  const fromTenant = Object.fromEntries((tenant.roles ?? []).map((r) => [r.name,
    (r.permissions ?? []).filter((p) => p.resource_server_identifier === "erp-api").map((p) => p.permission_name).sort()]));
  assert.deepEqual(fromFile, fromTenant);
  assert.deepEqual(shipped.roles.map((r) => r.name), (tenant.roles ?? []).map((r) => r.name), "same order as tenant.yaml");
});

test("sensitive permissions are roles.assign, employees.manage and grants.manage; the only sensitive role is ADMIN (2.2-R6a D-440, 2.2-R6b D-453)", () => {
  const sensitive = catalogue.permissions.filter((p) => p.sensitive).map((p) => p.code).sort();
  assert.deepEqual(sensitive, ["employees.manage", "grants.manage", "roles.assign"]);
  const sensitiveRoles = (tenant.roles ?? [])
    .filter((r) => (r.permissions ?? []).some((p) => sensitive.includes(p.permission_name)))
    .map((r) => r.name).sort();
  assert.deepEqual(sensitiveRoles, ["ADMIN"]);
});

test("finds each kind of mismatch", () => {
  const cat = { permissions: [{ code: "a.read" }, { code: "m.call", machineOnly: true }] };
  const role = (name, ...perms) => ({ name, permissions: perms.map((p) => ({ permission_name: p, resource_server_identifier: "erp-api" })) });
  const api = (...codes) => ({ resourceServers: [{ identifier: "erp-api", scopes: codes.map((value) => ({ value })) }] });

  assert.deepEqual(catalogueViolations({ ...api("a.read", "m.call"), roles: [role("R", "a.read")] }, cat), []);
  assert.deepEqual(catalogueViolations({ ...api("a.read", "m.call", "a.typo"), roles: [] }, cat),
    ["erp-api declares a.typo, which is not in the catalogue"]);
  assert.deepEqual(catalogueViolations({ ...api("a.read"), roles: [] }, cat), ["catalogue code m.call is not declared on erp-api"]);
  assert.deepEqual(catalogueViolations({ ...api("a.read", "m.call"), roles: [role("R", "a.write")] }, cat),
    ["role R holds a.write, which is not in the catalogue"]);
  assert.deepEqual(catalogueViolations({ ...api("a.read", "m.call"), roles: [role("R", "m.call")] }, cat),
    ["role R holds m.call, which is machine-only"]);
});
