import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { Employees, type Employee } from "./Employees";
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

  it("only creates Sales Executives: no role picker", async () => {
    render(<Employees request={fakeRequest({ "/api/v1/admin/employees?": () => ({ items: [], page: 0, size: 100, total: 0 }) })} canManage />);
    await screen.findByRole("form", { name: "Add employee" });
    expect(screen.queryByRole("radio")).toBeNull();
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
    expect(paths.filter((p) => !p.includes("?"))).toHaveLength(0);   // nothing was POSTed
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

  it("never offers a role selector", async () => {
    render(<Employees request={fakeRequest({ "/api/v1/admin/employees": () => ({ items: [ravi], page: 0, size: 100, total: 1 }) })} canManage />);
    await screen.findByText("ravi.kumar");
    expect(screen.queryByLabelText("Role for ravi.kumar")).toBeNull();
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
