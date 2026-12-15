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

test("Sales Performance permissions belong to ADMIN only until SALES_ADMIN exists (D-420)", () => {
  assert.deepEqual(holders("leads.report"), ["ADMIN"]);
  assert.deepEqual(holders("memberships.report"), ["ADMIN"]);
});

test("no role's permission list is over 4 KB, so its access token stays under the 6 KB budget (ADR-007 §7)", () => {
  for (const [role, perms] of Object.entries(roles)) {
    const bytes = Buffer.byteLength(JSON.stringify(perms));
    assert.ok(bytes <= 4096, `${role}: ${bytes} bytes of permissions`);
  }
});
