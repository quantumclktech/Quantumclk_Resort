// Reads ERP_DEV/.env the same way infra/auth0/scripts/run.mjs does. Values stay in memory: never printed or written.
import { readFileSync, existsSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";

export const envFile = resolve(dirname(fileURLToPath(import.meta.url)), "..", "..", ".env");

export function loadEnv() {
  const env = { ...process.env };
  if (!existsSync(envFile)) return env;
  for (const raw of readFileSync(envFile, "utf8").split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith("#") || !line.includes("=")) continue;
    const i = line.indexOf("=");
    const key = line.slice(0, i).trim();
    if (!(key in process.env)) env[key] = line.slice(i + 1).trim().replace(/^"(.*)"$/, "$1");
  }
  return env;
}

/** The value, or stop with a message that names the .env variable (never its value). */
export function need(env, name) {
  if (!env[name]) throw new Error(`${name} is missing: add it to ERP_DEV/.env (see ERP_DEV/e2e/README.md)`);
  return env[name];
}

/** The only tenant the E2E suite and its setup script may touch (D-403, D-407). */
export const DEV_TENANT = "goldenhills-dev.us.auth0.com";
