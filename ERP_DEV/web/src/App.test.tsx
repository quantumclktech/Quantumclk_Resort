import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { Dashboard, MODULE_ICONS, MODULE_LABELS, MODULE_LINES, SignIn } from "./App";
import catalogueFile from "../../services/erp-security/src/main/resources/erp/permission-catalog.json?raw";
import type { Me } from "./api";

afterEach(cleanup);

const admin: Me = {
  employee: { id: "1", firstName: "Asha", lastName: "Rao", email: "a@example.test", username: "asha.rao", jobRole: "ADMIN", status: "ACTIVE" },
  // Real ADMIN bundle includes leads.report (Sales Performance, D-420); only what these tests need is listed.
  roles: ["ADMIN"], permissions: ["employees.read", "leads.report"], modules: ["employees", "audit"],
};

describe("SignIn", () => {
  it("shows why the last sign-in was refused", () => {
    render(<SignIn onSignIn={() => {}} error="The staff ERP only accepts staff accounts." />);
    expect(screen.getByRole("alert").textContent).toContain("The staff ERP only accepts staff accounts.");
  });

  it("offers only the two role cards, never a password field", () => {
    const { container } = render(<SignIn onSignIn={() => {}} />);
    expect(container.querySelector("input[type=password]")).toBeNull();
    const titles = screen.getAllByRole("button").map((b) => b.querySelector("strong")?.textContent);
    expect(titles).toEqual(["Sales Admin", "Sales Executive"]);
  });

  it("starts the same Auth0 sign-in from every card", () => {
    const onSignIn = vi.fn();
    render(<SignIn onSignIn={onSignIn} />);
    fireEvent.click(screen.getByRole("button", { name: /Sales Executive/ }));
    expect(onSignIn).toHaveBeenCalledTimes(1);
  });
});

describe("Dashboard", () => {
  it("a Sales Admin has no Dashboard or Leads tab and opens on Employees", async () => {
    window.location.hash = "";
    const request = vi.fn(async () => ({ items: [], page: 0, size: 100, total: 0 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(admin)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "Employees" })).toBeTruthy();
    expect(screen.getByText(/Administrator/)).toBeTruthy(); // the token role, in friendly words (ADMIN, 2.2-R5)
    expect(screen.getAllByRole("link").map((a) => a.textContent)).toEqual(["Employees", "Audit log"]);
    expect(screen.getByRole("tab", { name: "Sales Performance" })).toBeTruthy();
    expect(screen.queryByText("Keycloak Verified")).toBeNull();
  });

  it("a Sales Admin (SALES_ADMIN, employees.manage_sales) gets the Add form and is named Sales Admin (2.2-R5)", async () => {
    window.location.hash = "";
    const request = vi.fn(async () => ({ items: [], page: 0, size: 100, total: 0 })) as never;
    const salesAdmin: Me = { ...admin, roles: ["SALES_ADMIN"], employee: { ...admin.employee!, jobRole: "SALES_ADMIN" },
      permissions: ["employees.read", "employees.manage_sales", "leads.report"], modules: ["employees", "memberships"] };
    render(<Dashboard loadMe={() => Promise.resolve(salesAdmin)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("form", { name: "Add employee" })).toBeTruthy();
    expect(screen.getByText(/Sales Admin/)).toBeTruthy();
    expect(screen.queryByLabelText("Job role")).toBeNull();   // no roles.assign
  });

  it("Sales Performance follows the leads.report permission, not the ADMIN role name (D-420)", async () => {
    window.location.hash = "";
    const request = vi.fn(async () => ({ items: [], page: 0, size: 100, total: 0 })) as never;
    const withoutReport: Me = { ...admin, permissions: ["employees.read"] };
    render(<Dashboard loadMe={() => Promise.resolve(withoutReport)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "Employees" })).toBeTruthy();
    expect(screen.queryByRole("tab", { name: "Sales Performance" })).toBeNull();
  });

  it("opens Sales Performance for an executive from the hash route", async () => {
    window.location.hash = "#employees/performance/rohan";
    const request = vi.fn(async (path: string) => {
      if (path.startsWith("/api/v1/admin/employees")) {
        return { items: [{ id: "2", firstName: "Rohan", lastName: "Sharma", username: "rohan", email: "rohan@example.com",
          mobile: "+919800000002", jobRole: "SALES_EXECUTIVE", status: "ACTIVE", statusReason: null, identityLinked: true }], total: 1 };
      }
      if (path.startsWith("/api/v1/sales/leads/summary")) {
        return { executives: [{ username: "rohan", attendedCount: 5, inProgressCount: 2, convertedCount: 2, lostCount: 1,
          conversionRate: 0.4, avgFirstResponseMinutes: 30 }], unclaimedCount: 0 };
      }
      return [];
    }) as never;
    render(<Dashboard loadMe={() => Promise.resolve(admin)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "Rohan Sharma" })).toBeTruthy();
    expect(screen.getByRole("tab", { name: "Sales Performance" }).getAttribute("aria-selected")).toBe("true");
    window.location.hash = "";
  });

  it("a Sales Executive gets only Memberships, named Dashboard and opened by default", async () => {
    const se: Me = {
      employee: { id: "2", firstName: "Sam", lastName: "One", email: "s@example.test", username: "sam.one", jobRole: "SALES_EXECUTIVE", status: "ACTIVE" },
      roles: ["SALES_EXECUTIVE"], permissions: ["memberships.register", "memberships.read_own"], modules: ["memberships"],
    };
    const request = vi.fn(async () => ({ membershipId: "GRH-LM-0105", provisional: true, items: [], total: 0 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(se)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "Loyalty Membership" })).toBeTruthy();
    expect(screen.getAllByRole("link").map((a) => a.textContent)).toEqual(["Dashboard"]);
    expect(screen.queryByText(/Leads/)).toBeNull();
  });

  it("switches between light and dark and remembers it (D-141)", async () => {
    window.location.hash = "";
    const request = vi.fn(async () => ({ items: [], page: 0, size: 100, total: 0 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(admin)} onSignOut={() => {}} request={request} />);
    const toggle = await screen.findByRole("button", { name: "Toggle theme" });
    const start = document.documentElement.getAttribute("data-theme");
    fireEvent.click(toggle);
    const next = start === "dark" ? "light" : "dark";
    expect(document.documentElement.getAttribute("data-theme")).toBe(next);
    expect(localStorage.getItem("gh_erp_theme")).toBe(next);
  });

  it("a Manager still gets the dashboard; the Sales Admin never does (D-137, D-141)", async () => {
    window.location.hash = "";
    const manager: Me = {
      employee: { id: "3", firstName: "Mohan", lastName: "M", email: "m@example.test", username: "mohan", jobRole: "MANAGER", status: "ACTIVE" },
      roles: ["MANAGER"], permissions: ["employees.read", "memberships.read_all"], modules: ["dashboard", "employees", "memberships"],
    };
    const request = vi.fn(async () => ({ items: [], page: 0, size: 1, total: 2, pendingCount: 2 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(manager)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "Welcome, Mohan M" })).toBeTruthy();
    expect(screen.getAllByRole("link").map((a) => a.textContent)).toEqual(["Dashboard", "Employees", "Memberships"]);
  });

  it("a Manager with rooms lands on the room board and keeps the dashboard in the menu (2.3-M5, D-482)", async () => {
    window.location.hash = "";
    const manager: Me = {
      employee: { id: "3", firstName: "Mohan", lastName: "M", email: "m@example.test", username: "mohan", jobRole: "MANAGER", status: "ACTIVE" },
      roles: ["MANAGER"], permissions: ["employees.read", "rooms.read"], modules: ["dashboard", "employees", "rooms"],
    };
    const request = vi.fn(async (path: string) => (path.endsWith("/setup-status") ? { empty: true, rooms: 0, types: [] }
      : { items: [], page: 0, size: 1, total: 2 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(manager)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByText(/No rooms are set up yet/)).toBeTruthy();
    expect(screen.getByRole("link", { name: "Rooms" }).getAttribute("aria-current")).toBe("page");
    cleanup();
    window.location.hash = "#dashboard";
    render(<Dashboard loadMe={() => Promise.resolve(manager)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "Welcome, Mohan M" })).toBeTruthy();
    window.location.hash = "";
  });

  it("a Housekeeper lands on the rooms to clean and has no other menu item (2.3-M5 plan §3.4)", async () => {
    window.location.hash = "";
    const keeper: Me = {
      employee: { id: "4", firstName: "Lata", lastName: "K", email: "l@example.test", username: "lata", jobRole: "HOUSEKEEPER", status: "ACTIVE" },
      roles: ["HOUSEKEEPER"], permissions: ["housekeeping.tasks_read_own", "housekeeping.tasks_complete"], modules: ["housekeeping"],
    };
    const request = vi.fn(async (path: string) => { if (path.endsWith("/stream")) throw new TypeError("Failed to fetch"); return []; }) as never;
    render(<Dashboard loadMe={() => Promise.resolve(keeper)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "My rooms" })).toBeTruthy();
    expect(screen.getAllByRole("link").map((a) => a.textContent)).toEqual(["Housekeeping"]);
    expect(screen.queryByRole("tab")).toBeNull();
  });

  it("roles.request gives a Manager the Role requests tab; roles.assign adds Permissions (2.2-R6a)", async () => {
    window.location.hash = "#employees";
    const manager: Me = {
      employee: { id: "3", firstName: "Mohan", lastName: "M", email: "m@example.test", username: "mohan", jobRole: "MANAGER", status: "ACTIVE" },
      roles: ["MANAGER"], permissions: ["employees.read", "roles.request"], modules: ["dashboard", "employees"],
    };
    const request = vi.fn(async () => ({ items: [], page: 0, size: 100, total: 0 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(manager)} onSignOut={() => {}} request={request} />);
    expect((await screen.findAllByRole("tab")).map((t) => t.textContent)).toEqual(["Team Roster", "Role requests"]);
    cleanup();
    const assigner: Me = { ...admin, permissions: ["employees.read", "employees.manage", "roles.assign", "audit.read"] };
    render(<Dashboard loadMe={() => Promise.resolve(assigner)} onSignOut={() => {}} request={request} />);
    expect((await screen.findAllByRole("tab")).map((t) => t.textContent)).toEqual(["Team Roster", "Role requests", "Permissions"]);
    window.location.hash = "";
  });

  it("explains when the ERP record is missing", async () => {
    render(<Dashboard loadMe={() => Promise.resolve({ ...admin, employee: null })} onSignOut={() => {}} />);
    expect(await screen.findByRole("alert")).toBeTruthy();
  });

  it("a link to a module the caller doesn't have says so and offers the way home (2.2-R4, D-430)", async () => {
    window.location.hash = "#audit";
    const exec: Me = { ...admin, roles: ["SALES_EXECUTIVE"], permissions: ["memberships.register", "memberships.read_own"], modules: ["memberships"] };
    const request = vi.fn(async () => ({ items: [], page: 0, size: 100, total: 0 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(exec)} onSignOut={() => {}} request={request} />);
    expect((await screen.findByRole("alert")).textContent).toContain("You don't have access to Audit log");
    fireEvent.click(screen.getByRole("button", { name: "Go to your home page" }));
    expect(window.location.hash).toBe("#memberships");
  });

  it("an unknown hash still opens the home page, with no message", async () => {
    window.location.hash = "#nothing-here";
    const request = vi.fn(async () => ({ items: [], page: 0, size: 100, total: 0 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(admin)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "Employees" })).toBeTruthy();
    expect(screen.queryByText(/don't have access/)).toBeNull();
  });

  it("an account with no modules is told so instead of an empty dashboard (2.2-R4, D-430)", async () => {
    window.location.hash = "";
    const onSignOut = vi.fn();
    render(<Dashboard loadMe={() => Promise.resolve({ ...admin, permissions: ["leads.read_queue"], modules: [] })} onSignOut={onSignOut} />);
    expect((await screen.findByRole("alert")).textContent).toBe("Your account has no ERP screens yet. Ask an administrator.");
    expect(screen.queryByRole("navigation")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Sign out" }));
    expect(onSignOut).toHaveBeenCalled();
  });

  it("signs out", async () => {
    const onSignOut = vi.fn();
    render(<Dashboard loadMe={() => Promise.resolve(admin)} onSignOut={onSignOut} />);
    fireEvent.click(await screen.findByRole("button", { name: "Sign out" }));
    expect(onSignOut).toHaveBeenCalled();
  });
});

describe("the permission catalogue's modules (2.2-R4 plan §3.4 item 5)", () => {
  const modules: { key: string; label: string }[] = JSON.parse(catalogueFile).modules;

  it("every module the backend can send has a label and an icon here, so no menu entry is blank", () => {
    expect(modules.length).toBeGreaterThan(0);
    for (const m of modules) {
      expect(MODULE_LABELS[m.key], m.key).toBeTruthy();
      expect(MODULE_ICONS[m.key], m.key).toBeTruthy();
      if (m.key !== "dashboard") expect(MODULE_LINES[m.key], m.key).toBeTruthy();
    }
  });

  it("the web app knows no module the catalogue doesn't have", () => {
    expect(Object.keys(MODULE_LABELS).sort()).toEqual(modules.map((m) => m.key).sort());
  });
});

describe("Role previews entry (2.2-P1, D-437)", () => {
  const assigner: Me = { ...admin, permissions: ["employees.read", "roles.assign"] };
  afterEach(() => { vi.unstubAllEnvs(); window.location.hash = ""; });

  it("shows for a roles.assign holder and opens a preview without any API request", async () => {
    vi.stubEnv("VITE_ROLE_PREVIEWS", "true");
    window.location.hash = "#previews/reception";
    const request = vi.fn(async () => ({ items: [], page: 0, size: 100, total: 0 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(assigner)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "Reception" })).toBeTruthy();
    expect(screen.getByRole("link", { name: /Role previews/ }).getAttribute("aria-current")).toBe("page");
    expect(screen.getByRole("note").textContent).toContain("Preview with sample data");
    expect(request).not.toHaveBeenCalled();
  });

  it("is hidden without roles.assign, even with the flag on", async () => {
    vi.stubEnv("VITE_ROLE_PREVIEWS", "true");
    window.location.hash = "#previews";
    const request = vi.fn(async () => ({ items: [], page: 0, size: 100, total: 0 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(admin)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "Employees" })).toBeTruthy();
    expect(screen.queryByRole("link", { name: /Role previews/ })).toBeNull();
  });

  it("is hidden when the flag is off", async () => {
    vi.stubEnv("VITE_ROLE_PREVIEWS", "false");
    window.location.hash = "#previews";
    const request = vi.fn(async () => ({ items: [], page: 0, size: 100, total: 0 })) as never;
    render(<Dashboard loadMe={() => Promise.resolve(assigner)} onSignOut={() => {}} request={request} />);
    expect(await screen.findByRole("heading", { name: "Employees" })).toBeTruthy();
    expect(screen.queryByRole("link", { name: /Role previews/ })).toBeNull();
  });
});
