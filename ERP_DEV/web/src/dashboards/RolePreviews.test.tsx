import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { RolePreviews } from "./RolePreviews";
import { ROLE_PREVIEWS, previewsEnabled } from "./registry";

afterEach(() => {
  cleanup();
  vi.unstubAllEnvs();
});

describe("role dashboard previews (2.2-P1, D-437)", () => {
  it("lists the previews with the unit each role arrives in", () => {
    render(<RolePreviews role={undefined} />);
    expect(screen.getByRole("heading", { name: "Role previews" })).toBeTruthy();
    const reception = screen.getByRole("link", { name: /Reception/ });
    expect(reception.getAttribute("href")).toBe("#previews/reception");
    expect(reception.textContent).toContain("2.1-A5");
  });

  it("every registered preview names its role, unit and the plan it follows", () => {
    expect(ROLE_PREVIEWS.length).toBeGreaterThan(0);
    for (const p of ROLE_PREVIEWS) {
      expect(p.role).toMatch(/^[A-Z_]+$/);
      expect(p.unit).toMatch(/^2\.\d+/);
      expect(p.source).not.toBe("");
    }
  });

  it("Reception shows the front-desk dashboard from sample data, under the preview banner", async () => {
    render(<RolePreviews role="reception" />);
    const banner = await screen.findByRole("note");
    expect(banner.textContent).toContain("Preview with sample data");
    expect(banner.textContent).toContain("2.1-A5");
    expect(screen.getByRole("heading", { name: "Reception" })).toBeTruthy();
    // 2.4 §3.9: today strip, arrivals, in-house, alerts, quick actions
    expect(screen.getByText("Arrivals")).toBeTruthy();
    expect(screen.getByRole("table", { name: "Arrivals today" })).toBeTruthy();
    expect(screen.getByRole("table", { name: "In-house guests" })).toBeTruthy();
    expect(screen.getByRole("list", { name: "Alerts" })).toBeTruthy();
    const arrivals = within(screen.getByRole("table", { name: "Arrivals today" })).getAllByRole("row");
    expect(arrivals.length).toBeGreaterThan(3);   // header + sample rows
  });

  it("actions are not connected and say so", async () => {
    render(<RolePreviews role="reception" />);
    fireEvent.click(await screen.findByRole("button", { name: "Walk-in" }));
    expect(screen.getByRole("status").textContent).toContain("Not connected yet");
  });

  it("an unknown role goes back to the list", () => {
    render(<RolePreviews role="nobody" />);
    expect(screen.getByRole("heading", { name: "Role previews" })).toBeTruthy();
  });

  it("is on in development and off in a production build unless switched on", () => {
    vi.stubEnv("DEV", true);
    expect(previewsEnabled()).toBe(true);
    vi.stubEnv("VITE_ROLE_PREVIEWS", "false");
    expect(previewsEnabled()).toBe(false);
    vi.stubEnv("DEV", false);
    vi.stubEnv("VITE_ROLE_PREVIEWS", "");
    expect(previewsEnabled()).toBe(false);
    vi.stubEnv("VITE_ROLE_PREVIEWS", "true");
    expect(previewsEnabled()).toBe(true);
  });
});

describe("role previews, step 2 (2.2-P1)", () => {
  it.each(ROLE_PREVIEWS.map((p) => [p.slug, p] as const))("%s renders its title and the banner naming its unit", async (_slug, p) => {
    render(<RolePreviews role={p.slug} />);
    expect((await screen.findByRole("note")).textContent).toContain(p.unit);
    expect(screen.getByRole("heading", { level: 1, name: p.title })).toBeTruthy();
  });

  it("Reservations Manager: 14-day occupancy, rate plans awaiting the GM, channel sync, pickup by source (2.1-B5)", async () => {
    render(<RolePreviews role="reservations-manager" />);
    expect((await screen.findByRole("note")).textContent).toContain("2.1-A3");
    expect(within(screen.getByRole("list", { name: "Occupancy, next 14 days" })).getAllByRole("listitem")).toHaveLength(14);
    expect(screen.getByRole("table", { name: "Rate plans waiting for the GM" })).toBeTruthy();
    const channels = screen.getByRole("table", { name: "OTA channels" });
    expect(within(channels).getByText("OTA A")).toBeTruthy();
    expect(within(channels).getAllByText(/Failed|Needs review/).length).toBeGreaterThan(0);
    expect(screen.getByRole("list", { name: "Pickup by source" })).toBeTruthy();
  });

  it("Housekeeping Supervisor: tasks by status and zone, inspections, urgent rooms, staff load, lost and found (2.4 §4.3)", async () => {
    render(<RolePreviews role="housekeeping-supervisor" />);
    expect((await screen.findByRole("note")).textContent).toContain("2.3-M5");
    expect(screen.getByRole("table", { name: "Tasks by zone" })).toBeTruthy();
    expect(screen.getByRole("table", { name: "Waiting for inspection" })).toBeTruthy();
    expect(screen.getByRole("list", { name: "Urgent rooms" })).toBeTruthy();
    expect(screen.getByRole("list", { name: "Staff load" })).toBeTruthy();
    expect(screen.getByRole("table", { name: "Lost and found" })).toBeTruthy();
  });

  it("Housekeeper: my tasks in priority order, urgent first, with Start / Finish not connected", async () => {
    render(<RolePreviews role="housekeeper" />);
    expect((await screen.findByRole("note")).textContent).toContain("2.3-M5");
    const tasks = within(screen.getByRole("list", { name: "My tasks" })).getAllByRole("listitem");
    expect(tasks.length).toBeGreaterThan(2);
    expect(tasks[0].textContent).toContain("Urgent");
    fireEvent.click(within(tasks[0]).getByRole("button", { name: /Start/ }));
    expect(screen.getByRole("status").textContent).toContain("Not connected yet");
  });
});

describe("role previews, step 3 (2.2-P1)", () => {
  it("Accounts: payments by method, reconciliation exceptions, shift variances, outstanding by age, refunds (2.5 §5.9, 2.9 §2.6)", async () => {
    render(<RolePreviews role="accounts" />);
    expect((await screen.findByRole("note")).textContent).toContain("2.5-B2");
    expect(within(screen.getByRole("list", { name: "Payments by method today" })).getAllByRole("listitem").length).toBeGreaterThan(3);
    expect(screen.getByRole("table", { name: "Reconciliation exceptions" })).toBeTruthy();
    expect(screen.getByRole("table", { name: "Shift variances" })).toBeTruthy();
    const ageing = within(screen.getByRole("list", { name: "Outstanding by age" })).getAllByRole("listitem");
    expect(ageing.map((li) => li.textContent)).toEqual([
      expect.stringContaining("0–30 days"), expect.stringContaining("31–60 days"),
      expect.stringContaining("61–90 days"), expect.stringContaining("90+ days"),
    ]);
    expect(screen.getByRole("table", { name: "Refunds queue" })).toBeTruthy();
  });

  it("Maintenance: my tickets on the phone, P1 first, with SLA due and Start / Hold / Resolve not connected (2.8 §2.1–2.2)", async () => {
    render(<RolePreviews role="maintenance" />);
    expect((await screen.findByRole("note")).textContent).toContain("2.8-O2");
    const tickets = within(screen.getByRole("list", { name: "My tickets" })).getAllByRole("listitem");
    expect(tickets.length).toBeGreaterThan(2);
    expect(tickets[0].textContent).toContain("P1");
    expect(tickets[0].textContent).toMatch(/SR-\d{4}-\d{6}/);
    expect(tickets[0].textContent).toContain("Resolve by");
    fireEvent.click(within(tickets[0]).getByRole("button", { name: /Hold/ }));
    expect(screen.getByRole("status").textContent).toContain("Not connected yet");
  });

  it("Spa / Facilities: appointment book by therapist, facility check-ins against capacity, member verification (2.8 §3–4)", async () => {
    render(<RolePreviews role="spa-facilities" />);
    expect((await screen.findByRole("note")).textContent).toContain("2.8-O8");
    const book = screen.getByRole("region", { name: "Appointment book" });
    expect(within(book).getAllByRole("list").length).toBeGreaterThan(1);   // one column per therapist
    const facilities = screen.getByRole("table", { name: "Facilities today" });
    expect(within(facilities).getByText("Zip line")).toBeTruthy();
    expect(within(facilities).getAllByText(/Maintenance|Open|Closed/).length).toBeGreaterThan(0);
    const verify = screen.getByRole("region", { name: "Member verification" });
    expect(verify.textContent).toContain("C13");
  });
});

describe("role previews, step 4 (2.2-P1)", () => {
  it("the registry has exactly the eight planned roles (plan §2)", () => {
    expect(ROLE_PREVIEWS.map((p) => p.role)).toEqual([
      "RECEPTION", "RESERVATIONS_MANAGER", "HOUSEKEEPING_SUPERVISOR", "HOUSEKEEPER",
      "ACCOUNTS", "MAINTENANCE", "SPA_FACILITIES", "OWNER",
    ]);
  });

  it("Owner: occupancy / ADR / RevPAR trend, revenue by category vs last month, outstanding, members, OTA share (2.9 §2.6)", async () => {
    render(<RolePreviews role="owner" />);
    expect((await screen.findByRole("note")).textContent).toContain("2.9-P6");
    for (const kpi of ["Occupancy", "ADR", "RevPAR"]) expect(screen.getByText(kpi, { selector: ".dash-figure-label" })).toBeTruthy();
    // D-296: each KPI says how it is worked out
    expect(screen.getAllByText(/to be confirmed/).length).toBeGreaterThan(0);
    // the trend chart has a table as its alternative, one row per day
    fireEvent.click(screen.getByRole("button", { name: "Show as table" }));
    expect(within(screen.getByRole("table", { name: "Daily occupancy, ADR and RevPAR" })).getAllByRole("row")).toHaveLength(15);
    const revenue = screen.getByRole("table", { name: "Revenue by category, month to date" });
    expect(within(revenue).getByText("Last month, same days")).toBeTruthy();
    expect(within(screen.getByRole("list", { name: "Outstanding by age" })).getAllByRole("listitem")).toHaveLength(4);
    expect(screen.getByRole("region", { name: "Members" })).toBeTruthy();
    expect(within(screen.getByRole("list", { name: "Room nights by source" })).getByText(/OTA A/)).toBeTruthy();
  });
});
