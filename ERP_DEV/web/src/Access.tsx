// Access governance screens (2.2-R6a plan §3.5; D-222, D-224, D-440, D-446): the role requests inbox, the read-only
// Permissions screen and a staff member's page with their role, permissions, open request and access history.
// UX only: the server checks every request (AUTHENTICATION §5 step 6).
import { useCallback, useEffect, useState } from "react";
import { ArrowLeft, Inbox, KeyRound, Shield } from "lucide-react";
import { navigate } from "./route";
import { ROLE_LABELS } from "./roles";
import type { Employee } from "./Employees";
import { TemporaryAccess } from "./Grants";

type Request = <T>(path: string, init?: RequestInit) => Promise<T>;
const role = (r: string) => ROLE_LABELS[r] ?? r;
const when = (iso: string | null) => (iso ? new Date(iso).toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" }) : "—");

export interface RoleRequestView {
  id: string; employeeId: string; employeeName: string; username: string; fromRole: string; toRole: string;
  kind: "REQUEST" | "FOUR_EYES"; reason: string; status: string; requestedBy: string; requestedByName: string | null;
  requestedAt: string; decidedBy: string | null; decidedByName: string | null; decidedAt: string | null;
  decisionReason: string | null; expiresAt: string;
}
const OPEN = ["PENDING", "FAILED"];
const STATUS: Record<string, string> = {
  PENDING: "Waiting", APPROVED: "Approved", REJECTED: "Rejected", CANCELLED: "Cancelled", EXPIRED: "Expired", FAILED: "Failed — approve again",
};

/**
 * Role requests (D-222, D-224). An Administrator (roles.assign, `canDecide`) sees every request and approves or rejects
 * the ones they didn't make (requester ≠ approver, D-444); anyone cancels their own open requests. Approving may ask for
 * the OTP (D-191): the app signs in again and the Administrator repeats the click.
 */
export function RoleRequests({ request, canDecide, selfId }: { request: Request; canDecide: boolean; selfId?: string }) {
  const [filter, setFilter] = useState("PENDING");
  const [rows, setRows] = useState<RoleRequestView[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    request<RoleRequestView[]>(`/api/v1/admin/role-requests${filter ? `?status=${filter}` : ""}`)
      .then((r) => setRows(Array.isArray(r) ? r : []), (e: Error) => setError(e.message));
  }, [request, filter]);
  useEffect(load, [load]);

  async function act(r: RoleRequestView, action: "approve" | "reject" | "cancel", done: string, body: object = {}) {
    setError(null); setNotice(null);
    try {
      await request(`/api/v1/admin/role-requests/${r.id}/${action}`, { method: "POST", body: JSON.stringify(body) });
      setNotice(done);
    } catch (e) {
      setError((e as Error).message);
    }
    load();
  }
  const reject = (r: RoleRequestView) => {
    const reason = window.prompt(`Why reject ${role(r.toRole)} for ${r.employeeName}? The requester sees this.`)?.trim();
    if (reason) void act(r, "reject", `Rejected: ${r.employeeName} stays ${role(r.fromRole)}.`, { reason });
  };

  return (
    <>
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      <div className="table-card">
        <div className="table-header-bar">
          <div className="table-title-group">
            <Inbox size={18} aria-hidden="true" />
            <h2>Role requests</h2>
            {rows && <span className="count-badge">{rows.length}</span>}
          </div>
          <label className="inline-filter">Show
            <select value={filter} onChange={(e) => setFilter(e.target.value)}>
              <option value="PENDING">Waiting</option>
              <option value="">All</option>
            </select>
          </label>
        </div>
        {!rows ? <p>Loading…</p> : rows.length === 0 ? (
          <p className="is-empty">{canDecide ? "Nothing is waiting for a decision." : "You have no requests here."}</p>
        ) : (
          <div className="table-container">
            <table className="cards-on-phone">
              <thead>
                <tr><th>Employee</th><th>Change</th><th>Type</th><th>Asked by</th><th>Reason</th><th>Status</th><th style={{ textAlign: "right" }}>Actions</th></tr>
              </thead>
              <tbody>
                {rows.map((r) => {
                  const open = OPEN.includes(r.status);
                  const mine = r.requestedBy === selfId;
                  return (
                    <tr key={r.id}>
                      <td><span className="row-name">{r.employeeName}</span><span className="row-sub">{r.username}</span></td>
                      <td data-label="Change">{role(r.fromRole)} → {role(r.toRole)}</td>
                      <td data-label="Type">
                        <span className={`status-pill ${r.kind === "FOUR_EYES" ? "status-failed" : "status-invited"}`}>
                          {r.kind === "FOUR_EYES" ? "Four-eyes" : "Request"}
                        </span>
                      </td>
                      <td data-label="Asked by">{r.requestedByName ?? "—"}</td>
                      <td data-label="Reason">{r.reason}{r.decisionReason ? ` · Decision: ${r.decisionReason}` : ""}</td>
                      <td data-label="Status" title={open ? `Expires ${when(r.expiresAt)}` : `Decided ${when(r.decidedAt)}`}>{STATUS[r.status] ?? r.status}</td>
                      <td className="actions">
                        {open && canDecide && !mine && (
                          <>
                            <button aria-label={`Approve request for ${r.employeeName}`}
                                    onClick={() => void act(r, "approve", `Approved: ${r.employeeName} is now ${role(r.toRole)}. They have been signed out.`)}>
                              Approve
                            </button>
                            <button className="btn-outline" aria-label={`Reject request for ${r.employeeName}`} onClick={() => reject(r)}>Reject</button>
                          </>
                        )}
                        {open && mine && (
                          <button className="btn-outline" aria-label={`Cancel request for ${r.employeeName}`}
                                  onClick={() => void act(r, "cancel", "Request cancelled.")}>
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
      </div>
    </>
  );
}

export interface PermissionView {
  code: string; module: string; control: string; label: string; description: string; sensitive: boolean; status: string; holders: string[];
  /** People holding it through an ACTIVE temporary grant (2.2-R6b). */
  temporaryHolders?: number;
}
const BUILT: Record<string, string> = { ENFORCED: "In use", MENU: "Menu only", RESERVED: "Not built yet" };

/** Read-only catalogue (roles.assign, D-446): what each permission allows, whether it is sensitive and who holds it. */
export function PermissionsTable({ request }: { request: Request }) {
  const [rows, setRows] = useState<PermissionView[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    request<PermissionView[]>("/api/v1/admin/permissions").then(setRows, (e: Error) => setError(e.message));
  }, [request]);

  return (
    <>
      {error && <p role="alert">{error}</p>}
      <div className="table-card">
        <div className="table-header-bar">
          <div className="table-title-group">
            <KeyRound size={18} aria-hidden="true" />
            <h2>Permissions</h2>
            {rows && <span className="count-badge">{rows.length}</span>}
          </div>
          <small>Giving a role that holds a sensitive permission needs a second Administrator (four-eyes).</small>
        </div>
        {!rows ? <p>Loading…</p> : (
          <div className="table-container">
            <table className="cards-on-phone">
              <thead><tr><th>Permission</th><th>Module</th><th>Sensitive</th><th>Status</th><th>Held by</th></tr></thead>
              <tbody>
                {rows.map((p) => (
                  <tr key={p.code}>
                    <td><span className="row-name" title={p.description}>{p.label}</span><code className="row-sub">{p.code}</code></td>
                    <td data-label="Module">{p.module}</td>
                    <td data-label="Sensitive">{p.sensitive ? <span className="status-pill status-failed">Sensitive</span> : "—"}</td>
                    <td data-label="Status">{BUILT[p.status] ?? p.status}</td>
                    <td data-label="Held by">
                      {p.holders.length ? p.holders.map(role).join(", ") : "—"}
                      {p.temporaryHolders ? <span className="row-sub">+ {p.temporaryHolders} temporary</span> : null}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </>
  );
}

interface AuditEntry { id: string; occurredAt: string; actor: string; action: string; reason: string | null; outcome: string }

/**
 * One staff member (#employees/staff/<id>): profile, role and its permissions (roles.assign), the open role request
 * (roles.assign or roles.request), temporary access (2.2-R6b; give and revoke with grants.manage) and the access history
 * from the audit log (audit.read).
 */
export function StaffDetail({ request, id, canAssignRoles, canRequestRoles, canReadAudit, canManageGrants = false, deptName }:
  { request: Request; id: string; canAssignRoles: boolean; canRequestRoles: boolean; canReadAudit: boolean; canManageGrants?: boolean;
    deptName: (c: string) => string }) {
  const [e, setE] = useState<Employee | null>(null);
  const [perms, setPerms] = useState<PermissionView[] | null>(null);
  const [open, setOpen] = useState<RoleRequestView | null>(null);
  const [history, setHistory] = useState<AuditEntry[] | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    request<Employee>(`/api/v1/admin/employees/${id}`).then(setE, (err: Error) => setError(err.message));
    if (canAssignRoles) request<PermissionView[]>("/api/v1/admin/permissions").then(setPerms, () => setPerms(null));
    if (canAssignRoles || canRequestRoles) {
      request<RoleRequestView[]>("/api/v1/admin/role-requests?status=PENDING")
        .then((rs) => setOpen((Array.isArray(rs) ? rs : []).find((r) => r.employeeId === id) ?? null), () => setOpen(null));
    }
    if (canReadAudit) {
      request<{ items: AuditEntry[] }>(`/api/v1/admin/audit?entityId=${id}&size=50`).then((p) => setHistory(p.items), () => setHistory([]));
    }
  }, [request, id, canAssignRoles, canRequestRoles, canReadAudit]);

  const back = (
    <button type="button" className="btn-outline" onClick={() => navigate("employees")}>
      <ArrowLeft size={15} aria-hidden="true" /> <span>Back to the roster</span>
    </button>
  );
  if (error) return <>{back}<p role="alert">{error}</p></>;
  if (!e) return <>{back}<p>Loading…</p></>;
  const held = perms?.filter((p) => p.holders.includes(e.jobRole)) ?? null;

  return (
    <section className="staff-detail">
      {back}
      <div className="form-card">
        <h2>{e.firstName} {e.lastName}</h2>
        <p className="row-sub">{e.username} · {e.email} · {e.mobile}</p>
        <dl className="staff-facts">
          <dt>Role</dt><dd><span className={`role-badge role-${e.jobRole.toLowerCase()}`}>{role(e.jobRole)}</span></dd>
          <dt>Departments</dt><dd>{e.departments?.length ? e.departments.map((d, i) => (i === 0 ? `${deptName(d)} (main)` : deptName(d))).join(" · ") : "—"}</dd>
          <dt>Account</dt><dd>{e.status}{e.statusReason ? ` — ${e.statusReason}` : ""}</dd>
        </dl>
        {open && (
          <p className="smart-note" role="note">
            Open request: {role(open.toRole)} ({open.kind === "FOUR_EYES" ? "four-eyes" : "request"}), asked by {open.requestedByName ?? "—"} — “{open.reason}”.
          </p>
        )}
      </div>

      {held && (
        <div className="table-card">
          <div className="table-header-bar">
            <div className="table-title-group"><KeyRound size={18} aria-hidden="true" /><h2>What {role(e.jobRole)} can do</h2></div>
          </div>
          <ul className="staff-perms">
            {held.map((p) => <li key={p.code}>{p.label}{p.sensitive ? " (sensitive)" : ""}</li>)}
          </ul>
        </div>
      )}

      <TemporaryAccess request={request} employee={e} canManage={canManageGrants} />

      {canReadAudit && (
        <div className="table-card">
          <div className="table-header-bar">
            <div className="table-title-group"><Shield size={18} aria-hidden="true" /><h2>Access history</h2></div>
          </div>
          {!history ? <p>Loading…</p> : history.length === 0 ? <p className="is-empty">No recorded changes.</p> : (
            <div className="table-container">
              <table className="cards-on-phone">
                <thead><tr><th>When</th><th>Who</th><th>What</th><th>Reason</th><th>Outcome</th></tr></thead>
                <tbody>
                  {history.map((h) => (
                    <tr key={h.id}>
                      <td data-label="When">{when(h.occurredAt)}</td>
                      <td data-label="Who">{h.actor}</td>
                      <td data-label="What"><code className="audit-action">{h.action}</code></td>
                      <td data-label="Reason">{h.reason ?? "—"}</td>
                      <td data-label="Outcome">{h.outcome}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}
    </section>
  );
}
