// Employees admin (api.md §3; AUTHENTICATION §4, §8). The backend checks permissions; this only hides what can't be used.
import { useCallback, useEffect, useState, type FormEvent } from "react";
import { ApiError } from "./api";
import { navigate, useRoute } from "./route";
import { SalesPerformance } from "./SalesPerformance";
import { maskPan, panNormalised, panProblem } from "./smartFields";
import { DEFAULT_RULES, GIVABLE_BY_ADMIN, MAIN_FOR_ROLE, offer, ROLE_ORDER, ROLES_FOR_MAIN, type Offer, type RoleRule } from "./roles";
import { PermissionsTable, RoleRequests, StaffDetail } from "./Access";
import { GrantRequests } from "./Grants";
import { BarChart3, BadgeCheck, Inbox, KeyRound, Pencil, RefreshCw, Search, Shield, UserPlus, Users, X } from "lucide-react";

export interface Employee {
  id: string; firstName: string; lastName: string; email: string; username: string; mobile: string;
  jobRole: string; status: string; statusReason: string | null; identityLinked: boolean;
  /** XXXXXX234F; the full PAN is never returned or stored (D-139). Null for employees added before PAN. */
  panMasked?: string | null;
  whatsappOptIn?: boolean;
  /** Optimistic locking: sent back with an edit (D-391). */
  version?: number;
  /** Where they work (2.2-R3): property code and department codes, main department first. */
  property?: string | null;
  departments?: string[] | null;
}
export interface Department { code: string; name: string }

/**
 * What moving an employee with {@code role} to main department {@code main} needs: nothing, a new role, or it's not
 * possible. Mover rule (D-425) from roles.ts, the same table as the server's AssignmentService; departments without a job
 * role can only be extra departments. The new role is the first of {@code givable} that fits (default: what an
 * Administrator gives directly, D-442). The server decides.
 */
export function moveCheck(role: string, main: string, deptName: (c: string) => string,
                          givable: readonly string[] = GIVABLE_BY_ADMIN): { newRole?: string; problem?: string } {
  const allowed = ROLES_FOR_MAIN[main];
  if (!allowed) return { problem: `No job role exists yet for ${deptName(main)}; add it as an extra department instead.` };
  if (allowed.includes(role)) return {};
  const given = givable.find((r) => allowed.includes(r));
  if (given) return { newRole: given };
  return { problem: `${deptName(main)} as main department needs the ${allowed.map((r) => ROLE_LABELS[r] ?? r).join(" or ")} role, which the ERP can't give.` };
}
interface Page<T> { items: T[]; page: number; size: number; total: number }
type Request = <T>(path: string, init?: RequestInit) => Promise<T>;

export const STATUS_LABELS: Record<string, string> = {
  PENDING_PROVISIONING: "Setting up",
  INVITED: "Invited",
  INVITE_EMAIL_FAILED: "Invite email failed",
  PASSWORD_SET: "Password set — first sign-in pending",
  INVITE_EXPIRED: "Invite expired",
  ACTIVE: "Active",
  DISABLED: "Disabled",
};
// Sentence case as the roster has always shown them; names as in roles.ts (2.2-R5).
const ROLE_LABELS: Record<string, string> = {
  SALES_EXECUTIVE: "Sales executive", SALES_ADMIN: "Sales Admin", MEMBERSHIP: "Membership", MANAGER: "Manager", ADMIN: "Administrator",
  HOUSEKEEPING_SUPERVISOR: "Housekeeping supervisor", HOUSEKEEPER: "Housekeeper",   // 2.3-M5
};
// Without roles.assign the ERP creates Sales Executives only (D-138); with it, the roles the assignable-roles table gives (D-442).
const EMPTY = { firstName: "", lastName: "", email: "", username: "", mobile: "", pan: "", jobRole: "SALES_EXECUTIVE", whatsappOptIn: false };

function getInitials(first: string, last: string) {
  return `${first?.[0] ?? ""}${last?.[0] ?? ""}`.toUpperCase() || "GH";
}

/**
 * Employees page. With `showPerformance` (Sales Admin, D-137) it has two tabs: Team Roster and Sales Performance.
 * Routes: #employees, #employees/performance, #employees/performance/<username>.
 */
export function Employees({ request, canManage, canManageSales = false, canAssignRoles = false, canRequestRoles = false, canReadAudit = false,
                            canManageGrants = false, showPerformance = false, selfId }:
  { request: Request;
    /** employees.manage: every action on every employee (Administrator). */
    canManage: boolean;
    /** employees.manage_sales: the same actions on Sales Executives only, no department moves (Sales Admin, D-433). */
    canManageSales?: boolean;
    /** roles.assign: role picker on Add employee and Change role (D-433), decides role requests, Permissions tab (2.2-R6a). */
    canAssignRoles?: boolean;
    /** roles.request: asks for roles (a Manager, D-441); Role requests tab with their own requests. */
    canRequestRoles?: boolean;
    /** audit.read: access history on the staff page. */
    canReadAudit?: boolean;
    /** grants.manage: give and revoke temporary access, decide grant requests (2.2-R6b, D-453). */
    canManageGrants?: boolean;
    showPerformance?: boolean;
    /** the signed-in employee: no Reset OTP or role change on yourself (D-392) */ selfId?: string }) {
  const route = useRoute();
  // Tabs (2.2-R6a): roster always; requests for whoever asks or decides; permissions for roles.assign; performance (D-137).
  const tabs = [
    { key: "roster", label: "Team Roster", Icon: Users, show: true },
    { key: "requests", label: canAssignRoles || canRequestRoles ? "Role requests" : "Requests", Icon: Inbox,
      show: canAssignRoles || canRequestRoles || canManageGrants },
    { key: "permissions", label: "Permissions", Icon: KeyRound, show: canAssignRoles },
    { key: "performance", label: "Sales Performance", Icon: BarChart3, show: showPerformance },
  ].filter((t) => t.show);
  const sub = route[0] === "employees" ? route[1] : undefined;
  const staffId = sub === "staff" ? route[2] : undefined;
  const tab = tabs.some((t) => t.key === sub) ? sub! : "roster";
  const [departments, setDepartments] = useState<Department[]>([]);
  useEffect(() => {
    if (!staffId) return;
    request<Department[]>("/api/v1/admin/departments").then((d) => setDepartments(Array.isArray(d) ? d : []), () => setDepartments([]));
  }, [request, staffId]);

  return (
    <section>
      <header className="page-head">
        <p className="page-kicker">People</p>
        <h1>Employees</h1>
      </header>

      {tabs.length > 1 && !staffId && (
        <div className="mem-tabs" role="tablist" aria-label="Employees">
          {tabs.map(({ key, label, Icon }) => (
            <button key={key} type="button" role="tab" aria-selected={tab === key} className={tab === key ? "active" : ""}
                    onClick={() => (key === "roster" ? navigate("employees") : navigate("employees", key))}>
              <Icon size={15} aria-hidden="true" />
              <span>{label}</span>
            </button>
          ))}
        </div>
      )}

      {staffId ? (
        <StaffDetail request={request} id={staffId} canAssignRoles={canAssignRoles} canRequestRoles={canRequestRoles}
                     canReadAudit={canReadAudit} canManageGrants={canManageGrants} deptName={(c) => departments.find((d) => d.code === c)?.name ?? c} />
      ) : tab === "performance" ? (
        <SalesPerformance request={request} selected={route[2]} />
      ) : tab === "requests" ? (
        <>
          {(canAssignRoles || canRequestRoles) && <RoleRequests request={request} canDecide={canAssignRoles} selfId={selfId} />}
          {canManageGrants && <GrantRequests request={request} selfId={selfId} />}
        </>
      ) : tab === "permissions" ? (
        <PermissionsTable request={request} />
      ) : (
        <Roster request={request} canManage={canManage} canManageSales={canManageSales} canAssignRoles={canAssignRoles}
                canRequestRoles={canRequestRoles} showPerformance={showPerformance} selfId={selfId} />
      )}
    </section>
  );
}

function Roster({ request, canManage, canManageSales, canAssignRoles, canRequestRoles, showPerformance, selfId }:
  { request: Request; canManage: boolean; canManageSales: boolean; canAssignRoles: boolean; canRequestRoles: boolean; showPerformance: boolean;
    selfId?: string }) {
  const [list, setList] = useState<Employee[] | null>(null);
  const [departments, setDepartments] = useState<Department[]>([]);
  const [moving, setMoving] = useState<Employee | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  const [editing, setEditing] = useState<Employee | null>(null);
  const [changingRole, setChangingRole] = useState<Employee | null>(null);
  // Visibility only; the server applies the same target rule (403 "You can manage Sales Executives only.", D-433).
  const mayManage = (e: Employee) => canManage || (canManageSales && e.jobRole === "SALES_EXECUTIVE");
  // Assignable-roles table (2.2-R6a, D-442): from the server, the V10 defaults while it can't be read.
  const [rules, setRules] = useState<RoleRule[]>(DEFAULT_RULES);
  useEffect(() => {
    request<RoleRule[]>("/api/v1/admin/role-rules").then((r) => setRules(Array.isArray(r) && r.length ? r : DEFAULT_RULES), () => setRules(DEFAULT_RULES));
  }, [request]);
  // A role change needs roles.assign (give) or roles.request (ask); the employees.manage* rows cover create only.
  const changeHeld = new Set([...(canAssignRoles ? ["roles.assign"] : []), ...(canRequestRoles ? ["roles.request"] : [])]);
  const createHeld = new Set([...(canManage ? ["employees.manage"] : []), ...(canManageSales ? ["employees.manage_sales"] : []),
    ...(canAssignRoles ? ["roles.assign"] : [])]);
  const givableOnCreate = ROLE_ORDER.filter((r) => offer(rules, createHeld, r) === "GIVE");
  // Roles this caller can give or ask for this employee, inside what the main department allows (D-425).
  const roleChoices = (e: Employee) => {
    const main = e.departments?.[0];
    return ROLE_ORDER.filter((r) => r !== e.jobRole && (!main || !ROLES_FOR_MAIN[main] || ROLES_FOR_MAIN[main].includes(r)))
      .map((r) => ({ role: r as string, offer: offer(rules, changeHeld, r) }))
      .filter((c): c is { role: string; offer: Exclude<Offer, null> } => c.offer !== null);
  };
  const mayChangeRole = (e: Employee) => (canAssignRoles || canRequestRoles) && e.id !== selfId && roleChoices(e).length > 0;
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    request<Page<Employee>>("/api/v1/admin/employees?size=100").then((p) => setList(p.items), (e: Error) => setError(e.message));
  }, [request]);
  useEffect(load, [load]);
  // Department names for display and the pickers; without them codes are shown and the server's defaults apply.
  useEffect(() => {
    request<Department[]>("/api/v1/admin/departments").then((d) => setDepartments(Array.isArray(d) ? d : []), () => setDepartments([]));
  }, [request]);
  const deptName = (code: string) => departments.find((d) => d.code === code)?.name ?? code;

  async function act(path: string, init: RequestInit = { method: "POST" }, done?: string) {
    setError(null); setNotice(null);
    try {
      await request(path, init);
      if (done) setNotice(done);
    } catch (e) {
      setError((e as Error).message);
    }
    load();
  }
  const base = (id: string) => `/api/v1/admin/employees/${id}`;
  // A reason is required for account changes; it goes into the audit trail (AUTHENTICATION §7).
  const withReason = (question: string, send: (reason: string) => void) => {
    const reason = window.prompt(question)?.trim();
    if (reason) send(reason);
  };
  const setActive = (e: Employee, active: boolean) => withReason(
    active ? `Why reactivate ${e.firstName} ${e.lastName}?` : `Why deactivate ${e.firstName} ${e.lastName}? They will be signed out everywhere.`,
    (reason) => void act(`${base(e.id)}/status`, { method: "PATCH", body: JSON.stringify({ active, reason }) }));
  // D-392: lost phone. Removes their OTP app and signs them out; they set up a new one at the next sign-in.
  const resetOtp = (e: Employee) => withReason(
    `Why reset the OTP for ${e.firstName} ${e.lastName}? They will be signed out and set up a new authenticator app at their next sign-in.`,
    (reason) => void act(`${base(e.id)}/reset-otp`, { method: "POST", body: JSON.stringify({ reason }) },
      `OTP reset for ${e.firstName} ${e.lastName}. They will set up a new authenticator app at their next sign-in.`));
  const filtered = list?.filter((e) => {
    if (!search.trim()) return true;
    const q = search.toLowerCase();
    return `${e.firstName} ${e.lastName}`.toLowerCase().includes(q)
      || e.username.toLowerCase().includes(q)
      || e.email.toLowerCase().includes(q)
      || (ROLE_LABELS[e.jobRole] ?? e.jobRole).toLowerCase().includes(q);
  });

  return (
    <>
      {(canManage || canManageSales) && <AddEmployee request={request} onCreated={load} departments={departments} canAssignRoles={canAssignRoles}
                                                     givable={givableOnCreate} />}
      {changingRole && <ChangeRole request={request} employee={changingRole} choices={roleChoices(changingRole)} onClose={() => setChangingRole(null)}
                                   onSaved={(msg) => { setChangingRole(null); setNotice(msg); load(); }} />}
      {moving && <ChangeDepartments request={request} employee={moving} departments={departments} deptName={deptName}
                                    onClose={() => setMoving(null)}
                                    onSaved={(msg) => { setMoving(null); setNotice(msg); load(); }} />}
      {editing && <EditEmployee request={request} employee={editing} onClose={() => setEditing(null)}
                                onSaved={() => { setEditing(null); load(); }} />}

      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}

      {!list ? (
        <p>Loading…</p>
      ) : (
        <div className="table-card">
          <div className="table-header-bar">
            <div className="table-title-group">
              <Users size={18} aria-hidden="true" />
              <h2>Team roster</h2>
              <span className="count-badge">
                {list.length} {list.length === 1 ? "Employee" : "Employees"}
              </span>
            </div>
            <div className="search-input-wrapper">
              <Search className="search-icon" size={15} aria-hidden="true" />
              <input
                type="search"
                placeholder="Search by name, email, or role…"
                value={search}
                onChange={(ev) => setSearch(ev.target.value)}
                aria-label="Filter employees"
              />
            </div>
          </div>

          <div className="table-container">
            <table className="cards-on-phone">
              <thead>
                <tr>
                  <th>Name</th>
                  <th>Username</th>
                  <th>Email</th>
                  <th>Role</th>
                  <th>Account</th>
                  <th style={{ textAlign: "right" }}>Actions</th>
                </tr>
              </thead>
              <tbody>
                {(filtered ?? []).map((e) => {
                  const statusKey = e.status.toLowerCase();
                  return (
                    <tr key={e.id}>
                      <td>
                        <div className="user-cell">
                          <div className="row-avatar">{getInitials(e.firstName, e.lastName)}</div>
                          <div className="row-user-info">
                            <a className="row-name" href={`#employees/staff/${e.id}`}
                               onClick={(ev) => { ev.preventDefault(); navigate("employees", "staff", e.id); }}>
                              {e.firstName} {e.lastName}
                            </a>
                            <span className="row-sub">{e.mobile}{e.panMasked ? ` · PAN ${e.panMasked}` : ""}</span>
                          </div>
                        </div>
                      </td>
                      <td data-label="Username"><code>{e.username}</code></td>
                      <td data-label="Email">{e.email}</td>
                      <td data-label="Role">
                        <span className={`role-badge role-${e.jobRole.toLowerCase()}`}>
                          {ROLE_LABELS[e.jobRole] ?? e.jobRole}
                        </span>
                        {e.departments && e.departments.length > 0 && (
                          <span className="row-sub" aria-label={`Departments of ${e.firstName} ${e.lastName}`}>
                            {e.departments.map((d, i) => i === 0 ? `${deptName(d)} (main)` : deptName(d)).join(" · ")}
                          </span>
                        )}
                      </td>
                      <td data-label="Account" title={e.statusReason ?? ""}>
                        <span className={`status-pill status-${statusKey}`}>
                          <span className="status-dot"></span>
                          <span>
                            {STATUS_LABELS[e.status] ?? e.status}
                            {e.statusReason ? ` — ${e.statusReason}` : ""}
                          </span>
                        </span>
                      </td>
                      <td className="actions">
                        {mayManage(e) && (e.status === "PENDING_PROVISIONING" || (e.status === "INVITE_EMAIL_FAILED" && !e.identityLinked)) && (
                          <button className="btn-secondary" onClick={() => void act(`${base(e.id)}/retry-provisioning`)}>
                            Retry
                          </button>
                        )}
                        {mayManage(e) && e.identityLinked && ["INVITED", "INVITE_EXPIRED", "INVITE_EMAIL_FAILED"].includes(e.status) && (
                          <button className="btn-outline" onClick={() => void act(`${base(e.id)}/resend-invite`)}>
                            Resend invite
                          </button>
                        )}
                        {mayManage(e) && (
                          <button className="btn-outline" aria-label={`Edit ${e.firstName} ${e.lastName}`} onClick={() => setEditing(e)}>
                            Edit
                          </button>
                        )}
                        {canManage && e.status !== "DISABLED" && (
                          <button className="btn-outline" aria-label={`Change departments for ${e.firstName} ${e.lastName}`} onClick={() => setMoving(e)}>
                            Departments
                          </button>
                        )}
                        {mayManage(e) && e.identityLinked && e.status === "ACTIVE" && e.id !== selfId && (
                          <button className="btn-outline" aria-label={`Reset OTP for ${e.firstName} ${e.lastName}`} onClick={() => resetOtp(e)}>
                            Reset OTP
                          </button>
                        )}
                        {mayManage(e) && e.identityLinked && e.status !== "DISABLED" && (
                          <button className="btn-secondary" onClick={() => setActive(e, false)}>
                            Deactivate
                          </button>
                        )}
                        {mayManage(e) && e.status === "DISABLED" && (
                          <button className="btn-outline" onClick={() => setActive(e, true)}>
                            Activate
                          </button>
                        )}
                        {mayChangeRole(e) && e.status !== "DISABLED" && (
                          <button className="btn-outline" aria-label={`Change role for ${e.firstName} ${e.lastName}`} onClick={() => setChangingRole(e)}>
                            Role
                          </button>
                        )}
                        {showPerformance && e.jobRole === "SALES_EXECUTIVE" && (
                          <button className="btn-outline" aria-label={`View leads for ${e.firstName} ${e.lastName}`}
                                  onClick={() => navigate("employees", "performance", e.username)}>
                            View leads
                          </button>
                        )}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </>
  );
}

/** D-391: name, mobile, WhatsApp opt-in and PAN. Email and username can't change (email is the sign-in). */
function EditEmployee({ request, employee: e, onClose, onSaved }: { request: Request; employee: Employee; onClose: () => void; onSaved: () => void }) {
  const [form, setForm] = useState({ firstName: e.firstName, lastName: e.lastName, mobile: e.mobile, whatsappOptIn: !!e.whatsappOptIn, pan: "" });
  const [fields, setFields] = useState<Record<string, string>>({});
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function save(ev: FormEvent) {
    ev.preventDefault();
    const changes: Record<string, unknown> = {};
    if (form.firstName.trim() !== e.firstName) changes.firstName = form.firstName.trim();
    if (form.lastName.trim() !== e.lastName) changes.lastName = form.lastName.trim();
    if (form.mobile.replace(/[\s-]/g, "") !== e.mobile) changes.mobile = form.mobile;
    if (form.whatsappOptIn !== !!e.whatsappOptIn) changes.whatsappOptIn = form.whatsappOptIn;
    if (form.pan) {
      const pan = panProblem(form.pan);
      if (pan) { setFields({ pan }); return; }   // the server checks it too
      changes.pan = form.pan;
    }
    if (Object.keys(changes).length === 0) { onClose(); return; }
    setBusy(true); setFields({}); setMessage(null);
    try {
      await request<Employee>(`/api/v1/admin/employees/${e.id}`, { method: "PATCH", body: JSON.stringify({ version: e.version, ...changes }) });
      onSaved();
    } catch (err) {
      if (err instanceof ApiError) setFields((err.body as { fields?: Record<string, string> } | null)?.fields ?? {});
      setMessage((err as Error).message);
    } finally {
      setBusy(false);
    }
  }

  const input = (k: "firstName" | "lastName" | "mobile", label: string, type = "text") => (
    <label>{label}
      <input type={type} required value={form[k]} onChange={(ev) => setForm({ ...form, [k]: ev.target.value })} aria-invalid={!!fields[k]} />
      {fields[k] && <small role="alert">{fields[k]}</small>}
    </label>
  );

  return (
    <div className="mem-overlay" onClick={onClose}>
      <aside className="mem-drawer" role="dialog" aria-modal="true" aria-label={`Edit ${e.firstName} ${e.lastName}`} onClick={(ev) => ev.stopPropagation()}>
        <div className="mem-drawer-head">
          <div>
            <span className="mem-tag-label">{e.username} · {e.email}</span>
            <h2><Pencil size={18} aria-hidden="true" /> Edit employee</h2>
          </div>
          <button type="button" className="btn-outline" onClick={onClose} aria-label="Close">
            <X size={16} />
          </button>
        </div>
        <form onSubmit={(ev) => void save(ev)} aria-label="Edit employee">
          {input("firstName", "First name")}
          {input("lastName", "Last name")}
          {input("mobile", "Mobile (e.g. +91 98765 43210)", "tel")}
          <label>New PAN (leave empty to keep {e.panMasked ?? "none"})
            <input type="text" aria-label="New PAN" value={form.pan} maxLength={14} autoComplete="off" spellCheck={false}
                   style={{ textTransform: "uppercase", letterSpacing: "0.08em" }} aria-invalid={!!fields.pan}
                   onChange={(ev) => setForm({ ...form, pan: panNormalised(ev.target.value) })} />
            {fields.pan && <small role="alert">{fields.pan}</small>}
          </label>
          <label className="checkbox-label">
            <input type="checkbox" checked={form.whatsappOptIn} onChange={(ev) => setForm({ ...form, whatsappOptIn: ev.target.checked })} />
            <span>WhatsApp notifications</span>
          </label>
          <small>Email and username can't be changed: to use a different email, deactivate this employee and add a new one.</small>
          {message && <p role="alert">{message}</p>}
          <div className="mem-drawer-actions">
            <button type="button" className="btn-outline" onClick={onClose}>Cancel</button>
            <button type="submit" disabled={busy}>{busy ? "Saving…" : "Save changes"}</button>
          </div>
        </form>
      </aside>
    </div>
  );
}

/**
 * Change departments (2.2-R3 plan §3.4/§3.5, mover rule D-226/D-425). Like a role change it needs a reason and an OTP
 * from the last 5 minutes; without one the app signs in again with the OTP and the admin repeats the change.
 */
function ChangeDepartments({ request, employee: e, departments, deptName, onClose, onSaved }:
  { request: Request; employee: Employee; departments: Department[]; deptName: (c: string) => string; onClose: () => void; onSaved: (msg: string) => void }) {
  const current = e.departments ?? [];
  const [main, setMain] = useState(current[0] ?? "");
  const [extras, setExtras] = useState<string[]>(current.slice(1));
  const [reason, setReason] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const check = main ? moveCheck(e.jobRole, main, deptName) : { problem: "Choose the main department." };
  const unchanged = main === current[0] && extras.filter((c) => c !== main).join() === current.slice(1).join();

  async function save(ev: FormEvent) {
    ev.preventDefault();
    if (check.problem || !reason.trim()) return;
    setBusy(true); setMessage(null);
    try {
      await request<Employee>(`/api/v1/admin/employees/${e.id}/assignment`, {
        method: "PUT",
        body: JSON.stringify({ primaryDepartment: main, departments: extras.filter((c) => c !== main), reason: reason.trim(),
          ...(check.newRole ? { role: check.newRole } : {}) }),
      });
      onSaved(`Departments changed for ${e.firstName} ${e.lastName}. They have been signed out and get the change at their next sign-in.`);
    } catch (err) {
      setMessage((err as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="mem-overlay" onClick={onClose}>
      <aside className="mem-drawer" role="dialog" aria-modal="true" aria-label={`Change departments for ${e.firstName} ${e.lastName}`}
             onClick={(ev) => ev.stopPropagation()}>
        <div className="mem-drawer-head">
          <div>
            <span className="mem-tag-label">{e.username} · {ROLE_LABELS[e.jobRole] ?? e.jobRole}</span>
            <h2><Users size={18} aria-hidden="true" /> Change departments</h2>
          </div>
          <button type="button" className="btn-outline" onClick={onClose} aria-label="Close"><X size={16} /></button>
        </div>
        <form onSubmit={(ev) => void save(ev)} aria-label="Change departments">
          <label>Main department
            <select value={main} onChange={(ev) => setMain(ev.target.value)}>
              {!main && <option value="">Choose…</option>}
              {departments.map((d) => <option key={d.code} value={d.code}>{d.name}</option>)}
            </select>
          </label>
          {check.problem && main && <small role="alert">{check.problem}</small>}
          {check.newRole && (
            <p className="smart-note" role="note">
              Moving to {deptName(main)} changes the role to {ROLE_LABELS[check.newRole]}; the {ROLE_LABELS[e.jobRole] ?? e.jobRole} role is removed.
            </p>
          )}
          <fieldset className="dept-picker">
            <legend>Extra departments</legend>
            <div className="dept-options">
              {departments.filter((d) => d.code !== main).map((d) => (
                <label key={d.code} className="checkbox-label">
                  <input type="checkbox" checked={extras.includes(d.code)}
                         onChange={(ev) => setExtras(ev.target.checked ? [...extras, d.code] : extras.filter((c) => c !== d.code))} />
                  <span>{d.name}</span>
                </label>
              ))}
            </div>
          </fieldset>
          <label>Reason (kept in the audit log)
            <textarea required value={reason} onChange={(ev) => setReason(ev.target.value)} rows={2} />
          </label>
          <small>They will be signed out; the new departments apply at their next sign-in. You may be asked for your OTP.</small>
          {message && <p role="alert">{message}</p>}
          <div className="mem-drawer-actions">
            <button type="button" className="btn-outline" onClick={onClose}>Cancel</button>
            <button type="submit" disabled={busy || !!check.problem || !reason.trim() || unchanged}>
              {busy ? "Saving…" : "Save departments"}
            </button>
          </div>
        </form>
      </aside>
    </div>
  );
}

/**
 * Change role (2.2-R5 D-433, 2.2-R6a D-442): the roles the assignable-roles table lets this caller reach, inside what the
 * main department allows (mover rule D-425; to move department and role together, use Change departments). A role the
 * caller gives directly is saved at once (reason + OTP; the person is signed out, D-434). One that needs approval —
 * a Manager's request (D-222) or the sensitive Administrator role (four-eyes, D-224) — is sent as a role request.
 */
function ChangeRole({ request, employee: e, choices, onClose, onSaved }:
  { request: Request; employee: Employee; choices: { role: string; offer: Exclude<Offer, null> }[]; onClose: () => void; onSaved: (msg: string) => void }) {
  const main = e.departments?.[0];
  const [role, setRole] = useState(e.jobRole);
  const [reason, setReason] = useState("");
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const name = `${e.firstName} ${e.lastName}`;
  const chosen = choices.find((c) => c.role === role)?.offer;
  const optionLabel = (c: { role: string; offer: Exclude<Offer, null> }) => (ROLE_LABELS[c.role] ?? c.role) + (
    c.offer === "FOUR_EYES" ? " — needs a second Administrator" : c.offer === "REQUEST" ? " — needs approval" : "");

  async function save(ev: FormEvent) {
    ev.preventDefault();
    if (!chosen || !reason.trim()) return;
    setBusy(true); setMessage(null);
    try {
      if (chosen === "GIVE") {
        await request<Employee>(`/api/v1/admin/employees/${e.id}/role`, { method: "PUT", body: JSON.stringify({ role, reason: reason.trim() }) });
        onSaved(`${name} is now ${ROLE_LABELS[role]}. They have been signed out and get the new role at their next sign-in.`);
      } else {
        await request(`/api/v1/admin/employees/${e.id}/role-requests`, { method: "POST", body: JSON.stringify({ toRole: role, reason: reason.trim() }) });
        onSaved(chosen === "FOUR_EYES"
          ? `Request sent. Another Administrator must approve it before ${name} becomes ${ROLE_LABELS[role]}.`
          : `Request sent. An Administrator decides; ${name} keeps the current role until then.`);
      }
    } catch (err) {
      setMessage((err as Error).message);
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="mem-overlay" onClick={onClose}>
      <aside className="mem-drawer" role="dialog" aria-modal="true" aria-label={`Change role for ${name}`} onClick={(ev) => ev.stopPropagation()}>
        <div className="mem-drawer-head">
          <div>
            <span className="mem-tag-label">{e.username} · {ROLE_LABELS[e.jobRole] ?? e.jobRole}</span>
            <h2><BadgeCheck size={18} aria-hidden="true" /> Change role</h2>
          </div>
          <button type="button" className="btn-outline" onClick={onClose} aria-label="Close"><X size={16} /></button>
        </div>
        <form onSubmit={(ev) => void save(ev)} aria-label="Change role">
          <label>New role
            <select value={role} onChange={(ev) => setRole(ev.target.value)}>
              <option value={e.jobRole}>{ROLE_LABELS[e.jobRole] ?? e.jobRole}</option>
              {choices.map((c) => <option key={c.role} value={c.role}>{optionLabel(c)}</option>)}
            </select>
          </label>
          {main && ROLES_FOR_MAIN[main] && <small>Roles allowed for the main department; to move department too, use Departments.</small>}
          {chosen === "FOUR_EYES" && (
            <p className="smart-note" role="note">The {ROLE_LABELS[role]} role is sensitive: another Administrator must approve this request. You may be asked for your OTP.</p>
          )}
          {chosen === "REQUEST" && (
            <p className="smart-note" role="note">This sends a request: an Administrator decides, and nothing changes until then.</p>
          )}
          <label>Reason (kept in the audit log)
            <textarea required value={reason} onChange={(ev) => setReason(ev.target.value)} rows={2} />
          </label>
          {chosen === "GIVE" && <small>They will be signed out at once; the new role applies at their next sign-in. You may be asked for your OTP.</small>}
          {message && <p role="alert">{message}</p>}
          <div className="mem-drawer-actions">
            <button type="button" className="btn-outline" onClick={onClose}>Cancel</button>
            <button type="submit" disabled={busy || !chosen || !reason.trim()}>
              {busy ? "Saving…" : chosen && chosen !== "GIVE" ? "Send for approval" : "Save role"}
            </button>
          </div>
        </form>
      </aside>
    </div>
  );
}

function AddEmployee({ request, onCreated, departments, canAssignRoles, givable }:
  { request: Request; onCreated: () => void; departments: Department[]; canAssignRoles: boolean; givable: string[] }) {
  const [form, setForm] = useState(EMPTY);
  // 2.2-R3: a Sales Executive's main department is Sales (D-425); extra departments are optional.
  const [extras, setExtras] = useState<string[]>([]);
  // One key per submission: a double click or network retry can't create the employee twice.
  const [key, setKey] = useState(() => crypto.randomUUID());
  const [fields, setFields] = useState<Record<string, string>>({});
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const set = (k: keyof typeof EMPTY) => (v: string | boolean) => setForm({ ...form, [k]: v });
  // The main department follows the role (server default, D-433): Sales, or Membership for the Membership role.
  const main = MAIN_FOR_ROLE[form.jobRole] ?? "SALES";

  async function submit(ev: FormEvent) {
    ev.preventDefault();
    const pan = panProblem(form.pan);
    if (pan) { setFields({ pan }); setMessage(null); return; }   // the server checks it too
    setBusy(true); setFields({}); setMessage(null);
    try {
      const e = await request<Employee>("/api/v1/admin/employees", {
        method: "POST", headers: { "Idempotency-Key": key },
        body: JSON.stringify(departments.length ? { ...form, primaryDepartment: main, departments: extras.filter((c) => c !== main) } : form),
      });
      setMessage(e.status === "INVITED"
        ? `${e.firstName} ${e.lastName} was invited. They will get an email to verify their address and set a password.`
        : `${e.firstName} ${e.lastName} was saved. ${e.statusReason ?? "Account setup will finish automatically."}`);
      setForm(EMPTY); setExtras([]); setKey(crypto.randomUUID()); onCreated();
    } catch (err) {
      if (err instanceof ApiError) {
        setFields((err.body as { fields?: Record<string, string> } | null)?.fields ?? {});
        if (err.status !== 422) setKey(crypto.randomUUID()); // corrected input = a new request
      }
      setMessage((err as Error).message);
    } finally {
      setBusy(false);
    }
  }

  const input = (k: "firstName" | "lastName" | "email" | "username" | "mobile", label: string, type = "text", placeholder = "") => (
    <label>{label}
      <input
        type={type}
        required
        value={form[k]}
        placeholder={placeholder}
        onChange={(e) => set(k)(e.target.value)}
        aria-invalid={!!fields[k]}
      />
      {fields[k] && <small role="alert">{fields[k]}</small>}
    </label>
  );

  return (
    <div className="form-card">
      <div className="form-header">
        <div>
          <h2>
            <UserPlus size={18} aria-hidden="true" />
            Add employee
          </h2>
        </div>
      </div>

      <form onSubmit={(e) => void submit(e)} aria-label="Add employee">
        <div className="form-row two-col">
          {input("firstName", "First name", "text", "e.g. Rohan")}
          {input("lastName", "Last name", "text", "e.g. Sharma")}
        </div>

        <div className="form-row three-col">
          {input("email", "Email", "email", "name@example.com")}
          {input("username", "Username", "text", "e.g. rohan")}
          {input("mobile", "Mobile (e.g. +91 98765 43210)", "tel", "+91 98765 43210")}
        </div>

        <div className="form-row two-col">
          <label>PAN
            <input
              type="text"
              aria-label="PAN"
              required
              value={form.pan}
              placeholder="e.g. ABCPE1234F"
              autoComplete="off"
              spellCheck={false}
              maxLength={14}
              style={{ textTransform: "uppercase", letterSpacing: "0.08em" }}
              onChange={(e) => set("pan")(panNormalised(e.target.value))}
              aria-invalid={!!fields.pan || (form.pan.length === 10 && !!panProblem(form.pan))}
            />
            {fields.pan ? <small role="alert">{fields.pan}</small>
              : form.pan.length === 10 && (panProblem(form.pan)
                ? <span className="smart-pill bad" aria-live="polite">{panProblem(form.pan)}</span>
                : <span className="smart-pill ok" aria-live="polite">Valid PAN · saved as {maskPan(form.pan)}</span>)}
            <span className="smart-note">Only a masked PAN is stored; the full number is never kept.</span>
          </label>
        </div>

        {canAssignRoles ? (
          <div className="form-row two-col">
            <label>Job role
              <select value={form.jobRole} onChange={(e) => set("jobRole")(e.target.value)}>
                {givable.map((r) => <option key={r} value={r}>{ROLE_LABELS[r]}</option>)}
              </select>
              {fields.jobRole && <small role="alert">{fields.jobRole}</small>}
            </label>
          </div>
        ) : (
          <div className="role-fixed">
            <span className="role-badge role-sales_executive">Sales executive</span>
            <small>Front desk, guest bookings &amp; enquiries. Only Sales Executive accounts can be created.</small>
          </div>
        )}

        {departments.length > 0 && (
          <fieldset className="dept-picker">
            <legend>Departments</legend>
            <small>Main department: <strong>{departments.find((d) => d.code === main)?.name ?? main}</strong>. Extra departments (optional):</small>
            <div className="dept-options">
              {departments.filter((d) => d.code !== main).map((d) => (
                <label key={d.code} className="checkbox-label">
                  <input type="checkbox" checked={extras.includes(d.code)}
                         onChange={(ev) => setExtras(ev.target.checked ? [...extras, d.code] : extras.filter((c) => c !== d.code))} />
                  <span>{d.name}</span>
                </label>
              ))}
            </div>
            {fields.departments && <small role="alert">{fields.departments}</small>}
            {fields.primaryDepartment && <small role="alert">{fields.primaryDepartment}</small>}
          </fieldset>
        )}

        <div className="form-footer">
          <label className="checkbox-label">
            <input
              type="checkbox"
              checked={form.whatsappOptIn}
              onChange={(e) => set("whatsappOptIn")(e.target.checked)}
            />
            <span>WhatsApp notifications</span>
          </label>

          <button type="submit" disabled={busy}>
            {busy ? (
              <>
                <RefreshCw size={14} style={{ animation: "spin 1s linear infinite" }} aria-hidden="true" />
                <span>Saving…</span>
              </>
            ) : (
              <>
                <UserPlus size={14} aria-hidden="true" />
                <span>Add employee</span>
              </>
            )}
          </button>
        </div>

        {message && <p role="status">{message}</p>}
      </form>
    </div>
  );
}

interface AuditEntry { id: string; occurredAt: string; actor: string; action: string; entityId: string | null; reason: string | null; outcome: string }

export function AuditLog({ request }: { request: Request }) {
  const [rows, setRows] = useState<AuditEntry[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    request<Page<AuditEntry>>("/api/v1/admin/audit?size=100").then((p) => setRows(p.items), (e: Error) => setError(e.message));
  }, [request]);

  return (
    <section>
      <header className="page-head">
        <p className="page-kicker">Security</p>
        <h1>Audit log</h1>
      </header>

      {error && <p role="alert">{error}</p>}

      {!rows ? (
        <p>Loading…</p>
      ) : (
        <div className="table-card">
          <div className="table-header-bar">
            <div className="table-title-group">
              <Shield size={18} aria-hidden="true" />
              <h2>Events</h2>
              <span className="count-badge">{rows.length}</span>
            </div>
          </div>
          <div className="table-container">
            <table className="cards-on-phone">
              <thead>
                <tr>
                  <th>When</th>
                  <th>Who</th>
                  <th>What</th>
                  <th>Reason</th>
                  <th>Outcome</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => {
                  const isSuccess = r.outcome.toUpperCase() === "SUCCESS";
                  return (
                    <tr key={r.id}>
                      <td data-label="When" className="audit-when">
                        {new Date(r.occurredAt).toLocaleString("en-IN", { dateStyle: "medium", timeStyle: "short" })}
                      </td>
                      <td data-label="Who">
                        <strong className="audit-actor">{r.actor}</strong>
                      </td>
                      <td data-label="What">
                        <code className="audit-action">{r.action}</code>
                      </td>
                      <td data-label="Reason" className={r.reason ? "" : "is-empty"}>{r.reason ?? "—"}</td>
                      <td data-label="Outcome">
                        <span className={`status-pill ${isSuccess ? "status-active" : "status-failed"}`}>
                          <span className="status-dot"></span>
                          <span>{r.outcome}</span>
                        </span>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </section>
  );
}
