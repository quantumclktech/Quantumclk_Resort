// Security rules for tenant.yaml and the drift check against the live tenant (2.0-I9a, D-406, SECURITY-TESTS §2 and §6).
// Pure functions, no network: run.mjs uses them before a deploy (rules) and after an export (drift); the tests use them
// directly.
import { readFileSync } from "node:fs";
import { createHash } from "node:crypto";
import { join } from "node:path";
import yaml from "js-yaml";

/** tenant.yaml text with @@LIST@@ / ##STRING## keywords filled in (the same rule the Deploy CLI applies). */
export function resolve(text, keywords) {
  return text
    .replace(/@@([A-Z0-9_]+)@@/g, (_, k) => JSON.stringify(keywords[k] ?? []))
    .replace(/##([A-Z0-9_]+)##/g, (_, k) => String(keywords[k] ?? ""));
}

export function load(path, keywords) {
  return yaml.load(resolve(readFileSync(path, "utf8"), keywords));
}

const BROWSER_GRANTS = ["authorization_code", "refresh_token"];
const SERVICE_GRANTS = ["client_credentials"];

/**
 * A sign-in URL or origin we accept: https anywhere, plain http only on this machine (dev), never a wildcard
 * (2.0 §11 #6, D-143).
 */
export function badUrl(u) {
  if (typeof u !== "string" || u.includes("*")) return true;
  let url;
  try { url = new URL(u); } catch { return true; }
  if (url.protocol === "https:") return false;
  return !(url.protocol === "http:" && ["localhost", "127.0.0.1"].includes(url.hostname));
}

/** Broken security rules in a resolved tenant (empty list = OK). */
export function ruleViolations(t) {
  const broken = [];
  for (const c of t.clients ?? []) {
    const grants = [...(c.grant_types ?? [])].sort();
    const browser = c.app_type === "spa";
    const allowed = browser ? BROWSER_GRANTS : SERVICE_GRANTS;
    if (grants.some((g) => !allowed.includes(g)) || grants.length === 0) {
      broken.push(`${c.name}: grant types ${grants.join(", ") || "none"}; ${browser ? "browser apps use code + refresh only (PKCE, no password or implicit)" : "services use client_credentials only"}`);
    }
    if (browser && c.token_endpoint_auth_method !== "none") broken.push(`${c.name}: a browser app must not hold a client secret`);
    for (const field of ["callbacks", "allowed_logout_urls", "web_origins", "allowed_origins"]) {
      for (const u of c[field] ?? []) if (badUrl(u)) broken.push(`${c.name}.${field}: "${u}" is not https or local http, or has a wildcard`);
    }
    if (browser && (c.callbacks ?? []).length === 0) broken.push(`${c.name}: no callback URLs`);
  }
  for (const d of t.databases ?? []) {
    if (d.options?.brute_force_protection !== true) broken.push(`${d.name}: brute-force protection must be on`);
    if (d.name === "staff-db" && d.options?.disable_signup !== true) broken.push("staff-db: self sign-up must be off (the ERP creates employees)");
  }
  for (const c of t.connections ?? []) {
    if (c.strategy === "sms" && c.options?.brute_force_protection !== true) broken.push(`${c.name}: brute-force protection must be on`);
  }
  return broken;
}

const sorted = (a) => [...(a ?? [])].map(String).sort();
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);

/**
 * Differences between what tenant.yaml says and what the live tenant (a Deploy CLI export) has, for the settings
 * that matter for security and sign-in. `wantedDir` / `liveDir` are the folders the action code paths are relative to.
 */
/**
 * Differences between tenant.yaml and a live export. skipConnectionOptions: the read-only drift-check app can't see
 * connection options (that needs read:connections_options, which also reveals connection secrets; D-438), so
 * brute-force protection and sign-up-off are left to the deploy app's drift on the laptop.
 */
export function drift(wanted, live, wantedDir, liveDir, { skipConnectionOptions = false } = {}) {
  const out = [];
  const byName = (list) => new Map((list ?? []).map((x) => [x.name, x]));

  const liveClients = byName(live.clients);
  for (const w of wanted.clients ?? []) {
    const l = liveClients.get(w.name);
    if (!l) { out.push(`app ${w.name}: missing on the tenant`); continue; }
    for (const f of ["app_type", "token_endpoint_auth_method"]) {
      if (w[f] !== undefined && w[f] !== l[f]) out.push(`app ${w.name}.${f}: file ${w[f]}, tenant ${l[f]}`);
    }
    for (const f of ["grant_types", "callbacks", "allowed_logout_urls", "web_origins", "allowed_origins"]) {
      if (!same(sorted(w[f]), sorted(l[f]))) out.push(`app ${w.name}.${f}: file [${sorted(w[f])}], tenant [${sorted(l[f])}]`);
    }
  }
  const wantedClients = new Set((wanted.clients ?? []).map((c) => c.name));
  for (const name of liveClients.keys()) if (!wantedClients.has(name)) out.push(`app ${name}: on the tenant but not in tenant.yaml`);

  for (const kind of ["databases", "connections"]) {
    const liveConn = byName(live[kind]);
    for (const w of wanted[kind] ?? []) {
      const l = liveConn.get(w.name);
      if (!l) { out.push(`connection ${w.name}: missing on the tenant`); continue; }
      if (!same(sorted(w.enabled_clients), sorted(l.enabled_clients))) {
        out.push(`connection ${w.name}.enabled_clients: file [${sorted(w.enabled_clients)}], tenant [${sorted(l.enabled_clients)}]`);
      }
      if (skipConnectionOptions) continue;
      for (const f of ["brute_force_protection", "disable_signup"]) {
        if (w.options?.[f] !== undefined && w.options[f] !== l.options?.[f]) out.push(`connection ${w.name}.${f}: file ${w.options[f]}, tenant ${l.options?.[f]}`);
      }
    }
  }

  const perms = (r) => sorted((r.permissions ?? []).map((p) => `${p.resource_server_identifier}:${p.permission_name}`));
  const liveRoles = byName(live.roles);
  for (const w of wanted.roles ?? []) {
    const l = liveRoles.get(w.name);
    if (!l) { out.push(`role ${w.name}: missing on the tenant`); continue; }
    if (!same(perms(w), perms(l))) out.push(`role ${w.name}: permissions differ (file [${perms(w)}], tenant [${perms(l)}])`);
  }
  const wantedRoles = new Set((wanted.roles ?? []).map((r) => r.name));
  for (const name of liveRoles.keys()) if (!wantedRoles.has(name)) out.push(`role ${name}: on the tenant but not in tenant.yaml`);

  const liveApis = byName(live.resourceServers);
  for (const w of wanted.resourceServers ?? []) {
    const l = liveApis.get(w.name);
    if (!l) { out.push(`API ${w.name}: missing on the tenant`); continue; }
    const scopes = (a) => sorted((a.scopes ?? []).map((s) => s.value));
    if (!same(scopes(w), scopes(l))) out.push(`API ${w.name}: permissions differ`);
    for (const f of ["token_lifetime", "enforce_policies", "token_dialect"]) {
      if (w[f] !== undefined && w[f] !== l[f]) out.push(`API ${w.name}.${f}: file ${w[f]}, tenant ${l[f]}`);
    }
  }

  const code = (dir, a) => createHash("sha256").update(readFileSync(join(dir, a.code), "utf8").replace(/\r\n/g, "\n")).digest("hex");
  const liveActions = byName(live.actions);
  for (const w of wanted.actions ?? []) {
    const l = liveActions.get(w.name);
    if (!l) { out.push(`action ${w.name}: missing on the tenant`); continue; }
    if (code(wantedDir, w) !== code(liveDir, l)) out.push(`action ${w.name}: live code differs from tenant/${w.code.replace("./", "")}`);
  }
  return out;
}
