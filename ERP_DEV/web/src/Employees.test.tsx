import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { Employees, moveCheck, type Employee } from "./Employees";
import { ApiError } from "./api";

afterEach(cleanup);

const ravi: Employee = { id: "e1", firstName: "Ravi", lastName: "Kumar", email: "ravi@example.test", username: "ravi.kumar",
  mobile: "+919876543210", jobRole: "SALES_EXECUTIVE", status: "INVITED", statusReason: null, identityLinked: true };
const stuck: Employee = { ...ravi, id: "e2", username: "stuck", status: "INVITE_EMAIL_FAILED", statusReason: "Invite email could not be sent" };
const pending: Employee = { ...ravi, id: "e4", username: "pending", status: "PENDING_PROVISIONING", statusReason: "Identity system unavailable; retrying automatically", identityLinked: false };

function fakeRequest(handlers: Record<string, (init?: RequestInit) => unknown>) {
  return vi.fn(async (path: string, init?: RequestInit) => {
    const h = Object.entries(handlers).find(([p]) => path.startsWith(p));
    if (!h) throw new Error("unexpected " + path);
    return h[1](init);
  }) as unknown as <T>(path: string, init?: RequestInit) => Promise<T>;
}

function fill(label: string, value: string) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } });
}

describe("Employees", () => {
  it("lists employees with readable account status", async () => {
    render(<Employees request={fakeRequest({ "/api/v1/admin/employees": () => ({ items: [ravi, stuck, pending], page: 0, size: 100, total: 3 }) })} canManage />);
    expect(await screen.findByText("Invited")).toBeTruthy();
    expect(screen.getByText("Invite email failed — Invite email could not be sent")).toBeTruthy();
    expect(screen.getAllByRole("button", { name: "Retry" })).toHaveLength(1);           // only the unlinked one
    expect(screen.getAllByRole("button", { name: "Resend invite" })).toHaveLength(2);   // linked + not finished
  });

  it("hides the add form and retry for read-only users (MANAGER)", async () => {
    render(<Employees request={fakeRequest({ "/api/v1/admin/employees": () => ({ items: [stuck], page: 0, size: 100, total: 1 }) })} canManage={false} />);
    await screen.findByText("stuck");
    expect(screen.queryByRole("form", { name: "Add employee" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Retry" })).toBeNull();
  });

  it("creates with an Idempotency-Key and shows the invite message", async () => {
    let sent: RequestInit | undefined;
    const request = fakeRequest({
      "/api/v1/admin/employees?": () => ({ items: [], page: 0, size: 100, total: 0 }),
      "/api/v1/admin/employees": (init) => { sent = init; return { ...ravi }; },
    });
    render(<Employees request={request} canManage />);
    fill("First name", "Ravi"); fill("Last name", "Kumar"); fill("Email", "ravi@example.test");
    fill("Username", "ravi.kumar"); fill("Mobile (e.g. +91 98765 43210)", "+91 98765 43210"); fill("PAN", "abcpe 1234-f");
    expect(screen.getByText("Valid PAN · saved as XXXXXX234F")).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Add employee" }));
    expect(await screen.findByRole("status")).toBeTruthy();
    expect(screen.getByRole("status").textContent).toContain("was invited");
    expect(new Headers(sent!.headers).get("Idempotency-Key")).toMatch(/^[0-9a-f-]{36}$/);
    expect(JSON.parse(sent!.body as string)).toMatchObject({ email: "ravi@example.test", jobRole: "SALES_EXECUTIVE", whatsappOptIn: false, pan: "ABCPE1234F" });
  });

  it("without roles.assign it only creates Sales Executives: no role picker", async () => {
    render(<Employees request={fakeRequest({ "/api/v1/admin/employees?": () => ({ items: [], page: 0, size: 100, total: 0 }) })} canManage />);
    await screen.findByRole("form", { name: "Add employee" });
    expect(screen.queryByLabelText("Job role")).toBeNull();
    expect(screen.getByText(/Only Sales Executive accounts can be created/)).toBeTruthy();
  });

  it("checks the PAN before sending: a company PAN is refused", async () => {
    const paths: string[] = [];
    const request = vi.fn(async (path: string) => { paths.push(path); return { items: [], page: 0, size: 100, total: 0 }; }) as unknown as
      <T>(path: string, init?: RequestInit) => Promise<T>;
    render(<Employees request={request} canManage />);
    fill("First name", "A"); fill("Last name", "B"); fill("Email", "a@b.test"); fill("Username", "ab1");
    fill("Mobile (e.g. +91 98765 43210)", "+91 98765 43210"); fill("PAN", "ABCCE1234F");
    expect(screen.getByText(/4th letter of a person's PAN is P/)).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Add employee" }));
    expect(await screen.findByRole("alert")).toBeTruthy();
    expect(paths.filter((p) => p === "/api/v1/admin/employees")).toHaveLength(0);   // nothing was POSTed
  });

  it("shows masked PAN in the roster", async () => {
    render(<Employees request={fakeRequest({ "/api/v1/admin/employees": () => ({ items: [{ ...ravi, panMasked: "XXXXXX234F" }], page: 0, size: 100, total: 1 }) })} canManage={false} />);
    expect(await screen.findByText(/PAN XXXXXX234F/)).toBeTruthy();
  });

  it("shows the server's field errors next to the inputs", async () => {
    const request = fakeRequest({
      "/api/v1/admin/employees?": () => ({ items: [], page: 0, size: 100, total: 0 }),
      "/api/v1/admin/employees": () => { throw new ApiError(400, { code: "VALIDATION_FAILED", message: "Some fields are invalid.", fields: { mobile: "international format" } } as never); },
    });
    render(<Employees request={request} canManage />);
    fill("First name", "A"); fill("Last name", "B"); fill("Email", "a@b.test"); fill("Username", "ab1"); fill("Mobile (e.g. +91 98765 43210)", "123"); fill("PAN", "ABCPE1234F");
    fireEvent.click(screen.getByRole("button", { name: "Add employee" }));
    expect(await screen.findByText("international format")).toBeTruthy();
  });
});

describe("Employees account actions", () => {
  const disabled: Employee = { ...ravi, id: "e3", username: "gone", status: "DISABLED" };

  it("deactivates with the reason the admin typed", async () => {
    const calls: [string, RequestInit | undefined][] = [];
    const request = vi.fn(async (path: string, init?: RequestInit) => {
      calls.push([path, init]);
      return path.includes("?") ? { items: [ravi], page: 0, size: 100, total: 1 } : ravi;
    }) as unknown as <T>(path: string, init?: RequestInit) => Promise<T>;
    vi.spyOn(window, "prompt").mockReturnValue("Left the company");
    render(<Employees request={request} canManage />);
    fireEvent.click(await screen.findByRole("button", { name: "Deactivate" }));
    await screen.findByText("ravi.kumar");
    const [path, init] = calls.find(([p]) => p.endsWith("/status"))!;
    expect(path).toBe("/api/v1/admin/employees/e1/status");
    expect(init!.method).toBe("PATCH");
    expect(JSON.parse(init!.body as string)).toEqual({ active: false, reason: "Left the company" });
  });

  it("does nothing when the reason prompt is cancelled", async () => {
    const paths: string[] = [];
    const request = vi.fn(async (path: string) => { paths.push(path); return { items: [ravi], page: 0, size: 100, total: 1 }; }) as unknown as
      <T>(path: string, init?: RequestInit) => Promise<T>;
    vi.spyOn(window, "prompt").mockReturnValue(null);
    render(<Employees request={request} canManage />);
    fireEvent.click(await screen.findByRole("button", { name: "Deactivate" }));
    expect(paths.some((p) => p.endsWith("/status"))).toBe(false);
  });

  it("shows the invite statuses and offers Resend only while the link is unused (D-393)", async () => {
    const set: Employee = { ...ravi, id: "e5", username: "set.pw", status: "PASSWORD_SET" };
    const expired: Employee = { ...ravi, id: "e6", username: "expired", status: "INVITE_EXPIRED" };
    render(<Employees request={fakeRequest({ "/api/v1/admin/employees": () => ({ items: [set, expired], page: 0, size: 100, total: 2 }) })} canManage />);
    expect(await screen.findByText("Password set — first sign-in pending")).toBeTruthy();
    expect(screen.getByText("Invite expired")).toBeTruthy();
    expect(screen.getAllByRole("button", { name: "Resend invite" })).toHaveLength(1);   // the expired one
  });

  it("edits only the changed fields with the version, and never email or username (D-391)", async () => {
    let sent: Record<string, unknown> | null = null;
    const req = fakeRequest({
      "/api/v1/admin/employees/e1": (init) => { sent = JSON.parse(String(init?.body)); expect(init?.method).toBe("PATCH"); return { ...ravi }; },
      "/api/v1/admin/employees": () => ({ items: [{ ...ravi, version: 3, panMasked: "XXXXXX234F" }], page: 0, size: 100, total: 1 }),
    });
    render(<Employees request={req} canManage />);
    fireEvent.click(await screen.findByRole("button", { name: "Edit Ravi Kumar" }));
    expect(screen.getByRole("dialog", { name: "Edit Ravi Kumar" })).toBeTruthy();
    expect(screen.getByText(/leave empty to keep XXXXXX234F/)).toBeTruthy();
    expect(screen.queryByDisplayValue("ravi@example.test")).toBeNull();   // email is not an input
    const dialog = within(screen.getByRole("dialog"));
    fireEvent.change(dialog.getByLabelText("Last name"), { target: { value: "Kumar Rao" } });
    fireEvent.click(dialog.getByRole("button", { name: "Save changes" }));
    await vi.waitFor(() => expect(sent).toEqual({ version: 3, lastName: "Kumar Rao" }));
    await vi.waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
  });

  it("keeps the edit dialog open with the server's message on a conflict", async () => {
    const req = fakeRequest({
      "/api/v1/admin/employees/e1": () => { throw new ApiError(409, { code: "CONFLICT", message: "An employee with this mobile already exists." }); },
      "/api/v1/admin/employees": () => ({ items: [{ ...ravi, version: 1 }], page: 0, size: 100, total: 1 }),
    });
    render(<Employees request={req} canManage />);
    fireEvent.click(await screen.findByRole("button", { name: "Edit Ravi Kumar" }));
    const dialog = within(screen.getByRole("dialog"));
    fireEvent.change(dialog.getByLabelText("Mobile (e.g. +91 98765 43210)"), { target: { value: "+91 90000 11122" } });
    fireEvent.click(dialog.getByRole("button", { name: "Save changes" }));
    expect(await screen.findByText("An employee with this mobile already exists.")).toBeTruthy();
    expect(screen.getByRole("dialog")).toBeTruthy();
  });

  it("resets the OTP of an active employee with the reason typed (D-392)", async () => {
    let sent: unknown = null;
    const active: Employee = { ...ravi, status: "ACTIVE" };
    const req = fakeRequest({
      "/api/v1/admin/employees/e1/reset-otp": (init) => { sent = JSON.parse(String(init?.body)); return active; },
      "/api/v1/admin/employees": () => ({ items: [active, { ...ravi, id: "e7", firstName: "Ivy", status: "INVITED" }], page: 0, size: 100, total: 2 }),
    });
    const prompt = vi.spyOn(window, "prompt").mockReturnValue(" Lost phone ");
    render(<Employees request={req} canManage />);
    expect(await screen.findAllByRole("button", { name: /Reset OTP/ })).toHaveLength(1);   // only the active one
    fireEvent.click(screen.getByRole("button", { name: "Reset OTP for Ravi Kumar" }));
    expect(prompt.mock.calls[0][0]).toContain("signed out");
    await vi.waitFor(() => expect(sent).toEqual({ reason: "Lost phone" }));
    expect(await screen.findByText(/OTP reset for Ravi Kumar/)).toBeTruthy();
    prompt.mockRestore();
    cleanup();
    render(<Employees request={req} canManage selfId="e1" />);   // the signed-in admin's own row
    await screen.findByRole("button", { name: "Edit Ivy Kumar" });
    expect(screen.queryByRole("button", { name: /Reset OTP/ })).toBeNull();
  });

  it("offers Activate for disabled employees and Resend for invited ones", async () => {
    render(<Employees request={fakeRequest({ "/api/v1/admin/employees": () => ({ items: [ravi, disabled], page: 0, size: 100, total: 2 }) })} canManage />);
    expect(await screen.findByRole("button", { name: "Activate" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Resend invite" })).toBeTruthy();
  });

  it("offers no role change without roles.assign", async () => {
    render(<Employees request={fakeRequest({ "/api/v1/admin/employees": () => ({ items: [ravi], page: 0, size: 100, total: 1 }) })} canManage />);
    await screen.findByText("ravi.kumar");
    expect(screen.queryByRole("button", { name: /Change role/ })).toBeNull();
    expect(screen.queryByRole("combobox")).toBeNull();
  });
});

describe("Employees tabs (Sales Admin)", () => {
  it("shows Team Roster and Sales Performance tabs only for the Sales Admin", async () => {
    window.location.hash = "";
    const list = fakeRequest({ "/api/v1/admin/employees": () => ({ items: [ravi], page: 0, size: 100, total: 1 }) });
    render(<Employees request={list} canManage={false} />);
    await screen.findByText("ravi.kumar");
    expect(screen.queryByRole("tab")).toBeNull();
    expect(screen.queryByRole("button", { name: /View leads/ })).toBeNull();
    cleanup();
    render(<Employees request={list} canManage={false} showPerformance />);
    expect(await screen.findByRole("tab", { name: "Team Roster" })).toBeTruthy();
    expect(screen.getByRole("tab", { name: "Sales Performance" })).toBeTruthy();
  });

  it("View leads on a Sales Executive row opens their performance page", async () => {
    window.location.hash = "";
    render(<Employees request={fakeRequest({ "/api/v1/admin/employees": () => ({ items: [ravi], page: 0, size: 100, total: 1 }) })}
                      canManage={false} showPerformance />);
    fireEvent.click(await screen.findByRole("button", { name: "View leads for Ravi Kumar" }));
    expect(window.location.hash).toBe("#employees/performance/ravi.kumar");
    window.location.hash = "";
  });
});

describe("Departments (2.2-R3)", () => {
  const DEPTS = [{ code: "ACCOUNTS", name: "Accounts" }, { code: "ADMIN", name: "Administration" }, { code: "HOUSEKEEPING", name: "Housekeeping" },
    { code: "MEMBERSHIP", name: "Membership" }, { code: "SALES", name: "Sales" }];
  const name = (c: string) => DEPTS.find((d) => d.code === c)?.name ?? c;
  const sales: Employee = { ...ravi, status: "ACTIVE", property: "GHR", departments: ["SALES", "MEMBERSHIP"] };
  const gm: Employee = { ...ravi, id: "e9", firstName: "Gita", lastName: "Menon", username: "gita", jobRole: "MANAGER", status: "ACTIVE",
    property: "GHR", departments: ["ADMIN"] };

  it("moveCheck follows the mover rule table (D-425, D-138)", () => {
    expect(moveCheck("SALES_EXECUTIVE", "SALES", name)).toEqual({});
    expect(moveCheck("MANAGER", "SALES", name)).toEqual({ newRole: "SALES_EXECUTIVE" });
    expect(moveCheck("SALES_EXECUTIVE", "ADMIN", name)).toEqual({ newRole: "MANAGER" });   // 2.2-R6a D-442: Manager can be given
    expect(moveCheck("SALES_EXECUTIVE", "ADMIN", name, ["SALES_EXECUTIVE"]).problem).toMatch(/can't give/);
    expect(moveCheck("SALES_EXECUTIVE", "ACCOUNTS", name).problem).toMatch(/No job role exists yet for Accounts/);
    expect(moveCheck("SALES_EXECUTIVE", "HOUSEKEEPING", name)).toEqual({ newRole: "HOUSEKEEPER" });   // 2.3-M5, D-481
    // 2.2-R5 (D-433): Sales also allows Sales Admin; Membership allows the Membership role
    expect(moveCheck("SALES_ADMIN", "SALES", name)).toEqual({});
    expect(moveCheck("SALES_EXECUTIVE", "MEMBERSHIP", name)).toEqual({ newRole: "MEMBERSHIP" });
    expect(moveCheck("MEMBERSHIP", "SALES", name)).toEqual({ newRole: "SALES_EXECUTIVE" });
  });

  it("the roster shows departments with the main one first", async () => {
    render(<Employees request={fakeRequest({
      "/api/v1/admin/employees": () => ({ items: [sales], page: 0, size: 100, total: 1 }),
      "/api/v1/admin/departments": () => DEPTS,
    })} canManage />);
    expect((await screen.findByLabelText("Departments of Ravi Kumar")).textContent).toBe("Sales (main) · Membership");
  });

  it("Add employee sends Sales as main department plus the ticked extras", async () => {
    let sent: RequestInit | undefined;
    render(<Employees request={fakeRequest({
      "/api/v1/admin/employees?": () => ({ items: [], page: 0, size: 100, total: 0 }),
      "/api/v1/admin/departments": () => DEPTS,
      "/api/v1/admin/employees": (init) => { sent = init; return { ...ravi }; },
    })} canManage />);
    fireEvent.click(await screen.findByRole("checkbox", { name: "Membership" }));
    expect(screen.queryByRole("checkbox", { name: "Sales" })).toBeNull();   // Sales is the fixed main department
    fill("First name", "Ravi"); fill("Last name", "Kumar"); fill("Email", "ravi@example.test");
    fill("Username", "ravi.kumar"); fill("Mobile (e.g. +91 98765 43210)", "+91 98765 43210"); fill("PAN", "ABCPE1234F");
    fireEvent.click(screen.getByRole("button", { name: "Add employee" }));
    await screen.findByRole("status");
    expect(JSON.parse(sent!.body as string)).toMatchObject({ primaryDepartment: "SALES", departments: ["MEMBERSHIP"] });
  });

  it("Add employee still works without the department list (server defaults)", async () => {
    let sent: RequestInit | undefined;
    render(<Employees request={fakeRequest({
      "/api/v1/admin/employees?": () => ({ items: [], page: 0, size: 100, total: 0 }),
      "/api/v1/admin/departments": () => { throw new Error("down"); },
      "/api/v1/admin/employees": (init) => { sent = init; return { ...ravi }; },
    })} canManage />);
    fill("First name", "Ravi"); fill("Last name", "Kumar"); fill("Email", "ravi@example.test");
    fill("Username", "ravi.kumar"); fill("Mobile (e.g. +91 98765 43210)", "+91 98765 43210"); fill("PAN", "ABCPE1234F");
    fireEvent.click(screen.getByRole("button", { name: "Add employee" }));
    await screen.findByRole("status");
    expect(JSON.parse(sent!.body as string).primaryDepartment).toBeUndefined();
  });

  it("Change departments needs a reason and sends the new set", async () => {
    let sent: { path: string; init?: RequestInit } | undefined;
    const request = vi.fn(async (path: string, init?: RequestInit) => {
      if (path.startsWith("/api/v1/admin/departments")) return DEPTS;
      if (path.endsWith("/assignment")) { sent = { path, init }; return { ...sales, departments: ["SALES", "ACCOUNTS"] }; }
      return { items: [sales], page: 0, size: 100, total: 1 };
    }) as unknown as <T>(path: string, init?: RequestInit) => Promise<T>;
    render(<Employees request={request} canManage />);
    fireEvent.click(await screen.findByRole("button", { name: "Change departments for Ravi Kumar" }));
    const dialog = screen.getByRole("dialog", { name: "Change departments for Ravi Kumar" });
    fireEvent.click(within(dialog).getByRole("checkbox", { name: "Membership" }));   // untick
    fireEvent.click(within(dialog).getByRole("checkbox", { name: "Accounts" }));
    const save = within(dialog).getByRole("button", { name: "Save departments" }) as HTMLButtonElement;
    expect(save.disabled).toBe(true);   // no reason yet
    fireEvent.change(within(dialog).getByLabelText("Reason (kept in the audit log)"), { target: { value: "Helps accounts" } });
    expect(save.disabled).toBe(false);
    fireEvent.click(save);
    expect((await screen.findByRole("status")).textContent).toContain("Departments changed for Ravi Kumar");
    expect(sent!.path).toBe("/api/v1/admin/employees/e1/assignment");
    expect(sent!.init!.method).toBe("PUT");
    expect(JSON.parse(sent!.init!.body as string)).toEqual({ primaryDepartment: "SALES", departments: ["ACCOUNTS"], reason: "Helps accounts" });
  });

  it("moving a Manager to Sales says the role changes and sends it; impossible moves can't be saved", async () => {
    let body: Record<string, unknown> | undefined;
    const request = vi.fn(async (path: string, init?: RequestInit) => {
      if (path.startsWith("/api/v1/admin/departments")) return DEPTS;
      if (path.endsWith("/assignment")) { body = JSON.parse(init!.body as string); return gm; }
      return { items: [gm], page: 0, size: 100, total: 1 };
    }) as unknown as <T>(path: string, init?: RequestInit) => Promise<T>;
    render(<Employees request={request} canManage />);
    fireEvent.click(await screen.findByRole("button", { name: "Change departments for Gita Menon" }));
    const dialog = screen.getByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText("Reason (kept in the audit log)"), { target: { value: "Moves to sales" } });
    const save = within(dialog).getByRole("button", { name: "Save departments" }) as HTMLButtonElement;

    fireEvent.change(within(dialog).getByLabelText("Main department"), { target: { value: "ACCOUNTS" } });   // Housekeeping has roles since 2.3-M5
    expect(within(dialog).getByRole("alert").textContent).toMatch(/No job role exists yet for Accounts/);
    expect(save.disabled).toBe(true);

    fireEvent.change(within(dialog).getByLabelText("Main department"), { target: { value: "SALES" } });
    expect(within(dialog).getByRole("note").textContent).toContain("changes the role to Sales executive");
    fireEvent.click(save);
    await screen.findByRole("status");
    expect(body).toMatchObject({ primaryDepartment: "SALES", role: "SALES_EXECUTIVE", reason: "Moves to sales" });
  });

  it("read-only users (MANAGER) get no Departments button", async () => {
    render(<Employees request={fakeRequest({
      "/api/v1/admin/employees": () => ({ items: [sales], page: 0, size: 100, total: 1 }),
      "/api/v1/admin/departments": () => DEPTS,
    })} canManage={false} />);
    await screen.findByText("ravi.kumar");
    expect(screen.queryByRole("button", { name: /Change departments/ })).toBeNull();
  });
});

describe("Sales Admin and Membership roles (2.2-R5 slice 4, D-433)", () => {
  const DEPTS = [{ code: "MEMBERSHIP", name: "Membership" }, { code: "SALES", name: "Sales" }, { code: "SPA", name: "Spa" }];
  const exec: Employee = { ...ravi, status: "ACTIVE", departments: ["SALES"] };
  const boss: Employee = { ...ravi, id: "a1", firstName: "Asha", lastName: "Rao", username: "asha", jobRole: "ADMIN", status: "ACTIVE", departments: ["ADMIN"] };
  const member: Employee = { ...ravi, id: "m1", firstName: "Meena", lastName: "Shah", username: "meena", jobRole: "MEMBERSHIP", status: "ACTIVE", departments: ["MEMBERSHIP"] };
  const list = (items: Employee[]) => fakeRequest({
    "/api/v1/admin/employees?": () => ({ items, page: 0, size: 100, total: items.length }),
    "/api/v1/admin/departments": () => DEPTS,
  });

  it("names the roles: Administrator, Sales Admin, Membership, Sales executive", async () => {
    render(<Employees request={list([exec, boss, member])} canManage />);
    await screen.findByText("asha");
    const roster = within(screen.getByRole("table"));
    expect(roster.getAllByText(/./, { selector: ".role-badge" }).map((b) => b.textContent)).toEqual(["Sales executive", "Administrator", "Membership"]);
  });

  it("with roles.assign, Add employee offers the roles it gives and a Membership hire gets Membership as main department", async () => {
    let sent: RequestInit | undefined;
    const request = fakeRequest({
      "/api/v1/admin/employees?": () => ({ items: [], page: 0, size: 100, total: 0 }),
      "/api/v1/admin/departments": () => DEPTS,
      "/api/v1/admin/employees": (init) => { sent = init; return { ...ravi, jobRole: "MEMBERSHIP" }; },
    });
    render(<Employees request={request} canManage canAssignRoles />);
    const picker = await screen.findByLabelText("Job role");
    expect(within(picker).getAllByRole("option").map((o) => o.textContent)).toEqual(["Sales executive", "Sales Admin", "Membership", "Housekeeper", "Housekeeping supervisor", "Manager"]);   // + Manager, D-442; housekeeping: 2.3-M5
    fireEvent.change(picker, { target: { value: "MEMBERSHIP" } });
    await screen.findByText(/Main department: /);
    expect(screen.getByText("Membership", { selector: "strong" })).toBeTruthy();
    fill("First name", "Meena"); fill("Last name", "Shah"); fill("Email", "meena@example.test");
    fill("Username", "meena"); fill("Mobile (e.g. +91 98765 43210)", "+91 98765 11111"); fill("PAN", "ABCPS1234K");
    fireEvent.click(screen.getByRole("button", { name: "Add employee" }));
    await screen.findByRole("status");
    expect(JSON.parse(sent!.body as string)).toMatchObject({ jobRole: "MEMBERSHIP", primaryDepartment: "MEMBERSHIP", departments: [] });
  });

  it("a Sales Admin (employees.manage_sales) adds Sales Executives and acts only on Sales Executive rows", async () => {
    render(<Employees request={list([exec, boss, member])} canManage={false} canManageSales />);
    await screen.findByText("asha");
    expect(screen.getByRole("form", { name: "Add employee" })).toBeTruthy();
    expect(screen.queryByLabelText("Job role")).toBeNull();
    expect(screen.getAllByRole("button", { name: /^Edit / }).map((b) => b.getAttribute("aria-label"))).toEqual(["Edit Ravi Kumar"]);
    expect(screen.getAllByRole("button", { name: "Deactivate" })).toHaveLength(1);
    expect(screen.getAllByRole("button", { name: /^Reset OTP for / })).toHaveLength(1);
    expect(screen.queryByRole("button", { name: /Change departments/ })).toBeNull();   // department moves stay with ADMIN (D-425)
    expect(screen.queryByRole("button", { name: /Change role/ })).toBeNull();
  });

  it("Change role offers the roles the main department allows and sends the reason; never for yourself", async () => {
    let sent: { path: string; init?: RequestInit } | undefined;
    const request = vi.fn(async (path: string, init?: RequestInit) => {
      if (path.startsWith("/api/v1/admin/departments")) return DEPTS;
      if (path.startsWith("/api/v1/admin/employees?")) return { items: [exec, boss, member], page: 0, size: 100, total: 3 };
      sent = { path, init };
      return { ...exec, jobRole: "SALES_ADMIN" };
    }) as unknown as <T>(path: string, init?: RequestInit) => Promise<T>;
    render(<Employees request={request} canManage canAssignRoles selfId="m1" />);
    await screen.findByText("asha");
    expect(screen.getByRole("button", { name: "Change role for Asha Rao" })).toBeTruthy();   // an Administrator can be lowered to Manager (R6a)
    expect(screen.queryByRole("button", { name: "Change role for Meena Shah" })).toBeNull();   // yourself
    fireEvent.click(screen.getByRole("button", { name: "Change role for Ravi Kumar" }));
    const dialog = screen.getByRole("dialog", { name: "Change role for Ravi Kumar" });
    const role = within(dialog).getByLabelText("New role");
    expect(within(role).getAllByRole("option").map((o) => o.textContent)).toEqual(["Sales executive", "Sales Admin"]);   // Sales main department
    fireEvent.change(role, { target: { value: "SALES_ADMIN" } });
    const save = within(dialog).getByRole("button", { name: "Save role" });
    expect((save as HTMLButtonElement).disabled).toBe(true);   // a reason is required
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "Leads the sales team" } });
    fireEvent.click(save);
    await screen.findByRole("status");
    expect(sent!.path).toBe("/api/v1/admin/employees/e1/role");
    expect(sent!.init!.method).toBe("PUT");
    expect(JSON.parse(sent!.init!.body as string)).toEqual({ role: "SALES_ADMIN", reason: "Leads the sales team" });
  });

  it("shows the server's message when the target rule refuses (403)", async () => {
    const request = vi.fn(async (path: string) => {
      if (path.startsWith("/api/v1/admin/employees?")) return { items: [exec], page: 0, size: 100, total: 1 };
      if (path.startsWith("/api/v1/admin/departments")) return DEPTS;
      throw new Error("You can manage Sales Executives only.");
    }) as unknown as <T>(path: string, init?: RequestInit) => Promise<T>;
    vi.spyOn(window, "prompt").mockReturnValue("Left");
    render(<Employees request={request} canManage={false} canManageSales />);
    fireEvent.click(await screen.findByRole("button", { name: "Deactivate" }));
    expect((await screen.findByRole("alert")).textContent).toBe("You can manage Sales Executives only.");
    vi.restoreAllMocks();
  });
});
