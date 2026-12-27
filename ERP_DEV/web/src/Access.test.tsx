// 2.2-R6a slice 4 (plan §3.5): assignable roles in the web, role requests, four-eyes, staff detail, Permissions screen.
import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { Employees, type Employee } from "./Employees";
import { DEFAULT_RULES, offer } from "./roles";

afterEach(() => { cleanup(); vi.restoreAllMocks(); window.location.hash = ""; });

type Req = <T>(path: string, init?: RequestInit) => Promise<T>;

const base: Employee = { id: "e1", firstName: "Ravi", lastName: "Kumar", email: "ravi@example.test", username: "ravi", mobile: "+919876543210",
  jobRole: "SALES_EXECUTIVE", status: "ACTIVE", statusReason: null, identityLinked: true, departments: ["SALES"] };
const gm: Employee = { ...base, id: "g1", firstName: "Gita", lastName: "Menon", username: "gita", jobRole: "MANAGER", departments: ["ADMIN"] };
const boss: Employee = { ...base, id: "a1", firstName: "Asha", lastName: "Rao", username: "asha", jobRole: "ADMIN", departments: ["ADMIN"] };
const me: Employee = { ...base, id: "a2", firstName: "Anil", lastName: "Das", username: "anil", jobRole: "ADMIN", departments: ["ADMIN"] };
const DEPTS = [{ code: "ADMIN", name: "Administration" }, { code: "MEMBERSHIP", name: "Membership" }, { code: "SALES", name: "Sales" }];

const pendingReq = (over: Record<string, unknown> = {}) => ({
  id: "r1", employeeId: "e1", employeeName: "Ravi Kumar", username: "ravi", fromRole: "SALES_EXECUTIVE", toRole: "SALES_ADMIN",
  kind: "REQUEST", reason: "Leads the desk", status: "PENDING", requestedBy: "g1", requestedByName: "Gita Menon",
  requestedAt: "2026-12-24T10:00:00Z", decidedBy: null, decidedByName: null, decidedAt: null, decisionReason: null,
  expiresAt: "2026-12-31T10:00:00Z", ...over,
});

/** A fake API: GETs by path prefix, and every non-GET call recorded. */
function api(gets: Record<string, unknown>, sent: { path: string; init?: RequestInit }[] = []): Req {
  return vi.fn(async (path: string, init?: RequestInit) => {
    if (init?.method && init.method !== "GET") { sent.push({ path, init }); return pendingReq({ status: "APPROVED" }); }
    const hit = Object.entries(gets).sort((a, b) => b[0].length - a[0].length).find(([p]) => path.startsWith(p));
    if (!hit) throw new Error("unexpected " + path);
    return hit[1];
  }) as unknown as Req;
}
const page = (items: Employee[]) => ({ items, page: 0, size: 100, total: items.length });

describe("offer() mirrors the server's RoleAssignmentPolicy (D-442, D-447)", () => {
  const admin = new Set(["roles.assign", "employees.manage"]);
  it("an Admin gives every role and Administrator only through four-eyes", () => {
    expect(offer(DEFAULT_RULES, admin, "ADMIN")).toBe("FOUR_EYES");
    for (const r of ["MANAGER", "SALES_ADMIN", "MEMBERSHIP", "SALES_EXECUTIVE"]) expect(offer(DEFAULT_RULES, admin, r)).toBe("GIVE");
  });
  it("a Manager requests, never Administrator or Manager; a Sales Admin gives Sales Executive only", () => {
    const manager = new Set(["roles.request"]);
    expect(offer(DEFAULT_RULES, manager, "SALES_ADMIN")).toBe("REQUEST");
    expect(offer(DEFAULT_RULES, manager, "ADMIN")).toBeNull();
    expect(offer(DEFAULT_RULES, manager, "MANAGER")).toBeNull();
    const salesAdmin = new Set(["employees.manage_sales"]);
    expect(offer(DEFAULT_RULES, salesAdmin, "SALES_EXECUTIVE")).toBe("GIVE");
    expect(offer(DEFAULT_RULES, salesAdmin, "MEMBERSHIP")).toBeNull();
  });
});

describe("Employees tabs for role governance", () => {
  it("an Admin gets Team Roster, Role requests and Permissions; a Manager Team Roster and Role requests; others none", async () => {
    const req = api({ "/api/v1/admin/employees?": page([base]), "/api/v1/admin/departments": DEPTS, "/api/v1/admin/role-rules": DEFAULT_RULES });
    render(<Employees request={req} canManage canAssignRoles />);
    expect((await screen.findAllByRole("tab")).map((t) => t.textContent)).toEqual(["Team Roster", "Role requests", "Permissions"]);
    cleanup();
    render(<Employees request={req} canManage={false} canRequestRoles />);
    expect((await screen.findAllByRole("tab")).map((t) => t.textContent)).toEqual(["Team Roster", "Role requests"]);
    cleanup();
    render(<Employees request={req} canManage />);
    await screen.findByText("ravi");
    expect(screen.queryByRole("tab")).toBeNull();
  });
});

describe("Change role with approvals (D-222, D-224)", () => {
  it("an Admin raising a Manager to Administrator sends a four-eyes request, not a role change", async () => {
    const sent: { path: string; init?: RequestInit }[] = [];
    render(<Employees request={api({ "/api/v1/admin/employees?": page([gm, me]), "/api/v1/admin/departments": DEPTS,
      "/api/v1/admin/role-rules": DEFAULT_RULES }, sent)} canManage canAssignRoles selfId="a2" />);
    fireEvent.click(await screen.findByRole("button", { name: "Change role for Gita Menon" }));
    const dialog = screen.getByRole("dialog", { name: "Change role for Gita Menon" });
    const role = within(dialog).getByLabelText("New role");
    expect(within(role).getAllByRole("option").map((o) => o.textContent)).toEqual(["Manager", "Administrator — needs a second Administrator"]);
    fireEvent.change(role, { target: { value: "ADMIN" } });
    expect(within(dialog).getByRole("note").textContent).toMatch(/another Administrator must approve/i);
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "Second administrator for the resort" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Send for approval" }));
    expect((await screen.findByRole("status")).textContent).toMatch(/another Administrator must approve/i);
    expect(sent[0].path).toBe("/api/v1/admin/employees/g1/role-requests");
    expect(sent[0].init!.method).toBe("POST");
    expect(JSON.parse(sent[0].init!.body as string)).toEqual({ toRole: "ADMIN", reason: "Second administrator for the resort" });
  });

  it("an Admin lowers another Administrator to Manager directly; never their own row", async () => {
    const sent: { path: string; init?: RequestInit }[] = [];
    render(<Employees request={api({ "/api/v1/admin/employees?": page([boss, me]), "/api/v1/admin/departments": DEPTS,
      "/api/v1/admin/role-rules": DEFAULT_RULES }, sent)} canManage canAssignRoles selfId="a2" />);
    fireEvent.click(await screen.findByRole("button", { name: "Change role for Asha Rao" }));
    expect(screen.queryByRole("button", { name: "Change role for Anil Das" })).toBeNull();
    const dialog = screen.getByRole("dialog");
    const role = within(dialog).getByLabelText("New role");
    expect(within(role).getAllByRole("option").map((o) => o.textContent)).toEqual(["Administrator", "Manager"]);
    fireEvent.change(role, { target: { value: "MANAGER" } });
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "Steps back" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Save role" }));
    await screen.findByRole("status");
    expect(sent[0].path).toBe("/api/v1/admin/employees/a1/role");
    expect(JSON.parse(sent[0].init!.body as string)).toEqual({ role: "MANAGER", reason: "Steps back" });
  });

  it("a Manager asks for a role for a Sales Executive; no role button where they can ask for nothing", async () => {
    const sent: { path: string; init?: RequestInit }[] = [];
    render(<Employees request={api({ "/api/v1/admin/employees?": page([base, boss, gm]), "/api/v1/admin/departments": DEPTS,
      "/api/v1/admin/role-rules": DEFAULT_RULES }, sent)} canManage={false} canRequestRoles selfId="x" />);
    fireEvent.click(await screen.findByRole("button", { name: "Change role for Ravi Kumar" }));
    expect(screen.queryByRole("button", { name: "Change role for Asha Rao" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Change role for Gita Menon" })).toBeNull();
    const dialog = screen.getByRole("dialog");
    const role = within(dialog).getByLabelText("New role");
    expect(within(role).getAllByRole("option").map((o) => o.textContent)).toEqual(["Sales executive", "Sales Admin — needs approval"]);
    fireEvent.change(role, { target: { value: "SALES_ADMIN" } });
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "Leads the sales desk" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Send for approval" }));
    expect((await screen.findByRole("status")).textContent).toMatch(/an Administrator decides/i);
    expect(JSON.parse(sent[0].init!.body as string)).toEqual({ toRole: "SALES_ADMIN", reason: "Leads the sales desk" });
  });

  it("Add employee with roles.assign offers Manager too, with Administration as main department", async () => {
    render(<Employees request={api({ "/api/v1/admin/employees?": page([]), "/api/v1/admin/departments": DEPTS,
      "/api/v1/admin/role-rules": DEFAULT_RULES })} canManage canAssignRoles />);
    const picker = await screen.findByLabelText("Job role");
    expect(within(picker).getAllByRole("option").map((o) => o.textContent)).toEqual(["Sales executive", "Sales Admin", "Membership", "Housekeeper", "Housekeeping supervisor", "Manager"]);   // housekeeping: 2.3-M5
    fireEvent.change(picker, { target: { value: "MANAGER" } });
    expect(screen.getByText("Administration", { selector: "strong" })).toBeTruthy();
  });
});

describe("Role requests inbox", () => {
  it("an Admin approves or rejects others' requests and cancels their own", async () => {
    window.location.hash = "#employees/requests";
    const sent: { path: string; init?: RequestInit }[] = [];
    const mine = pendingReq({ id: "r2", employeeId: "g1", employeeName: "Gita Menon", fromRole: "MANAGER", toRole: "ADMIN", kind: "FOUR_EYES",
      requestedBy: "a2", requestedByName: "Anil Das" });
    render(<Employees request={api({ "/api/v1/admin/employees?": page([]), "/api/v1/admin/departments": DEPTS,
      "/api/v1/admin/role-rules": DEFAULT_RULES, "/api/v1/admin/role-requests": [pendingReq(), mine] }, sent)} canManage canAssignRoles selfId="a2" />);
    const theirs = (await screen.findByRole("row", { name: /Ravi Kumar/ }));
    expect(within(theirs).getByText("Gita Menon")).toBeTruthy();
    const own = screen.getByRole("row", { name: /Gita Menon.*Administrator/ });
    expect(within(own).getByText("Four-eyes")).toBeTruthy();
    expect(within(own).queryByRole("button", { name: /Approve/ })).toBeNull();   // never your own request (D-444)
    fireEvent.click(within(theirs).getByRole("button", { name: "Approve request for Ravi Kumar" }));
    await screen.findByRole("status");
    expect(sent.at(-1)!.path).toBe("/api/v1/admin/role-requests/r1/approve");

    vi.spyOn(window, "prompt").mockReturnValueOnce(null).mockReturnValueOnce("Two are enough");
    fireEvent.click(within(screen.getByRole("row", { name: /Ravi Kumar/ })).getByRole("button", { name: "Reject request for Ravi Kumar" }));
    expect(sent).toHaveLength(1);   // cancelled prompt: nothing sent
    fireEvent.click(within(screen.getByRole("row", { name: /Ravi Kumar/ })).getByRole("button", { name: "Reject request for Ravi Kumar" }));
    await vi.waitFor(() => expect(sent).toHaveLength(2));
    expect(sent[1].path).toBe("/api/v1/admin/role-requests/r1/reject");
    expect(JSON.parse(sent[1].init!.body as string)).toEqual({ reason: "Two are enough" });

    fireEvent.click(within(screen.getByRole("row", { name: /Gita Menon.*Administrator/ })).getByRole("button", { name: "Cancel request for Gita Menon" }));
    await vi.waitFor(() => expect(sent).toHaveLength(3));
    expect(sent[2].path).toBe("/api/v1/admin/role-requests/r2/cancel");
  });

  it("a Manager sees only Cancel on their requests", async () => {
    window.location.hash = "#employees/requests";
    render(<Employees request={api({ "/api/v1/admin/employees?": page([]), "/api/v1/admin/departments": DEPTS,
      "/api/v1/admin/role-rules": DEFAULT_RULES, "/api/v1/admin/role-requests": [pendingReq()] })} canManage={false} canRequestRoles selfId="g1" />);
    const row = await screen.findByRole("row", { name: /Ravi Kumar/ });
    expect(within(row).getByRole("button", { name: "Cancel request for Ravi Kumar" })).toBeTruthy();
    expect(within(row).queryByRole("button", { name: /Approve|Reject/ })).toBeNull();
  });
});

describe("Permissions screen and staff detail", () => {
  const PERMS = [
    { code: "roles.assign", module: "roles", control: "CONFIGURE", label: "Change job roles", description: "d", sensitive: true, status: "ENFORCED", holders: ["ADMIN"] },
    { code: "memberships.verify", module: "memberships", control: "APPROVE", label: "Verify memberships", description: "d", sensitive: false, status: "ENFORCED",
      holders: ["ADMIN", "MANAGER", "SALES_ADMIN", "MEMBERSHIP"] },
    { code: "leads.claim", module: "leads", control: "EDIT", label: "Claim leads", description: "d", sensitive: false, status: "RESERVED", holders: ["MANAGER", "SALES_EXECUTIVE"] },
  ];

  it("Permissions lists each permission, whether it is sensitive and who holds it", async () => {
    window.location.hash = "#employees/permissions";
    render(<Employees request={api({ "/api/v1/admin/employees?": page([]), "/api/v1/admin/departments": DEPTS,
      "/api/v1/admin/role-rules": DEFAULT_RULES, "/api/v1/admin/permissions": PERMS })} canManage canAssignRoles />);
    const row = await screen.findByRole("row", { name: /Change job roles/ });
    expect(within(row).getByText("roles.assign")).toBeTruthy();
    expect(within(row).getByText("Sensitive")).toBeTruthy();
    expect(within(row).getByText("Administrator")).toBeTruthy();
    expect(within(screen.getByRole("row", { name: /Verify memberships/ })).getByText("Administrator, Manager, Sales Admin, Membership")).toBeTruthy();
    expect(within(screen.getByRole("row", { name: /Claim leads/ })).getByText("Not built yet")).toBeTruthy();
  });

  it("a name in the roster opens the staff page with role permissions, open request and access history", async () => {
    window.location.hash = "";
    const req = api({ "/api/v1/admin/employees?": page([base]), "/api/v1/admin/employees/e1": base, "/api/v1/admin/departments": DEPTS,
      "/api/v1/admin/role-rules": DEFAULT_RULES, "/api/v1/admin/permissions": PERMS,
      "/api/v1/admin/role-requests": [pendingReq()],
      "/api/v1/admin/audit?entityId=e1": { items: [{ id: "x1", occurredAt: "2026-12-24T10:00:00Z", actor: "gita", action: "ROLE_REQUEST_CREATED",
        entityId: "e1", reason: "Leads the desk", outcome: "SUCCESS" }], page: 0, size: 50, total: 1 } });
    render(<Employees request={req} canManage canAssignRoles canReadAudit />);
    fireEvent.click(await screen.findByRole("link", { name: "Ravi Kumar" }));
    expect(window.location.hash).toBe("#employees/staff/e1");
    expect(await screen.findByRole("heading", { name: "Ravi Kumar" })).toBeTruthy();
    expect(screen.getByText("Claim leads")).toBeTruthy();                       // Sales Executive's permissions
    expect(screen.queryByText("Verify memberships")).toBeNull();
    expect(screen.getByText(/Open request: Sales Admin/)).toBeTruthy();
    expect(screen.getByText("ROLE_REQUEST_CREATED")).toBeTruthy();
    expect(req).toHaveBeenCalledWith("/api/v1/admin/audit?entityId=e1&size=50");
  });

  it("without audit.read the staff page asks for no history", async () => {
    window.location.hash = "#employees/staff/e1";
    const req = api({ "/api/v1/admin/employees/e1": base, "/api/v1/admin/departments": DEPTS, "/api/v1/admin/role-rules": DEFAULT_RULES,
      "/api/v1/admin/employees?": page([base]) });
    render(<Employees request={req} canManage={false} />);
    expect(await screen.findByRole("heading", { name: "Ravi Kumar" })).toBeTruthy();
    expect((req as unknown as { mock: { calls: string[][] } }).mock.calls.some(([p]) => p.startsWith("/api/v1/admin/audit"))).toBe(false);
    expect(screen.queryByText("Access history")).toBeNull();
  });
});
