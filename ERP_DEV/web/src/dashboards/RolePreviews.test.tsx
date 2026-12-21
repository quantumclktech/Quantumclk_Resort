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
