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
