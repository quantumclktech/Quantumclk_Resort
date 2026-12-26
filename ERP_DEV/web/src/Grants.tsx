// Temporary access (2.2-R6b plan §3.9; D-148, D-224, D-453…D-456): one extra permission for one employee for a limited
// time, with a reason. The staff page's "Temporary access" section (list for employees.read; give and revoke for
// grants.manage) and the four-eyes grant requests. UX only: the server checks every rule (AUTHENTICATION §3).
import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Clock, KeyRound, X } from "lucide-react";
import { useHeldPermissions } from "./permissions";
import type { Employee } from "./Employees";
import type { PermissionView } from "./Access";

type Request = <T>(path: string, init?: RequestInit) => Promise<T>;

export interface GrantView {
  id: string; employeeId: string; employeeName: string; username: string; permission: string; permissionLabel: string;
  sensitive: boolean; kind: "DIRECT" | "FOUR_EYES"; durationHours: number; reason: string; status: string; requestedBy: string;
  requestedByName: string | null; requestedAt: string; decidedBy: string | null; decidedByName: string | null; decidedAt: string | null;
  decisionReason: string | null; startsAt: string | null; expiresAt: string | null; endedAt: string | null; endedByName: string | null;
  endReason: string | null;
}

/** Longest grant the form allows (the server's ERP_GRANTS_MAX_DURATION default, P7D, a placeholder until Q-056). */
export const MAX_HOURS = 168;
const OPEN = ["PENDING", "FAILED", "ACTIVE"];
const WAITING = ["PENDING", "FAILED"];
const STATUS: Record<string, string> = {
  PENDING: "Waiting for a second Administrator", ACTIVE: "Active", FAILED: "Failed — approve again", REJECTED: "Rejected",
  CANCELLED: "Cancelled", EXPIRED: "Expired", REVOKED: "Revoked",
};
const when = (iso: string | null) => (iso ? new Date(iso).toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" }) : "—");

/** "3 h 20 min left" until the expiry; the expiry job removes it within about a minute after. */
export function timeLeft(expiresAt: string | null, now = Date.now()): string {
  if (!expiresAt) return "";
  const min = Math.max(0, Math.round((new Date(expiresAt).getTime() - now) / 60_000));
  if (min >= 48 * 60) return `${Math.floor(min / 1440)} days left`;
  const h = Math.floor(min / 60);
  return h > 0 ? `${h} h ${min % 60} min left` : `${min} min left`;
}

/** The staff page section: active grants with the time left, then the history. */
export function TemporaryAccess({ request, employee, canManage }: { request: Request; employee: Employee; canManage: boolean }) {
  const [rows, setRows] = useState<GrantView[] | null>(null);
  const [giving, setGiving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const name = `${employee.firstName} ${employee.lastName}`;

  const load = useCallback(() => {
    request<GrantView[]>(`/api/v1/admin/employees/${employee.id}/grants`).then((r) => setRows(Array.isArray(r) ? r : []), () => setRows([]));
  }, [request, employee.id]);
  useEffect(load, [load]);

  async function revoke(g: GrantView) {
    const reason = window.prompt(`Why end ${g.permissionLabel} for ${name} now? Kept in the audit log.`)?.trim();
    if (!reason) return;
    setError(null); setNotice(null);
    try {
      await request(`/api/v1/admin/grants/${g.id}/revoke`, { method: "POST", body: JSON.stringify({ reason }) });
      setNotice(`Revoked: ${name} no longer has ${g.permissionLabel}.`);
    } catch (e) {
      setError((e as Error).message);
    }
    load();
  }

  const open = rows?.filter((g) => OPEN.includes(g.status)) ?? [];
  const past = rows?.filter((g) => !OPEN.includes(g.status)) ?? [];
  return (
    <section className="table-card" aria-label="Temporary access">
      <div className="table-header-bar">
        <div className="table-title-group"><Clock size={18} aria-hidden="true" /><h2>Temporary access</h2></div>
        {canManage && employee.status === "ACTIVE" && (
          <button type="button" onClick={() => setGiving(true)}>Give temporary access</button>
        )}
      </div>
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      {!rows ? <p>Loading…</p> : rows.length === 0 ? <p className="is-empty">No temporary access.</p> : (
        <div className="table-container">
          <table className="cards-on-phone">
            <thead><tr><th>Permission</th><th>Status</th><th>Given by</th><th>Reason</th><th style={{ textAlign: "right" }}>Actions</th></tr></thead>
            <tbody>
              {[...open, ...past].map((g) => (
                <tr key={g.id}>
                  <td><span className="row-name">{g.permissionLabel}</span><code className="row-sub">{g.permission}</code></td>
                  <td data-label="Status">
                    {STATUS[g.status] ?? g.status}
                    {g.status === "ACTIVE" && <span className="row-sub" title={`Until ${when(g.expiresAt)}`}>{timeLeft(g.expiresAt)}</span>}
                    {!OPEN.includes(g.status) && <span className="row-sub">{when(g.endedAt ?? g.decidedAt)}{g.endReason ? ` — ${g.endReason}` : ""}</span>}
                  </td>
                  <td data-label="Given by">{g.requestedByName ?? "—"}{g.decidedByName ? ` · approved by ${g.decidedByName}` : ""}</td>
                  <td data-label="Reason">{g.reason}</td>
                  <td className="actions">
                    {canManage && g.status === "ACTIVE" && (
                      <button className="btn-outline" aria-label={`Revoke ${g.permissionLabel}`} onClick={() => void revoke(g)}>Revoke</button>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {giving && (
        <GiveGrant request={request} employee={employee} open={open} onClose={() => setGiving(false)}
                   onSaved={(msg) => { setGiving(false); setNotice(msg); load(); }} />
      )}
    </section>
  );
}

/**
 * The Give drawer. The picker shows what the server would accept (D-454): a permission in use (ENFORCED or MENU), one
 * the giver holds, not one the employee's role gives, none already open. A sensitive one goes to a second Administrator.
 */
function GiveGrant({ request, employee, open, onClose, onSaved }:
  { request: Request; employee: Employee; open: GrantView[]; onClose: () => void; onSaved: (message: string) => void }) {
  const mine = useHeldPermissions();
  const [perms, setPerms] = useState<PermissionView[] | null>(null);
  const [permission, setPermission] = useState("");
  const [amount, setAmount] = useState("8");
  const [unit, setUnit] = useState<"hours" | "days">("hours");
  const [reason, setReason] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const name = `${employee.firstName} ${employee.lastName}`;

  useEffect(() => {
    request<PermissionView[]>("/api/v1/admin/permissions").then((p) => setPerms(Array.isArray(p) ? p : []), () => setPerms([]));
  }, [request]);

  const choices = (perms ?? []).filter((p) => (p.status === "ENFORCED" || p.status === "MENU") && mine.has(p.code)
    && !p.holders.includes(employee.jobRole) && !open.some((g) => g.permission === p.code));
  const chosen = choices.find((p) => p.code === permission);
  const hours = Math.round(Number(amount) * (unit === "days" ? 24 : 1));
  const tooLong = hours > MAX_HOURS;
  const valid = !!chosen && Number.isFinite(hours) && hours >= 1 && !tooLong && reason.trim().length >= 10;

  async function save(ev: FormEvent) {
    ev.preventDefault();
    if (!valid || !chosen) return;
    setBusy(true); setMessage(null);
    try {
      await request(`/api/v1/admin/employees/${employee.id}/grants`, { method: "POST",
        body: JSON.stringify({ permission: chosen.code, hours, reason: reason.trim() }) });
      onSaved(chosen.sensitive
        ? `Request sent. Another Administrator must approve it before ${name} gets ${chosen.label}.`
        : `Temporary access given: ${name} has ${chosen.label} for ${amount} ${unit}, from their next click.`);
    } catch (err) {
      setMessage((err as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="mem-overlay" onClick={onClose}>
      <aside className="mem-drawer" role="dialog" aria-modal="true" aria-label={`Give temporary access to ${name}`} onClick={(ev) => ev.stopPropagation()}>
        <div className="mem-drawer-head">
          <div>
            <span className="mem-tag-label">{employee.username}</span>
            <h2><KeyRound size={18} aria-hidden="true" /> Give temporary access</h2>
          </div>
          <button type="button" className="btn-outline" onClick={onClose} aria-label="Close"><X size={16} /></button>
        </div>
        <form onSubmit={(ev) => void save(ev)} aria-label="Give temporary access">
          <label>Permission
            <select value={permission} onChange={(ev) => setPermission(ev.target.value)}>
              <option value="">{perms === null ? "Loading…" : choices.length ? "Choose…" : "Nothing you can give"}</option>
              {choices.map((p) => (
                <option key={p.code} value={p.code}>{p.label}{p.sensitive ? " — needs a second Administrator" : ""}</option>
              ))}
            </select>
          </label>
          {chosen?.sensitive && (
            <p className="smart-note" role="note">This permission is sensitive: another Administrator must approve it. The time starts at approval.</p>
          )}
          <div className="form-row">
            <label>For
              <input type="number" min={1} value={amount} onChange={(ev) => setAmount(ev.target.value)} />
            </label>
            <label>Unit
              <select value={unit} onChange={(ev) => setUnit(ev.target.value as "hours" | "days")}>
                <option value="hours">hours</option>
                <option value="days">days</option>
              </select>
            </label>
          </div>
          {tooLong && <small role="alert">Temporary access lasts at most 7 days.</small>}
          <label>Reason (kept in the audit log)
            <textarea required minLength={10} value={reason} onChange={(ev) => setReason(ev.target.value)} rows={2} />
          </label>
          <small>It ends by itself when the time is up. You may be asked for your OTP.</small>
          {message && <p role="alert">{message}</p>}
          <div className="mem-drawer-actions">
            <button type="button" className="btn-outline" onClick={onClose}>Cancel</button>
            <button type="submit" disabled={busy || !valid}>{busy ? "Saving…" : chosen?.sensitive ? "Send for approval" : "Give access"}</button>
          </div>
        </form>
      </aside>
    </div>
  );
}

/** Four-eyes grant requests (D-224): another Administrator approves or rejects; the requester cancels. */
export function GrantRequests({ request, selfId }: { request: Request; selfId?: string }) {
  const [rows, setRows] = useState<GrantView[] | null>(null);
  const [showAll, setShowAll] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    request<GrantView[]>("/api/v1/admin/grants").then((r) => setRows(Array.isArray(r) ? r : []), (e: Error) => setError(e.message));
  }, [request]);
  useEffect(load, [load]);

  async function act(g: GrantView, action: "approve" | "reject" | "cancel", done: string, body: object = {}) {
    setError(null); setNotice(null);
    try {
      await request(`/api/v1/admin/grants/${g.id}/${action}`, { method: "POST", body: JSON.stringify(body) });
      setNotice(done);
    } catch (e) {
      setError((e as Error).message);
    }
    load();
  }
  const reject = (g: GrantView) => {
    const reason = window.prompt(`Why reject ${g.permissionLabel} for ${g.employeeName}? The requester sees this.`)?.trim();
    if (reason) void act(g, "reject", `Rejected: ${g.employeeName} doesn't get ${g.permissionLabel}.`, { reason });
  };
  const shown = (rows ?? []).filter((g) => showAll || WAITING.includes(g.status));

  return (
    <section className="table-card" aria-label="Temporary access requests">
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      <div className="table-header-bar">
        <div className="table-title-group">
          <Clock size={18} aria-hidden="true" />
          <h2>Temporary access requests</h2>
          {rows && <span className="count-badge">{shown.length}</span>}
        </div>
        <label className="inline-filter">Show
          <select value={showAll ? "all" : "waiting"} onChange={(e) => setShowAll(e.target.value === "all")}>
            <option value="waiting">Waiting</option>
            <option value="all">All</option>
          </select>
        </label>
      </div>
      {!rows ? <p>Loading…</p> : shown.length === 0 ? <p className="is-empty">Nothing is waiting for a decision.</p> : (
        <div className="table-container">
          <table className="cards-on-phone">
            <thead><tr><th>Employee</th><th>Permission</th><th>For</th><th>Asked by</th><th>Reason</th><th>Status</th><th style={{ textAlign: "right" }}>Actions</th></tr></thead>
            <tbody>
              {shown.map((g) => {
                const waiting = WAITING.includes(g.status);
                const mine = g.requestedBy === selfId;
                return (
                  <tr key={g.id}>
                    <td><span className="row-name">{g.employeeName}</span><span className="row-sub">{g.username}</span></td>
                    <td data-label="Permission">{g.permissionLabel}{g.sensitive ? " (sensitive)" : ""}</td>
                    <td data-label="For">{g.durationHours >= 24 && g.durationHours % 24 === 0 ? `${g.durationHours / 24} days` : `${g.durationHours} h`}</td>
                    <td data-label="Asked by">{g.requestedByName ?? "—"}</td>
                    <td data-label="Reason">{g.reason}{g.decisionReason ? ` · Decision: ${g.decisionReason}` : ""}</td>
                    <td data-label="Status">{STATUS[g.status] ?? g.status}</td>
                    <td className="actions">
                      {waiting && !mine && (
                        <>
                          <button aria-label={`Approve ${g.permissionLabel} for ${g.employeeName}`}
                                  onClick={() => void act(g, "approve", `Approved: ${g.employeeName} has ${g.permissionLabel} from their next click.`)}>
                            Approve
                          </button>
                          <button className="btn-outline" aria-label={`Reject ${g.permissionLabel} for ${g.employeeName}`} onClick={() => reject(g)}>Reject</button>
                        </>
                      )}
                      {waiting && mine && (
                        <button className="btn-outline" aria-label={`Cancel ${g.permissionLabel} for ${g.employeeName}`}
                                onClick={() => void act(g, "cancel", "Request cancelled.")}>
                          Cancel
                        </button>
                      )}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
