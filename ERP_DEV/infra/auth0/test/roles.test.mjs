// Role bundles in tenant.yaml (2.2-R2, ADR-007 §5 and §7). Runs offline: reads the file only.
import { test } from "node:test";
import assert from "node:assert/strict";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { load } from "../scripts/tenant-rules.mjs";

// Keywords filled with dev values, as in tenant-rules.test.mjs; roles and permissions don't depend on them.
const DEV = {
  AUTH0_DOMAIN: "goldenhills-dev.us.auth0.com",
  ERP_WEB_URLS: ["http://localhost:5173/erp/"], ERP_WEB_ORIGINS: ["http://localhost:5173"],
  GUEST_WEB_URLS: ["http://localhost:3000/"], GUEST_WEB_ORIGINS: ["http://localhost:3000"],
};
const tenant = load(join(dirname(fileURLToPath(import.meta.url)), "..", "tenant", "tenant.yaml"), DEV);
const erpApi = tenant.resourceServers.find((r) => r.identifier === "erp-api");
const declared = new Set(erpApi.scopes.map((s) => s.value));
const roles = Object.fromEntries(tenant.roles.map((r) => [r.name, (r.permissions ?? []).map((p) => p.permission_name)]));
const holders = (perm) => Object.keys(roles).filter((r) => roles[r].includes(perm)).sort();

test("every role permission is declared on erp-api", () => {
  for (const [role, perms] of Object.entries(roles)) {
    for (const p of perms) assert.ok(declared.has(p), `${role}: ${p} is not an erp-api permission`);
  }
});

test("Sales Performance permissions belong to ADMIN and SALES_ADMIN only (D-420, D-431)", () => {
  assert.deepEqual(holders("leads.report"), ["ADMIN", "SALES_ADMIN"]);
  assert.deepEqual(holders("memberships.report"), ["ADMIN", "SALES_ADMIN"]);
});

test("SALES_ADMIN = ADMIN's sales set without audit, employee/role management; plus manage_sales (2.2-R5, D-431)", () => {
  assert.deepEqual([...roles.SALES_ADMIN].sort(), ["employees.manage_sales", "employees.read", "leads.assign",
    "leads.read_assigned", "leads.read_queue", "leads.read_team", "leads.reassign", "leads.report",
    "memberships.read_all", "memberships.read_own", "memberships.register", "memberships.report", "memberships.verify"]);
  const adminOnly = roles.ADMIN.filter((p) => !roles.SALES_ADMIN.includes(p)).sort();
  assert.deepEqual(adminOnly, ["audit.read", "employees.manage", "grants.manage", "housekeeping.inspect", "housekeeping.tasks_complete", "roles.assign",
    "rooms.block", "rooms.configure", "rooms.read", "rooms.status_override", "rooms.status_update"]);   // rooms.*: 2.3-M2, D-465; status: 2.3-M3, D-469; block: 2.3-M4, D-476
});

test("MEMBERSHIP holds only membership read-all and verify (2.2-R5, D-432)", () => {
  assert.deepEqual([...roles.MEMBERSHIP].sort(), ["memberships.read_all", "memberships.verify"]);
});

test("employees.manage_sales belongs to SALES_ADMIN only; audit, employee and role management stay ADMIN-only (D-431, D-433)", () => {
  assert.deepEqual(holders("employees.manage_sales"), ["SALES_ADMIN"]);
  for (const p of ["audit.read", "employees.manage", "roles.assign"]) assert.deepEqual(holders(p), ["ADMIN"], p);
});

test("the housekeeping roles hold only their M5 permissions (2.3-M5, D-481; ADR-007 §5)", () => {
  assert.deepEqual([...roles.HOUSEKEEPING_SUPERVISOR].sort(), ["housekeeping.inspect", "housekeeping.tasks_complete", "rooms.read"]);
  assert.deepEqual([...roles.HOUSEKEEPER].sort(), ["housekeeping.tasks_complete", "housekeeping.tasks_read_own"]);
  assert.deepEqual(holders("housekeeping.tasks_read_own"), ["HOUSEKEEPER"]);
});

test("roles.request belongs to MANAGER only (2.2-R6a, D-441)", () => {
  assert.deepEqual(holders("roles.request"), ["MANAGER"]);
});

test("grants.manage belongs to ADMIN only (2.2-R6b, D-453)", () => {
  assert.deepEqual(holders("grants.manage"), ["ADMIN"]);
});

test("no role's permission list is over 4 KB, so its access token stays under the 6 KB budget (ADR-007 §7)", () => {
  for (const [role, perms] of Object.entries(roles)) {
    const bytes = Buffer.byteLength(JSON.stringify(perms));
    assert.ok(bytes <= 4096, `${role}: ${bytes} bytes of permissions`);
  }
});
