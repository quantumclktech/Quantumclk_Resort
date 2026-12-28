import { useEffect, useState, type ComponentType } from "react";
import type { Me } from "./api";
import { AuditLog, Employees } from "./Employees";
import { ROLE_LABELS } from "./roles";
import { Memberships } from "./Memberships";
import { Rooms } from "./rooms/Rooms";
import { Housekeeping } from "./housekeeping/Housekeeping";
import { Can, PermissionsProvider, usePermission } from "./permissions";
import { useRoute } from "./route";
import { RolePreviews } from "./dashboards/RolePreviews";
import { previewsEnabled } from "./dashboards/registry";
import {
  ArrowRight,
  Award,
  BedDouble,
  Brush,
  Inbox,
  LayoutDashboard,
  LogOut,
  Moon,
  PanelsTopLeft,
  Plus,
  ShieldCheck,
  Sun,
  Users,
} from "lucide-react";

export const MODULE_LABELS: Record<string, string> = {
  dashboard: "Dashboard",
  employees: "Employees",
  leads: "Leads",
  memberships: "Memberships",
  audit: "Audit log",
  rooms: "Rooms",
  housekeeping: "Housekeeping",
};

export const MODULE_ICONS: Record<string, ComponentType<{ size?: number; className?: string }>> = {
  dashboard: LayoutDashboard,
  employees: Users,
  memberships: Award,
  audit: ShieldCheck,
  leads: Inbox,
  rooms: BedDouble,
  housekeeping: Brush,
};

/** Friendly names for the job roles (REQ-IAM-008; 2.2-R5 names in roles.ts). */
export { ROLE_LABELS };

/** The workspaces offered on the start screen. Both open the same Auth0 sign-in: the card only
 *  starts the flow, the account's role decides what loads (backend enforces every request). */
const WORKSPACES = [
  { role: "ADMIN", title: "Sales Admin", detail: "Sales team, lead performance and the audit log" },
  { role: "SALES_EXECUTIVE", title: "Sales Executive", detail: "Loyalty Membership registrations" },
];

/** What each module is for, in one line, for the dashboard. */
export const MODULE_LINES: Record<string, string> = {
  employees: "Staff accounts and invitations",
  memberships: "Register Loyalty members and verify payments",
  audit: "Every access and role change, as it happened",
  leads: "Guest enquiries from the website",
  rooms: "The live room board, room types, zones and blocks",
  housekeeping: "Rooms to clean and rooms to inspect",
};

const BRAND = import.meta.env.BASE_URL + "brand/";

function getInitials(first?: string, last?: string) {
  return `${first?.[0] ?? ""}${last?.[0] ?? ""}`.toUpperCase() || "GH";
}

export function SignIn({ onSignIn, error }: { onSignIn: () => void; error?: string }) {
  return (
    <div className="signin">
      <div className="signin-art" aria-hidden="true">
        <img src={BRAND + "logo-light.png"} alt="" className="signin-art-logo" />
        <p className="signin-art-line">Staff console</p>
        <svg className="signin-hills" viewBox="0 0 600 160" preserveAspectRatio="none">
          <path d="M0 160 C 120 60 220 40 300 90 C 380 40 480 50 600 120 L 600 160 Z" />
          <path d="M0 160 C 140 100 260 90 360 120 C 440 100 520 110 600 140 L 600 160 Z" />
        </svg>
      </div>
      <main className="signin-card">
        <img src={BRAND + "logo-color.png"} alt="Golden Hills Resort" className="signin-logo" />
        <h1>Sign in to the staff console</h1>
        <p>Choose your workspace. Your account decides what opens.</p>
        {error && <p className="signin-error" role="alert">{error}</p>}
        <div className="role-picker">
          {WORKSPACES.map((w) => (
            <button key={w.role} type="button" className="role-choice" onClick={onSignIn}>
              <span className="role-choice-text">
                <strong>{w.title}</strong>
                <small>{w.detail}</small>
              </span>
              <ArrowRight size={18} className="role-choice-arrow" aria-hidden="true" />
            </button>
          ))}
        </div>
        <p className="hint">The card only starts the sign-in; no password is asked for here.</p>
      </main>
    </div>
  );
}

type Request = <T>(path: string, init?: RequestInit) => Promise<T>;

/** Light or dark, remembered per browser; follows the system the first time. */
function useTheme() {
  const [theme, setTheme] = useState<"light" | "dark">(() => {
    try {
      const saved = localStorage.getItem("gh_erp_theme");
      if (saved === "dark" || saved === "light") return saved;
      if (typeof window.matchMedia === "function" && window.matchMedia("(prefers-color-scheme: dark)").matches) return "dark";
    } catch {
      // storage or matchMedia unavailable (private window, tests): light
    }
    return "light";
  });

  useEffect(() => {
    const root = document.documentElement;
    root.classList.toggle("dark", theme === "dark");
    root.setAttribute("data-theme", theme);
    try { localStorage.setItem("gh_erp_theme", theme); } catch { /* not remembered */ }
  }, [theme]);

  return [theme, () => setTheme((t) => (t === "light" ? "dark" : "light"))] as const;
}

export function Dashboard({ loadMe, onSignOut, request }: { loadMe: () => Promise<Me>; onSignOut: () => void; request?: Request }) {
  const [me, setMe] = useState<Me | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    loadMe().then(setMe, (e: Error) => setError(e.message || "Could not load your profile."));
  }, [loadMe]);

  if (error) {
    return (
      <main className="erp-state">
        <p role="alert">{error}</p>
        <button onClick={onSignOut}>Sign out</button>
      </main>
    );
  }

  if (!me) {
    return (
      <main className="erp-state">
        <span className="erp-spinner" aria-hidden="true" />
        <p>Loading…</p>
      </main>
    );
  }

  // Signed in, but the token opens no module (2.2-R4, D-430): say so rather than show an empty dashboard.
  if (me.modules.length === 0) {
    return (
      <main className="erp-state">
        <p role="alert">Your account has no ERP screens yet. Ask an administrator.</p>
        <button onClick={onSignOut}>Sign out</button>
      </main>
    );
  }

  return (
    <PermissionsProvider permissions={me.permissions}>
      <Console me={me} onSignOut={onSignOut} request={request} />
    </PermissionsProvider>
  );
}

function Console({ me, onSignOut, request }: { me: Me; onSignOut: () => void; request?: Request }) {
  const [page, sub] = useRoute();   // "#employees/performance/rohan" → "employees", "performance"
  const [theme, toggleTheme] = useTheme();
  // Visibility only; the backend checks every request (AUTHENTICATION §5 step 6).
  const canVerifyMemberships = usePermission("memberships.read_all");
  const canManageEmployees = usePermission("employees.manage");
  // 2.2-R5 (D-433): a Sales Admin manages Sales Executives only; an Administrator gives the three ERP roles.
  const canManageSales = usePermission("employees.manage_sales");
  const canAssignRoles = usePermission("roles.assign");
  // 2.2-R6a: a Manager asks for roles (D-441); an audit reader sees a staff member's access history.
  const canRequestRoles = usePermission("roles.request");
  const canReadAudit = usePermission("audit.read");
  // 2.2-R6b (D-453): temporary access for one person, given by grants.manage holders.
  const canManageGrants = usePermission("grants.manage");
  const canRegisterMembers = usePermission("memberships.register");
  // Sales Performance (D-137) follows the permission, never the role name (ADR-007, D-420).
  const isSalesAdmin = usePermission("leads.report");
  // Role previews (2.2-P1, D-437): sample dashboards for roles not built yet. Not a module: shown to whoever can
  // assign roles, while VITE_ROLE_PREVIEWS allows it. They make no request.
  const canPreview = canAssignRoles && previewsEnabled();
  const previewing = canPreview && page === "previews";

  // Live figures for the dashboard (only roles that have one, e.g. Manager)
  const [employeeCount, setEmployeeCount] = useState<number | null>(null);
  const [pendingMemberships, setPendingMemberships] = useState<number | null>(null);
  const [auditCount, setAuditCount] = useState<number | null>(null);

  const hasDashboard = me.modules.includes("dashboard");
  useEffect(() => {
    if (!request || !hasDashboard) return;
    if (me.modules.includes("employees")) {
      request<{ total: number }>("/api/v1/admin/employees?size=1").then((p) => setEmployeeCount(p.total)).catch(() => {});
    }
    if (canVerifyMemberships) {
      request<{ total: number; pendingCount: number | null }>("/api/v1/admin/memberships?status=PENDING_VERIFICATION&size=1")
        .then((p) => setPendingMemberships(p.pendingCount ?? p.total)).catch(() => {});
    }
    if (me.modules.includes("audit")) {
      request<{ total: number }>("/api/v1/admin/audit?size=1").then((p) => setAuditCount(p.total)).catch(() => {});
    }
  }, [request, me, hasDashboard, canVerifyMemberships]);

  const name = me.employee ? `${me.employee.firstName} ${me.employee.lastName}` : null;
  const initials = me.employee ? getInitials(me.employee.firstName, me.employee.lastName) : "GH";
  const friendlyRole = me.roles.map((r) => ROLE_LABELS[r] ?? r).join(", ") || "no role";
  // Without a "dashboard" module the first module is the home page: Memberships for a Sales Executive (shown as
  // "Dashboard", D-135), Employees for the Sales Admin (keeps its name, D-137).
  // A Manager with rooms starts on the room board; the dashboard stays in the menu (2.3-M5, D-482).
  const home = !hasDashboard ? me.modules[0] : me.modules.includes("rooms") ? "rooms" : "dashboard";
  // A link to a module this account doesn't have (e.g. #audit for a Sales Executive) says so (2.2-R4, D-430);
  // an unknown hash just opens the home page.
  const refused = page && !me.modules.includes(page) && page in MODULE_LABELS ? page : null;
  const current = page && me.modules.includes(page) ? page : home;
  const label = (m: string) => (m === home && m === "memberships" ? "Dashboard" : MODULE_LABELS[m] ?? m);
  const icon = (m: string) => (m === home && m === "memberships" ? LayoutDashboard : MODULE_ICONS[m] ?? LayoutDashboard);

  const navigateTo = (mod: string) => { window.location.hash = `#${mod}`; };
  const today = new Date().toLocaleDateString("en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric" });

  /* The figures this person can open, each with its live count. */
  const figures = [
    me.modules.includes("employees") && { id: "employees", label: "Employees", value: employeeCount },
    me.modules.includes("audit") && { id: "audit", label: "Audit events", value: auditCount },
  ].filter(Boolean) as { id: string; label: string; value: number | null }[];
  const otherModules = me.modules.filter((m) => m !== "dashboard");

  return (
    <div className="erp">
      <aside className="erp-side">
        <div className="erp-brand">
          <img src={BRAND + "logo-light.png"} alt="Golden Hills Resort" />
          <span>Staff console</span>
        </div>

        <nav aria-label="Modules" className="erp-nav">
          {/* Visibility only; the backend checks every request (AUTHENTICATION §5 step 6). */}
          {me.modules.map((m) => {
            const isActive = !refused && !previewing && current === m;
            const Icon = icon(m);
            return (
              <a
                key={m}
                href={`#${m}`}
                className={`erp-nav-item${isActive ? " active" : ""}`}
                data-active={isActive}
                aria-current={isActive ? "page" : undefined}
              >
                <Icon size={18} aria-hidden="true" />
                <span>{label(m)}</span>
              </a>
            );
          })}
          {canPreview && (
            <a href="#previews" className={`erp-nav-item${previewing ? " active" : ""}`} data-active={previewing}
               aria-current={previewing ? "page" : undefined}>
              <PanelsTopLeft size={18} aria-hidden="true" />
              <span>Role previews</span>
              <span className="erp-preview">Preview</span>
            </a>
          )}
        </nav>

        <div className="erp-user">
          <span className="erp-user-avatar" aria-hidden="true">{initials}</span>
          <span className="erp-user-info">
            <span className="erp-user-name">{name ?? "Signed in"}</span>
            <span className="erp-user-role">{friendlyRole}</span>
          </span>
          <button type="button" className="erp-signout" onClick={onSignOut} title="End session" aria-label="Sign out">
            <LogOut size={16} aria-hidden="true" />
          </button>
        </div>
      </aside>

      <div className="erp-main">
        <header className="erp-top">
          <p className="erp-top-title">{refused ? "No access" : previewing ? "Role previews" : label(current)}</p>
          <div className="erp-top-actions">
            <button
              type="button"
              className="erp-icon-btn"
              onClick={toggleTheme}
              title={`Switch to ${theme === "light" ? "dark" : "light"} mode`}
              aria-label="Toggle theme"
            >
              {theme === "light" ? <Moon size={17} /> : <Sun size={17} />}
            </button>
          </div>
        </header>

        <main className="erp-canvas">
          {refused ? (
            <section className="erp-noaccess">
              <p role="alert" className="erp-notice">You don't have access to {MODULE_LABELS[refused]}.</p>
              <button type="button" className="btn-secondary" onClick={() => navigateTo(home)}>Go to your home page</button>
            </section>
          ) : previewing ? (
            <RolePreviews role={sub} />
          ) : !name ? (
            <p role="alert" className="erp-notice">Your sign-in works, but your ERP employee record is not set up yet. Ask an administrator.</p>
          ) : current === "employees" && request ? (
            <Employees request={request} canManage={canManageEmployees} canManageSales={canManageSales} canAssignRoles={canAssignRoles}
                       canRequestRoles={canRequestRoles} canReadAudit={canReadAudit} canManageGrants={canManageGrants}
                       showPerformance={isSalesAdmin}
                       selfId={me.employee?.id} />
          ) : current === "memberships" && request ? (
            <Memberships me={me} request={request} />
          ) : current === "audit" && request ? (
            <AuditLog request={request} />
          ) : current === "rooms" && request ? (
            <Rooms request={request} />
          ) : current === "housekeeping" && request ? (
            <Housekeeping request={request} />
          ) : (
            <section className="dash">
              <header className="page-head">
                <p className="page-kicker">{today}</p>
                <h1>Welcome, {name}</h1>
                <p>Golden Hills Resort, Biligi · {otherModules.length} {otherModules.length === 1 ? "workspace" : "workspaces"} open to you</p>
              </header>

              {/* The one thing waiting on this person: payments to verify. */}
              {canVerifyMemberships && me.modules.includes("memberships") && (
                <button type="button" className="dash-lead" onClick={() => navigateTo("memberships")}>
                  <span className="dash-lead-label">Loyalty memberships waiting to be verified</span>
                  <span className="dash-lead-figure">{pendingMemberships ?? "—"}</span>
                  <span className="dash-lead-cta">Open the verification queue <ArrowRight size={16} aria-hidden="true" /></span>
                  <svg className="dash-lead-hills" viewBox="0 0 400 120" preserveAspectRatio="none" aria-hidden="true">
                    <path d="M0 120 C 80 40 150 30 210 70 C 270 30 340 40 400 90 L 400 120 Z" />
                  </svg>
                </button>
              )}

              {figures.length > 0 && (
                <div className="dash-figures">
                  {figures.map((f) => (
                    <button key={f.id} type="button" className="dash-figure" onClick={() => navigateTo(f.id)}>
                      <span className="dash-figure-label">{f.label}</span>
                      <span className="dash-figure-value">{f.value ?? "—"}</span>
                      <ArrowRight size={16} className="dash-figure-arrow" aria-hidden="true" />
                    </button>
                  ))}
                </div>
              )}

              {(canManageEmployees || canRegisterMembers) && (
                <div className="dash-actions">
                  <Can permission="employees.manage">
                    <button type="button" className="btn-secondary" onClick={() => navigateTo("employees")}>
                      <Plus size={15} aria-hidden="true" />
                      <span>Add employee</span>
                    </button>
                  </Can>
                  <Can permission="memberships.register">
                    <button type="button" className="btn-secondary" onClick={() => navigateTo("memberships")}>
                      <Plus size={15} aria-hidden="true" />
                      <span>Register member</span>
                    </button>
                  </Can>
                </div>
              )}

              {otherModules.length > 0 && (
                <div className="dash-modules">
                  <h2>Your workspaces</h2>
                  <ul>
                    {otherModules.map((m) => {
                      const Icon = MODULE_ICONS[m] ?? LayoutDashboard;
                      return (
                        <li key={m}>
                          <button type="button" className="dash-module" onClick={() => navigateTo(m)}>
                            <span className="dash-module-icon" aria-hidden="true"><Icon size={18} /></span>
                            <span className="dash-module-text">
                              <strong>{MODULE_LABELS[m] ?? m}</strong>
                              <small>{MODULE_LINES[m] ?? ""}</small>
                            </span>
                            <ArrowRight size={16} className="dash-module-arrow" aria-hidden="true" />
                          </button>
                        </li>
                      );
                    })}
                  </ul>
                </div>
              )}
            </section>
          )}
        </main>
      </div>
    </div>
  );
}
