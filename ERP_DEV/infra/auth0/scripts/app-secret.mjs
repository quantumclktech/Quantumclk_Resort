// Writes a machine app's client id and secret from the Auth0 tenant into ERP_DEV/.env, without printing them
// (D-371, D-380). Usage: node scripts/app-secret.mjs <app name> <ENV_PREFIX>
//   e.g. node scripts/app-secret.mjs guest-service AUTH0_GUEST_SVC  → AUTH0_GUEST_SVC_CLIENT_ID / _CLIENT_SECRET
// Existing lines with those names are replaced; every other line of .env stays as it is.
import { readFileSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const [app, prefix] = process.argv.slice(2);
if (!app || !/^[A-Z0-9_]+$/.test(prefix ?? "")) {
  console.error("usage: node scripts/app-secret.mjs <app name> <ENV_PREFIX>");
  process.exit(2);
}
const envFile = resolve(dirname(fileURLToPath(import.meta.url)), "..", "..", "..", ".env");
const text = readFileSync(envFile, "utf8");
const env = Object.fromEntries(text.split(/\r?\n/).filter((l) => /^[A-Z0-9_]+=/.test(l))
  .map((l) => [l.slice(0, l.indexOf("=")), l.slice(l.indexOf("=") + 1).trim()]));

const t = await fetch(`https://${env.AUTH0_DOMAIN}/oauth/token`, {
  method: "POST", headers: { "Content-Type": "application/json" },
  body: JSON.stringify({ grant_type: "client_credentials", client_id: env.AUTH0_DEPLOY_CLIENT_ID,
    client_secret: env.AUTH0_DEPLOY_CLIENT_SECRET, audience: `https://${env.AUTH0_DOMAIN}/api/v2/` }),
});
if (!t.ok) { console.error("Could not get a Management API token"); process.exit(1); }
const r = await fetch(`https://${env.AUTH0_DOMAIN}/api/v2/clients?fields=name,client_id,client_secret&include_fields=true`,
  { headers: { Authorization: `Bearer ${(await t.json()).access_token}` } });
const found = (await r.json()).find((c) => c.name === app);
if (!found) { console.error(`No app named ${app} on ${env.AUTH0_DOMAIN}: run npm run deploy first`); process.exit(1); }

const values = { [`${prefix}_CLIENT_ID`]: found.client_id, [`${prefix}_CLIENT_SECRET`]: found.client_secret };
const eol = text.includes("\r\n") ? "\r\n" : "\n";
let lines = text.split(/\r?\n/).filter((l) => !Object.keys(values).some((k) => l.startsWith(k + "=")));
while (lines.length && lines[lines.length - 1] === "") lines.pop();
lines = [...lines, ...Object.entries(values).map(([k, v]) => `${k}=${v}`), ""];
writeFileSync(envFile, lines.join(eol));
console.log(`${Object.keys(values).join(", ")} written to ERP_DEV/.env (values not shown)`);
