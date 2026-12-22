// Runs the Auth0 Deploy CLI against the tenant named in ERP_DEV/.env (2.0-I1, D-361).
//   npm run export   → writes the live tenant to ./export/ (git-ignored) to look at
//   npm run deploy   → applies ./tenant/tenant.yaml to the tenant (refused if it breaks a security rule, 2.0-I9a)
//   npm run drift    → exports the live tenant and lists where it differs from tenant.yaml (exit 1 if it does)
//   npm run drift -- --read-only-client
//                    → the same with the read-only drift-check app (AUTH0_DRIFT_CLIENT_ID / _SECRET), as GitHub Actions
//                      runs it every day (2.2-R5, D-435); exports only what drift compares, and refuses import/export
// Secrets come only from ERP_DEV/.env (AUTH0_DOMAIN, AUTH0_DEPLOY_CLIENT_ID, AUTH0_DEPLOY_CLIENT_SECRET) and are
// passed to the CLI as environment variables, never written to disk or printed.
import { spawnSync } from "node:child_process";
import { readFileSync, existsSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const root = resolve(here, "..");                       // ERP_DEV/infra/auth0
const envFile = resolve(root, "..", "..", ".env");      // ERP_DEV/.env
const mode = process.argv[2];
const readOnly = process.argv.slice(3).includes("--read-only-client");
if (!["export", "import", "drift"].includes(mode)) {
  console.error("usage: node scripts/run.mjs export|import|drift [--read-only-client]");
  process.exit(2);
}
// The drift app can only read; the deploy app is never used with it, and nothing but drift runs with it (D-435).
if (readOnly && mode !== "drift") {
  console.error("--read-only-client works only with drift");
  process.exit(2);
}

const env = { ...process.env };
if (existsSync(envFile)) {
  for (const raw of readFileSync(envFile, "utf8").split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith("#") || !line.includes("=")) continue;
    const i = line.indexOf("=");
    const key = line.slice(0, i).trim();
    if (!(key in process.env)) env[key] = line.slice(i + 1).trim().replace(/^"(.*)"$/, "$1");
  }
}
const credentialKeys = readOnly ? ["AUTH0_DRIFT_CLIENT_ID", "AUTH0_DRIFT_CLIENT_SECRET"] : ["AUTH0_DEPLOY_CLIENT_ID", "AUTH0_DEPLOY_CLIENT_SECRET"];
for (const k of ["AUTH0_DOMAIN", ...credentialKeys]) {
  if (!env[k]) {
    console.error(`${k} is missing: add it to ERP_DEV/.env (see .env.example and infra/auth0/README.md)`);
    process.exit(2);
  }
}

// Dev-only mock phone sender (D-382): the code would land in the Action log, so it is refused on any other tenant.
const DEV_DOMAIN = "goldenhills-dev.us.auth0.com";
const phoneMode = env.AUTH0_PHONE_MODE || "mock";
if (mode === "import" && phoneMode === "mock" && env.AUTH0_DOMAIN !== DEV_DOMAIN) {
  console.error(`AUTH0_PHONE_MODE=mock is allowed only on ${DEV_DOMAIN}; set AUTH0_PHONE_MODE=whatsapp and the WHATSAPP_* values`);
  process.exit(2);
}
// The guest-linking app's id and secret go straight from the tenant into the guest-login Action's secrets (D-380);
// they are never written to disk. On the very first deploy the app doesn't exist yet: deploy twice.
const linking = mode === "import" ? await appCredentials("guest-linking") : null;
// The Deploy CLI creates connections before the phone provider, but Auth0 refuses the "sms" connection while the
// tenant has no phone provider ("No phone provider configured", first I6a deploy). So the provider from tenant.yaml
// is created here first if the tenant has none; the CLI keeps it in step afterwards.
if (mode === "import") await ensurePhoneProvider();
if (mode === "import" && !linking) console.log("guest-linking app not found yet: run `npm run deploy` once more after this one");

const cliEnv = {
  ...env,
  AUTH0_CLIENT_ID: readOnly ? env.AUTH0_DRIFT_CLIENT_ID : env.AUTH0_DEPLOY_CLIENT_ID,
  AUTH0_CLIENT_SECRET: readOnly ? env.AUTH0_DRIFT_CLIENT_SECRET : env.AUTH0_DEPLOY_CLIENT_SECRET,
  // The read-only app has read: scopes for these types only (tenant.yaml drift-check grant); drift compares no others.
  ...(readOnly ? { AUTH0_INCLUDED_ONLY: JSON.stringify(["clients", "databases", "connections", "roles", "resourceServers", "actions"]) } : {}),
  // Never touch the app the CLI itself signs in with, or one bad file could lock us out of the tenant.
  AUTH0_EXCLUDED_CLIENTS: JSON.stringify(["deploy-cli"]),
  // Deletes only when asked for explicitly (AUTH0_ALLOW_DELETE=true in the shell, dev tenant only).
  AUTH0_ALLOW_DELETE: env.AUTH0_ALLOW_DELETE === "true" ? "true" : "false",
  AUTH0_KEYWORD_REPLACE_MAPPINGS: JSON.stringify(keywords(env, phoneMode, linking)),
};

// Security rules (no password grant, no wildcard or plain-http public URLs, brute-force protection, staff sign-up off)
// are checked on the filled-in file before anything reaches the tenant (2.0-I9a, SECURITY-TESTS §6).
const { load, ruleViolations, drift } = await import("./tenant-rules.mjs");
const tenantFile = join(root, "tenant", "tenant.yaml");
if (mode === "import") {
  const broken = ruleViolations(load(tenantFile, keywords(env, phoneMode, linking)));
  if (broken.length) { console.error("tenant.yaml breaks security rules, nothing deployed:\n- " + broken.join("\n- ")); process.exit(2); }
}

const cli = join(root, "node_modules", "auth0-deploy-cli", "lib", "index.js");
const args = mode === "import"
  ? [cli, "import", "--input_file", tenantFile]
  : [cli, "export", "--format=yaml", "--output_folder", join(root, "export")];
const r = spawnSync(process.execPath, args, { env: cliEnv, stdio: mode === "drift" ? ["inherit", "ignore", "inherit"] : "inherit", cwd: root });
if (r.status !== 0 || mode === "export") process.exit(r.status ?? 1);

if (mode === "drift") {
  // A manual edit in the Auth0 dashboard shows up here (2.0 §11 #2). Secrets are not compared and never printed.
  const yaml = (await import("js-yaml")).default;
  const live = yaml.load(readFileSync(join(root, "export", "tenant.yaml"), "utf8"));
  const diffs = drift(load(tenantFile, keywords(env, phoneMode, null)), live, join(root, "tenant"), join(root, "export"),
    { skipConnectionOptions: readOnly });
  if (readOnly) console.log("Not checked with the read-only app: connection options (brute-force protection, sign-up off); `npm run drift` with the deploy app checks them (D-438).");
  if (diffs.length) { console.error(`Drift on ${env.AUTH0_DOMAIN}:\n- ` + diffs.join("\n- ")); process.exit(1); }
  console.log(`No drift: ${env.AUTH0_DOMAIN} matches tenant.yaml (apps, connections, roles, APIs, action code).`);
  process.exit(0);
}

// After a deploy: make app ↔ connection match tenant.yaml (the Deploy CLI doesn't switch apps off) and check the plan.
const { enforce } = await import("./connections.mjs");
const tokenRes = await fetch(`https://${env.AUTH0_DOMAIN}/oauth/token`, {
  method: "POST", headers: { "Content-Type": "application/json" },
  body: JSON.stringify({ grant_type: "client_credentials", client_id: env.AUTH0_DEPLOY_CLIENT_ID,
    client_secret: env.AUTH0_DEPLOY_CLIENT_SECRET, audience: `https://${env.AUTH0_DOMAIN}/api/v2/` }),
});
if (!tokenRes.ok) { console.error("Could not get a Management API token for the connection check"); process.exit(1); }
try {
  await enforce({ domain: env.AUTH0_DOMAIN, token: (await tokenRes.json()).access_token, tenantFile: join(root, "tenant", "tenant.yaml") });
} catch (e) {
  console.error(String(e.message ?? e));
  process.exit(1);
}

async function ensurePhoneProvider() {
  const token = await managementToken();
  const api = `https://${env.AUTH0_DOMAIN}/api/v2/branding/phone/providers`;
  const list = await fetch(api, { headers: { Authorization: `Bearer ${token}` } });
  if (!list.ok) { console.error(`Could not read the phone provider (${list.status})`); process.exit(1); }
  if (((await list.json()).providers ?? []).length > 0) return;
  const r = await fetch(api, { method: "POST", headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ name: "custom", disabled: false, configuration: { delivery_methods: ["text"] }, credentials: {} }) });
  if (!r.ok) { console.error(`Could not create the phone provider (${r.status}) ${await r.text()}`); process.exit(1); }
  console.log("phone provider 'custom' created (first deploy on this tenant)");
}

async function managementToken() {
  const t = await fetch(`https://${env.AUTH0_DOMAIN}/oauth/token`, {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ grant_type: "client_credentials", client_id: env.AUTH0_DEPLOY_CLIENT_ID,
      client_secret: env.AUTH0_DEPLOY_CLIENT_SECRET, audience: `https://${env.AUTH0_DOMAIN}/api/v2/` }),
  });
  if (!t.ok) { console.error("Could not get a Management API token"); process.exit(1); }
  return (await t.json()).access_token;
}

/** client_id + client_secret of an app on the tenant (deploy-cli's Management API token), or null if it doesn't exist. */
async function appCredentials(name) {
  const token = await managementToken();
  const r = await fetch(`https://${env.AUTH0_DOMAIN}/api/v2/clients?fields=name,client_id,client_secret&include_fields=true`,
    { headers: { Authorization: `Bearer ${token}` } });
  if (!r.ok) { console.error(`Could not read the apps (${r.status})`); process.exit(1); }
  const app = (await r.json()).find((c) => c.name === name);
  return app ? { id: app.client_id, secret: app.client_secret } : null;
}

/**
 * Values that differ per tenant (dev / staging / prod): @@NAME@@ (lists) and ##NAME## (strings) in tenant.yaml.
 * Lists are comma-separated in .env. Action secrets that are not set become "unset" (Auth0 refuses empty values).
 */
function keywords(e, phoneMode, linking) {
  const secret = (v) => (v && String(v).trim()) || "unset";
  const list = (name, fallback) => (e[name] || fallback).split(",").map((x) => x.trim()).filter(Boolean);
  return {
    // String keyword (##AUTH0_DOMAIN##): the Management API audience is https://<domain>/api/v2/.
    AUTH0_DOMAIN: e.AUTH0_DOMAIN,
    // Staff ERP: sign-in callback and logout return URLs (the app lives under /erp/), and the browser origins.
    ERP_WEB_URLS: list("AUTH0_ERP_WEB_URLS", "http://localhost:5173/erp/,http://localhost:8088/erp/"),
    ERP_WEB_ORIGINS: list("AUTH0_ERP_WEB_ORIGINS", "http://localhost:5173,http://localhost:8088"),
    // Website: the exact member pages are added in 2.0-I6.
    GUEST_WEB_URLS: list("AUTH0_GUEST_WEB_URLS", "http://localhost:3000/,http://localhost:8088/"),
    GUEST_WEB_ORIGINS: list("AUTH0_GUEST_WEB_ORIGINS", "http://localhost:3000,http://localhost:8088"),
    // phone-sender Action (D-381, D-382): "mock" (dev only) or "whatsapp" with the Meta values below.
    PHONE_MODE: phoneMode,
    DEV_TENANT_ID: DEV_DOMAIN.split(".")[0],
    WHATSAPP_PHONE_NUMBER_ID: secret(phoneMode === "whatsapp" ? e.WHATSAPP_PHONE_NUMBER_ID : ""),
    WHATSAPP_ACCESS_TOKEN: secret(phoneMode === "whatsapp" ? e.WHATSAPP_ACCESS_TOKEN : ""),
    WHATSAPP_OTP_TEMPLATE: secret(e.WHATSAPP_OTP_TEMPLATE),
    WHATSAPP_OTP_TEMPLATE_LANG: secret(e.WHATSAPP_OTP_TEMPLATE_LANG),
    WHATSAPP_API_VERSION: secret(e.WHATSAPP_API_VERSION),
    // guest-login Action → guest-linking app (read from the tenant above, never from disk).
    GUEST_LINKING_CLIENT_ID: secret(linking?.id),
    GUEST_LINKING_CLIENT_SECRET: secret(linking?.secret),
  };
}
