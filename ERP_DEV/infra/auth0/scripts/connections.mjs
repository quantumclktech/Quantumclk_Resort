// Makes the live tenant's "which app may use which connection" match tenant.yaml, then checks the plan rule.
// Why: Auth0 switches every existing connection on for each new app (its default Google login included), and the Deploy
// CLI does not switch them off again. Found in the 2.0-I5 live test: "Continue with Google" on the staff sign-in page,
// against D-167 (Google is for website guests only). Run by scripts/run.mjs after every deploy.
import { readFileSync } from "node:fs";
import yaml from "js-yaml";

/** Apps to switch on/off so `live` becomes `wanted` (app names). */
export function changes(wanted, live) {
  return [
    ...live.filter((n) => !wanted.includes(n)).map((name) => ({ name, status: false })),
    ...wanted.filter((n) => !live.includes(n)).map((name) => ({ name, status: true })),
  ];
}

/**
 * D-167 / 2.0 plan §2: the staff ERP (erp-web) signs in through staff-db only; the website (guest-web) only with a
 * WhatsApp code ("sms") or Google, never with a staff account (2.0-I6a). Returns broken rules (empty = OK).
 */
export function planViolations(appsByConnection) {
  const usedBy = (app) => Object.entries(appsByConnection).filter(([, apps]) => apps.includes(app)).map(([c]) => c);
  const broken = [];
  const staff = usedBy("erp-web");
  if (!(staff.length === 1 && staff[0] === "staff-db")) {
    broken.push(`erp-web must use exactly the staff-db connection, but uses: ${staff.join(", ") || "none"} (D-167)`);
  }
  const guest = usedBy("guest-web").filter((c) => !["sms", "google-oauth2"].includes(c));
  if (guest.length) broken.push(`guest-web may use only sms and google-oauth2, but also uses: ${guest.join(", ")} (D-167)`);
  return broken;
}

/** Applies tenant.yaml's enabled_clients for every connection it lists, then verifies. Throws on a plan violation. */
export async function enforce({ domain, token, tenantFile, log = console.log }) {
  const api = `https://${domain}/api/v2`;
  const call = async (method, path, body) => {
    const r = await fetch(api + path, { method, headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: body === undefined ? undefined : JSON.stringify(body) });
    if (!r.ok) throw new Error(`${method} ${path} → ${r.status} ${await r.text()}`);
    return r.status === 204 ? null : r.json();
  };
  const tenant = yaml.load(readFileSync(tenantFile, "utf8").replace(/@@\w+@@/g, "[]"));
  const wanted = Object.fromEntries([...(tenant.databases ?? []), ...(tenant.connections ?? [])]
    .filter((c) => Array.isArray(c.enabled_clients)).map((c) => [c.name, c.enabled_clients]));

  const clients = await call("GET", "/clients?fields=name,client_id&include_fields=true");
  const idOf = Object.fromEntries(clients.map((c) => [c.name, c.client_id]));
  const nameOf = Object.fromEntries(clients.map((c) => [c.client_id, c.name]));
  const connections = await call("GET", "/connections?fields=id,name&include_fields=true");

  const live = {};
  for (const c of connections) {
    const appsNow = (await call("GET", `/connections/${c.id}/clients`)).clients.map((x) => nameOf[x.client_id] ?? x.client_id);
    if (wanted[c.name]) {
      const todo = changes(wanted[c.name], appsNow);
      if (todo.length) {
        await call("PATCH", `/connections/${c.id}/clients`, todo.map((t) => ({ client_id: idOf[t.name], status: t.status })));
        log(`connection ${c.name}: ${todo.map((t) => `${t.status ? "+" : "-"}${t.name}`).join(" ")}`);
      }
      live[c.name] = wanted[c.name];
    } else {
      live[c.name] = appsNow;
    }
  }
  const broken = planViolations(live);
  if (broken.length) throw new Error("Plan check failed: " + broken.join("; "));
  log("connections match tenant.yaml; plan check OK (erp-web → staff-db only; guest-web → sms/google only)");
}
