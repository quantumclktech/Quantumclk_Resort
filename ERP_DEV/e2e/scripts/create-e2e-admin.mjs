// Creates the dedicated E2E Admin on the Auth0 DEV tenant (2.0-I9a, D-403, D-407). Dev only, safe to run again.
// With --second it creates the second E2E Admin (e2e.admin2, E2E_ADMIN2_*) that approves four-eyes requests in the
// browser test (2.2-R6a, D-445): one Administrator can't approve their own request (D-444).
//
// Same steps as access-service's first-ADMIN bootstrap (Auth0Admin + EmployeeService), done from here because the
// bootstrap only runs while no ADMIN exists and the ERP itself creates only Sales Executives (D-138):
//   1. Auth0 staff-db user with a random password nobody knows, erp_status INVITED      (access-service's Auth0 app)
//   2. Auth0 role ADMIN
//   3. ERP employee row (ADMIN, INVITED), main department ADMIN (2.2-R3; the sync job copies it to Auth0
//      app_metadata.erp_scope) + audit rows, actor E2E_SETUP                            (access_db, through Docker)
//   4. one-time 72-hour setup link, emailed to the local Mailpit (never printed)        (http://localhost:8025)
// Then a person opens the email in Mailpit, sets the password, scans the QR code and copies the setup key into
// ERP_DEV/.env as E2E_ADMIN_PASSWORD and E2E_ADMIN_TOTP_SECRET, or E2E_ADMIN2_* with --second (see ../README.md).
import { randomBytes, randomUUID } from "node:crypto";
import { spawnSync } from "node:child_process";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { DEV_TENANT, loadEnv, need } from "../lib/env.mjs";

const env = loadEnv();
const domain = need(env, "AUTH0_DOMAIN");
if (domain !== DEV_TENANT) {
  console.error(`Refused: the E2E Admin is created only on ${DEV_TENANT}, and AUTH0_DOMAIN is another tenant (D-407).`);
  process.exit(2);
}
const second = process.argv.includes("--second");
const ENV = second ? "E2E_ADMIN2" : "E2E_ADMIN";
const admin = second ? {
  email: (env.E2E_ADMIN2_EMAIL || "e2e.admin2@goldenhills.local").toLowerCase(),
  username: "e2e.admin2",
  mobile: env.E2E_ADMIN2_MOBILE || "+919000000002",
  firstName: "E2E",
  lastName: "Admin Two",
} : {
  email: (env.E2E_ADMIN_EMAIL || "e2e.admin@goldenhills.local").toLowerCase(),
  username: "e2e.admin",
  mobile: env.E2E_ADMIN_MOBILE || "+919000000001",
  firstName: "E2E",
  lastName: "Admin",
};
const erpUrl = (env.ERP_WEB_URL_E2E || "http://localhost:5173/erp/").replace(/\/?$/, "/");
const mailpit = env.MAILPIT_URL || "http://localhost:8025";
const api = `https://${domain}/api/v2`;
const NIL = "00000000-0000-0000-0000-000000000000";

const token = await managementToken();

// 1. Auth0 user (reused if an earlier run created it).
let userId = (await call("GET", `/users-by-email?email=${encodeURIComponent(admin.email)}`))
  .map((u) => u.user_id).find((id) => id.startsWith("auth0|"));
if (!userId) {
  userId = (await call("POST", "/users", {
    connection: "staff-db", email: admin.email, given_name: admin.firstName, family_name: admin.lastName,
    name: `${admin.firstName} ${admin.lastName}`, password: randomBytes(24).toString("base64url") + "aA1!",
    email_verified: false, verify_email: false, app_metadata: { erp_status: "INVITED" },
  })).user_id;
  console.log(`Auth0 user created for ${admin.email}`);
} else {
  console.log(`Auth0 user for ${admin.email} already exists: reused`);
}

// 2. ADMIN role.
const role = (await call("GET", "/roles?name_filter=ADMIN")).find((r) => r.name === "ADMIN");
if (!role) throw new Error("Role ADMIN not found on the tenant: run `npm run deploy` in infra/auth0 first");
await call("POST", `/users/${encodeURIComponent(userId)}/roles`, { roles: [role.id] });

// 3. ERP employee row + main department ADMIN + audit (only if missing).
const why = second ? "Second E2E test admin (D-407, D-445)" : "E2E test admin (D-407)";
const q = (s) => `'${String(s).replace(/'/g, "''")}'`;
const existing = psql(`SELECT id || '|' || coalesce(idp_subject, '') FROM employee WHERE email = ${q(admin.email)};`).trim();
if (existing) {
  const [, subject] = existing.split("|");
  if (subject && subject !== userId) throw new Error(`The ERP row for ${admin.email} is linked to another Auth0 user: fix by hand`);
  if (!subject) psql(`UPDATE employee SET idp_subject = ${q(userId)}, updated_at = now() WHERE email = ${q(admin.email)};`);
  console.log("ERP employee row already exists: reused");
} else {
  const id = randomUUID();
  psql(`BEGIN;
INSERT INTO employee (id, first_name, last_name, email, username, mobile_e164, job_role, whatsapp_opt_in, status,
                      created_by, updated_by, created_at, updated_at, version, idp_subject, invite_sent_at)
VALUES (${q(id)}, ${q(admin.firstName)}, ${q(admin.lastName)}, ${q(admin.email)}, ${q(admin.username)}, ${q(admin.mobile)},
        'ADMIN', false, 'INVITED', ${q(NIL)}, ${q(NIL)}, now(), now(), 0, ${q(userId)}, now());
INSERT INTO employee_assignment (id, employee_id, property_id, department_id, is_primary, assigned_at)
  SELECT gen_random_uuid(), ${q(id)}, d.property_id, d.id, true, now() FROM department d WHERE d.code = 'ADMIN';
UPDATE employee SET scope_changed_at = now() WHERE id = ${q(id)};
INSERT INTO audit_event (id, occurred_at, actor_label, action, entity_type, entity_id, after_json, reason, outcome) VALUES
  (gen_random_uuid(), now(), 'E2E_SETUP', 'EMPLOYEE_CREATED', 'EMPLOYEE', ${q(id)}, '{"jobRole":"ADMIN","primaryDepartment":"ADMIN"}', ${q(why)}, 'SUCCESS'),
  (gen_random_uuid(), now(), 'E2E_SETUP', 'EMPLOYEE_INVITED', 'EMPLOYEE', ${q(id)}, '{"status":"INVITED"}', ${q(why)}, 'SUCCESS');
COMMIT;`);
  console.log("ERP employee row created (ADMIN, INVITED)");
}

// 4. Setup link → Mailpit. The link is a one-time credential: it goes into the email only.
const back = `${erpUrl}?login_hint=${encodeURIComponent(admin.email)}`;
const ticket = (await call("POST", "/tickets/password-change",
  { user_id: userId, result_url: back, ttl_sec: 259200, mark_email_as_verified: true })).ticket;
const sent = await fetch(`${mailpit}/api/v1/send`, {
  method: "POST", headers: { "Content-Type": "application/json" },
  body: JSON.stringify({
    From: { Email: "no-reply@goldenhills.local", Name: "Golden Hills ERP (E2E setup)" },
    To: [{ Email: admin.email, Name: `${admin.firstName} ${admin.lastName}` }],
    Subject: `${admin.firstName} ${admin.lastName}: set your password`,
    Text: `Set the ${admin.firstName} ${admin.lastName} password (link works once, 72 hours):\n\n${ticket}\n\n`
      + "Then sign in at the ERP as Sales Admin, scan the QR code, and copy the setup key ('Trouble scanning?') into "
      + `ERP_DEV/.env as ${ENV}_TOTP_SECRET, with the password as ${ENV}_PASSWORD.\n`,
  }),
});
if (!sent.ok) throw new Error(`Mailpit refused the email (${sent.status}); is the compose stack up?`);
console.log(`Setup email sent to Mailpit: open ${mailpit} and follow it. Nothing secret was printed.`);

async function managementToken() {
  const r = await fetch(`https://${domain}/oauth/token`, {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ grant_type: "client_credentials", client_id: need(env, "AUTH0_ACCESS_SVC_CLIENT_ID"),
      client_secret: need(env, "AUTH0_ACCESS_SVC_CLIENT_SECRET"), audience: `https://${domain}/api/v2/` }),
  });
  if (!r.ok) throw new Error(`Could not get a Management API token (${r.status})`);
  return (await r.json()).access_token;
}

async function call(method, path, body) {
  const r = await fetch(api + path, {
    method, headers: { Authorization: `Bearer ${token}`, ...(body ? { "Content-Type": "application/json" } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (!r.ok) throw new Error(`Auth0 ${method} ${path.split("?")[0]} → ${r.status} ${(await r.text()).slice(0, 200)}`);
  return r.status === 204 || r.headers.get("content-length") === "0" ? null : r.json().catch(() => null);
}

function psql(sql) {
  const devRoot = resolve(dirname(fileURLToPath(import.meta.url)), "..", "..");
  const r = spawnSync("docker", ["compose", "--env-file", resolve(devRoot, ".env"), "-f", resolve(devRoot, "infra", "docker-compose.yml"),
    "exec", "-T", "postgres", "psql", "-U", "postgres", "-d", "access_db", "-v", "ON_ERROR_STOP=1", "-At", "-q"],
  { input: sql, encoding: "utf8" });
  if (r.status !== 0) throw new Error(`Database step failed: ${(r.stderr || "").trim().slice(0, 300)}`);
  return r.stdout;
}
