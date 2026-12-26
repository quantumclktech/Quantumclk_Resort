// 2.2-R6b slice 4 (plan §3.9; D-453…D-456): temporary access on the staff page, grant requests, Permissions "+ N temporary".
import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { Employees, type Employee } from "./Employees";
import { PermissionsProvider } from "./permissions";
import { DEFAULT_RULES } from "./roles";

afterEach(() => { cleanup(); vi.restoreAllMocks(); window.location.hash = ""; });

type Req = <T>(path: string, init?: RequestInit) => Promise<T>;

const exec: Employee = { id: "e1", firstName: "Ravi", lastName: "Kumar", email: "ravi@example.test", username: "ravi", mobile: "+919876543210",
  jobRole: "SALES_EXECUTIVE", status: "ACTIVE", statusReason: null, identityLinked: true, departments: ["SALES"] };
const DEPTS = [{ code: "SALES", name: "Sales" }];
const ADMIN_PERMS = ["employees.read", "employees.manage", "roles.assign", "grants.manage", "audit.read", "memberships.read_all",
  "memberships.verify", "leads.read_team"];

const PERMS = [
  { code: "memberships.read_all", module: "memberships", control: "VIEW", label: "View all memberships", description: "d", sensitive: false,
    status: "ENFORCED", holders: ["ADMIN", "MANAGER"], temporaryHolders: 1 },
  { code: "memberships.register", module: "memberships", control: "CREATE", label: "Register members", description: "d", sensitive: false,
    status: "ENFORCED", holders: ["ADMIN", "SALES_EXECUTIVE"], temporaryHolders: 0 },
  { code: "employees.manage", module: "employees", control: "EDIT", label: "Manage employees", description: "d", sensitive: true,
    status: "ENFORCED", holders: ["ADMIN"], temporaryHolders: 0 },
  { code: "leads.assign", module: "leads", control: "EDIT", label: "Assign leads", description: "d", sensitive: false,
    status: "RESERVED", holders: ["ADMIN"], temporaryHolders: 0 },
  { code: "leads.read_team", module: "leads", control: "VIEW", label: "View the team's leads", description: "d", sensitive: false,
    status: "MENU", holders: ["ADMIN", "MANAGER"], temporaryHolders: 0 },
  { code: "audit.read", module: "audit", control: "VIEW", label: "View the audit log", description: "d", sensitive: false,
    status: "ENFORCED", holders: ["ADMIN"], temporaryHolders: 0 },
];

const grant = (over: Record<string, unknown> = {}) => ({
  id: "g1", employeeId: "e1", employeeName: "Ravi Kumar", username: "ravi", permission: "memberships.read_all",
  permissionLabel: "View all memberships", sensitive: false, kind: "DIRECT", durationHours: 72, reason: "Covers the membership desk",
  status: "ACTIVE", requestedBy: "a1", requestedByName: "Asha Rao", requestedAt: "2026-12-26T08:00:00Z", decidedBy: null,
  decidedByName: null, decidedAt: null, decisionReason: null, startsAt: "2026-12-26T08:00:00Z",
  expiresAt: new Date(Date.now() + 5 * 3600_000).toISOString(), endedAt: null, endedByName: null, endReason: null, ...over,
});

function api(gets: Record<string, unknown>, sent: { path: string; init?: RequestInit }[] = []): Req {
  return vi.fn(async (path: string, init?: RequestInit) => {
    if (init?.method && init.method !== "GET") { sent.push({ path, init }); return grant(); }
    const hit = Object.entries(gets).sort((a, b) => b[0].length - a[0].length).find(([p]) => path.startsWith(p));
    if (!hit) throw new Error("unexpected " + path);
    return hit[1];
  }) as unknown as Req;
}
const page = (items: Employee[]) => ({ items, page: 0, size: 100, total: items.length });

function staffPage(req: Req, perms: string[], manage: boolean) {
  window.location.hash = "#employees/staff/e1";
  return render(
    <PermissionsProvider permissions={perms}>
      <Employees request={req} canManage canAssignRoles={perms.includes("roles.assign")} canManageGrants={manage} selfId="a1" />
    </PermissionsProvider>,
  );
}

describe("Temporary access on the staff page", () => {
  const gets = (grants: unknown[]) => ({ "/api/v1/admin/employees/e1/grants": grants, "/api/v1/admin/employees/e1": exec,
    "/api/v1/admin/employees?": page([exec]), "/api/v1/admin/departments": DEPTS, "/api/v1/admin/role-rules": DEFAULT_RULES,
    "/api/v1/admin/permissions": PERMS, "/api/v1/admin/role-requests": [] });

  it("shows active grants with the time left and older ones as history", async () => {
    staffPage(api(gets([grant(), grant({ id: "g0", status: "REVOKED", permissionLabel: "View the audit log", endReason: "Desk covered" })])),
      ADMIN_PERMS, true);
    const section = await screen.findByRole("region", { name: "Temporary access" });
    const active = within(section).getByRole("row", { name: /View all memberships/ });
    expect(within(active).getByText(/left/)).toBeTruthy();
    expect(within(active).getByRole("button", { name: "Revoke View all memberships" })).toBeTruthy();
    expect(within(within(section).getByRole("row", { name: /View the audit log/ })).getByText(/Revoked/)).toBeTruthy();
  });

  it("without grants.manage it is read-only", async () => {
    staffPage(api(gets([grant()])), ["employees.read"], false);
    const section = await screen.findByRole("region", { name: "Temporary access" });
    expect(within(section).queryByRole("button", { name: /Revoke|Give temporary access/ })).toBeNull();
  });

  it("the picker offers only permissions in use, held by me, not from the role and not already open; sensitive ones are marked", async () => {
    const sent: { path: string; init?: RequestInit }[] = [];
    staffPage(api(gets([grant()]), sent), ADMIN_PERMS, true);
    fireEvent.click(await screen.findByRole("button", { name: "Give temporary access" }));
    const dialog = await screen.findByRole("dialog", { name: /Give temporary access to Ravi Kumar/ });
    const options = within(dialog).getAllByRole("option").map((o) => o.textContent);
    expect(options.some((o) => o?.includes("Manage employees") && o.includes("second Administrator"))).toBe(true);
    expect(options.some((o) => o?.includes("View the team's leads"))).toBe(true);   // MENU
    expect(options.some((o) => o?.includes("View the audit log"))).toBe(true);
    expect(options.some((o) => o?.includes("View all memberships"))).toBe(false);   // already active
    expect(options.some((o) => o?.includes("Register members"))).toBe(false);       // the role gives it
    expect(options.some((o) => o?.includes("Assign leads"))).toBe(false);           // not built yet

    fireEvent.change(within(dialog).getByLabelText("Permission"), { target: { value: "audit.read" } });
    fireEvent.change(within(dialog).getByLabelText("For"), { target: { value: "2" } });
    fireEvent.change(within(dialog).getByLabelText("Unit"), { target: { value: "days" } });
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "Checks the audit trail this weekend" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Give access" }));
    await screen.findByText(/Temporary access given/);
    expect(sent[0].path).toBe("/api/v1/admin/employees/e1/grants");
    expect(JSON.parse(sent[0].init!.body as string)).toEqual({ permission: "audit.read", hours: 48, reason: "Checks the audit trail this weekend" });
  });

  it("refuses more than 7 days in the form", async () => {
    staffPage(api(gets([])), ADMIN_PERMS, true);
    fireEvent.click(await screen.findByRole("button", { name: "Give temporary access" }));
    const dialog = await screen.findByRole("dialog", { name: /Give temporary access/ });
    fireEvent.change(within(dialog).getByLabelText("For"), { target: { value: "8" } });
    fireEvent.change(within(dialog).getByLabelText("Unit"), { target: { value: "days" } });
    expect(within(dialog).getByText(/at most 7 days/)).toBeTruthy();
    expect((within(dialog).getByRole("button", { name: "Give access" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("Revoke asks for a reason and sends it", async () => {
    const sent: { path: string; init?: RequestInit }[] = [];
    vi.spyOn(window, "prompt").mockReturnValue("Desk covered again");
    staffPage(api(gets([grant()]), sent), ADMIN_PERMS, true);
    fireEvent.click(await screen.findByRole("button", { name: "Revoke View all memberships" }));
    await screen.findByText(/Revoked/);
    expect(sent[0].path).toBe("/api/v1/admin/grants/g1/revoke");
    expect(JSON.parse(sent[0].init!.body as string)).toEqual({ reason: "Desk covered again" });
  });
});

describe("Grant requests and the Permissions screen", () => {
  it("the Requests tab lists waiting grants: another Administrator approves, the requester cancels", async () => {
    window.location.hash = "#employees/requests";
    const waiting = [grant({ id: "w1", status: "PENDING", kind: "FOUR_EYES", permission: "employees.manage", permissionLabel: "Manage employees",
      sensitive: true, expiresAt: null, startsAt: null, requestedBy: "a2", requestedByName: "Anil Das" }),
      grant({ id: "w2", status: "PENDING", kind: "FOUR_EYES", permission: "roles.assign", permissionLabel: "Change job roles", sensitive: true,
        expiresAt: null, startsAt: null, employeeName: "Gita Menon" })];
    render(
      <PermissionsProvider permissions={ADMIN_PERMS}>
        <Employees request={api({ "/api/v1/admin/employees?": page([exec]), "/api/v1/admin/departments": DEPTS,
          "/api/v1/admin/role-rules": DEFAULT_RULES, "/api/v1/admin/role-requests": [], "/api/v1/admin/grants": waiting })}
                   canManage canAssignRoles canManageGrants selfId="a1" />
      </PermissionsProvider>,
    );
    const region = await screen.findByRole("region", { name: "Temporary access requests" });
    const other = await within(region).findByRole("row", { name: /Manage employees/ });
    expect(within(other).getByRole("button", { name: "Approve Manage employees for Ravi Kumar" })).toBeTruthy();
    const mine = within(region).getByRole("row", { name: /Change job roles/ });
    expect(within(mine).queryByRole("button", { name: /Approve/ })).toBeNull();
    expect(within(mine).getByRole("button", { name: "Cancel Change job roles for Gita Menon" })).toBeTruthy();
  });

  it("Permissions shows how many hold it temporarily", async () => {
    window.location.hash = "#employees/permissions";
    render(<Employees request={api({ "/api/v1/admin/employees?": page([]), "/api/v1/admin/departments": DEPTS,
      "/api/v1/admin/role-rules": DEFAULT_RULES, "/api/v1/admin/permissions": PERMS })} canManage canAssignRoles />);
    const row = await screen.findByRole("row", { name: /View all memberships/ });
    expect(within(row).getByText(/\+ 1 temporary/)).toBeTruthy();
    expect(within(screen.getByRole("row", { name: /Register members/ })).queryByText(/temporary/)).toBeNull();
  });
});
