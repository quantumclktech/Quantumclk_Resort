// Browser end-to-end tests for staff sign-in on the Auth0 DEV tenant (2.0-I9a, D-402). Local only: needs the stack,
// internet and the E2E_* values in ERP_DEV/.env. Uses the installed Google Chrome (no browser download).
// Traces and videos are off on purpose: they would record the typed password and codes.
import { defineConfig } from "@playwright/test";

export default defineConfig({
  testDir: "./tests",
  fullyParallel: false,
  workers: 1,                 // one tenant, one Admin: the flows run in order
  retries: 0,                 // a flaky sign-in must show, not be hidden
  timeout: 180_000,
  expect: { timeout: 20_000 },
  reporter: [["list"]],
  use: {
    baseURL: process.env.E2E_ERP_URL || "http://localhost:5173",
    channel: "chrome",
    headless: process.env.E2E_HEADED !== "1",
    trace: "off",
    video: "off",
    screenshot: "only-on-failure",
  },
});
