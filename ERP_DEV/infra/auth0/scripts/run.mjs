// Runs the Auth0 Deploy CLI against the tenant named in ERP_DEV/.env (2.0-I1, D-361).
//   npm run export   → writes the live tenant to ./export/ (git-ignored) to look at
//   npm run deploy   → applies ./tenant/tenant.yaml to the tenant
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
if (!["export", "import"].includes(mode)) {
  console.error("usage: node scripts/run.mjs export|import");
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
for (const k of ["AUTH0_DOMAIN", "AUTH0_DEPLOY_CLIENT_ID", "AUTH0_DEPLOY_CLIENT_SECRET"]) {
  if (!env[k]) {
    console.error(`${k} is missing: add it to ERP_DEV/.env (see .env.example and infra/auth0/README.md)`);
    process.exit(2);
  }
}

const cliEnv = {
  ...env,
  AUTH0_CLIENT_ID: env.AUTH0_DEPLOY_CLIENT_ID,
  AUTH0_CLIENT_SECRET: env.AUTH0_DEPLOY_CLIENT_SECRET,
  // Never touch the app the CLI itself signs in with, or one bad file could lock us out of the tenant.
  AUTH0_EXCLUDED_CLIENTS: JSON.stringify(["deploy-cli"]),
  // Deletes only when asked for explicitly (AUTH0_ALLOW_DELETE=true in the shell, dev tenant only).
  AUTH0_ALLOW_DELETE: env.AUTH0_ALLOW_DELETE === "true" ? "true" : "false",
  AUTH0_KEYWORD_REPLACE_MAPPINGS: JSON.stringify(keywords(env)),
};

const cli = join(root, "node_modules", "auth0-deploy-cli", "lib", "index.js");
const args = mode === "export"
  ? [cli, "export", "--format=yaml", "--output_folder", join(root, "export")]
  : [cli, "import", "--input_file", join(root, "tenant", "tenant.yaml")];
const r = spawnSync(process.execPath, args, { env: cliEnv, stdio: "inherit", cwd: root });
if (r.status !== 0 || mode !== "import") process.exit(r.status ?? 1);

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

/** Values that differ per tenant (dev / staging / prod), written as @@NAME@@ (lists) in tenant.yaml. Comma-separated in .env. */
function keywords(e) {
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
  };
}
