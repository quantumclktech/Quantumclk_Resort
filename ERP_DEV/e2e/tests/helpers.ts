// Shared steps for the staff E2E tests (2.0-I9a). Auth0 Universal Login pages are found by their roles and labels
// (D-390 Identifier First; texts from infra/auth0 prompts), not CSS, so a restyle doesn't break them.
import { expect, type BrowserContext, type Page } from "@playwright/test";
import { loadEnv } from "../lib/env.mjs";
import { msToNextWindow, totp } from "../lib/totp.mjs";
import { createHash } from "node:crypto";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

export const env = loadEnv();
export const ADMIN = {
  email: (env.E2E_ADMIN_EMAIL || "e2e.admin@goldenhills.local").toLowerCase(),
  password: env.E2E_ADMIN_PASSWORD as string,
  key: env.E2E_ADMIN_TOTP_SECRET as string,
};
/** The second E2E Admin (2.2-R6a, D-445): approves the four-eyes request the first one makes (requester ≠ approver, D-444). */
export const ADMIN2 = {
  email: (env.E2E_ADMIN2_EMAIL || "e2e.admin2@goldenhills.local").toLowerCase(),
  password: env.E2E_ADMIN2_PASSWORD as string,
  key: env.E2E_ADMIN2_TOTP_SECRET as string,
};
const MAILPIT = env.MAILPIT_URL || "http://localhost:8025";

/**
 * Auth0 refuses a code used twice, also across runs. The time slots already used are kept in .auth/used-slots.json
 * (git-ignored): a hash of the key and the slot number only, never a code or key. A used slot means: wait for the next.
 */
const usedFile = join(dirname(fileURLToPath(import.meta.url)), "..", ".auth", "used-slots.json");
const slot = () => Math.floor(Date.now() / 30_000);
export async function freshCode(key: string): Promise<string> {
  const id = createHash("sha256").update(key).digest("hex").slice(0, 16);
  const used: Record<string, number> = existsSync(usedFile) ? JSON.parse(readFileSync(usedFile, "utf8")) : {};
  if (used[id] !== undefined && used[id] >= slot()) await new Promise((r) => setTimeout(r, msToNextWindow() + 1500));
  used[id] = slot();
  mkdirSync(dirname(usedFile), { recursive: true });
  writeFileSync(usedFile, JSON.stringify(used));
  return totp(key);
}

/** From the ERP sign-in page: card → email → password → OTP challenge. Returns when the ERP shows the person. */
export async function staffSignIn(page: Page, card: "Sales Admin" | "Sales Executive", who: { email: string; password: string; key: string }) {
  await page.goto("/erp/");
  await page.getByRole("button", { name: new RegExp(`^${card}`) }).click();
  await authEmailAndPassword(page, who.email, who.password);
  await expect(page.getByRole("heading", { name: "Enter your 6-digit code" })).toBeVisible();
  await page.getByRole("textbox", { name: "Enter your one-time code" }).fill(await freshCode(who.key));
  await page.getByRole("button", { name: "Continue" }).click();
  await expect(page.getByRole("button", { name: "Sign out" })).toBeVisible();
}

export async function authEmailAndPassword(page: Page, email: string, password: string) {
  const id = page.getByRole("textbox", { name: "Email address" });
  await id.waitFor();
  if ((await id.inputValue()) !== email) await id.fill(email);
  await page.getByRole("button", { name: "Continue" }).click();
  await page.getByRole("textbox", { name: "Password", exact: true }).fill(password);
  await page.getByRole("button", { name: "Continue" }).click();
}

/** The newest email to `to` in Mailpit (waits up to 30 s). */
export async function latestMail(to: string, after = 0): Promise<{ subject: string; text: string }> {
  for (let i = 0; i < 30; i++) {
    const r = await fetch(`${MAILPIT}/api/v1/search?query=${encodeURIComponent(`to:"${to}"`)}`);
    const list = (await r.json()).messages ?? [];
    const m = list.find((x: { Created: string }) => Date.parse(x.Created) >= after);
    if (m) {
      const full = await (await fetch(`${MAILPIT}/api/v1/message/${m.ID}`)).json();
      return { subject: full.Subject, text: full.Text };
    }
    await new Promise((r) => setTimeout(r, 1000));
  }
  throw new Error(`No email to ${to} arrived in Mailpit`);
}

export function linkIn(text: string): string {
  const m = text.match(/https:\/\/\S+[?&]ticket=\S+/);
  if (!m) throw new Error("No setup link in the email");
  return m[0];
}

/** A new test employee with unique, valid values (name prefix E2E, D-403): a Sales Executive, or with "mgr" a Manager (2.2-R6a). */
export function newPerson(kind: "exec" | "mgr" = "exec") {
  const n = Date.now().toString().slice(-7);
  const letters = (s: string) => s.replace(/\d/g, (d) => "ABCDEFGHIJ"[+d]);
  return {
    firstName: "E2E",
    lastName: `${kind === "mgr" ? "Mgr" : "Exec"} ${letters(n.slice(-4))}`,
    email: `e2e.${kind}.${n}@goldenhills.local`,
    username: `e2e.${kind}.${n}`,
    mobile: `+9198${n}0`.slice(0, 13),
    pan: `ABC${"P"}${letters(n.slice(-1))}${n.slice(-4)}Z`,
    password: `E2e-${n}-${Math.random().toString(36).slice(2, 10)}!Aa`,
  };
}

/** Answers the ERP's reason prompt (window.prompt) once. */
export function answerPrompt(page: Page, reason: string) {
  page.once("dialog", (d) => void d.accept(reason));
}

/**
 * On Auth0's "Protect your account" page: shows the setup key, reads it, enters the first code, then confirms the
 * one-time recovery code page ("Almost There!", 2.0 §2A: recovery codes are shown once). Neither value is logged.
 */
export async function enrolAuthenticator(page: Page): Promise<string> {
  await expect(page.getByRole("heading", { name: "Protect your account" })).toBeVisible();
  await page.getByRole("button", { name: "Trouble Scanning?" }).click();
  const key = (await page.getByText(/^[A-Z2-7]{16,}$/).first().textContent())!.trim();
  await page.getByRole("textbox", { name: "Enter your one-time code" }).fill(await freshCode(key));
  await page.getByRole("button", { name: "Continue" }).click();
  await expect(page.getByRole("heading", { name: "Almost There!" })).toBeVisible();
  await page.getByText("I have safely recorded this code").click();   // the styled label covers the checkbox
  await expect(page.getByRole("checkbox", { name: "I have safely recorded this code" })).toBeChecked();
  await page.getByRole("button", { name: "Continue" }).click();
  return key;
}

/** The invite link sets the password (Auth0 "Set your password" page) in the person's own browser context. */
export async function setPasswordFromInvite(ctx: BrowserContext, link: string, password: string): Promise<Page> {
  const page = await ctx.newPage();
  await page.goto(link);
  await expect(page.getByRole("heading", { name: "Set your password" })).toBeVisible();
  await page.getByRole("textbox", { name: "New password", exact: true }).fill(password);
  await page.getByRole("textbox", { name: "Re-enter new password" }).fill(password);
  await page.getByRole("button", { name: "Reset password" }).click();
  await expect(page.getByRole("heading", { name: "Password Changed!" })).toBeVisible();
  return page;
}

/**
 * Opens Rooms and makes these rooms; ends on the Rooms tab. On an empty pms_db through the guided setup (from scratch),
 * otherwise with Add rooms. The tag keeps the names of a new room type and zone unique.
 */
export async function addRooms(page: Page, tag: string, numbers: string[]) {
  const rooms = numbers.length === 1 ? "room" : "rooms";
  await page.getByRole("link", { name: "Rooms", exact: true }).click();
  const fresh = page.getByRole("button", { name: /Start from scratch/ });
  const list = page.getByRole("tab", { name: "Rooms" });
  await expect(fresh.or(list).first()).toBeVisible();
  if (await fresh.isVisible()) {
    await fresh.click();
    const row = page.getByRole("group", { name: "Room type 1" });
    await row.getByLabel("Name").fill(`E2E Cottage ${tag}`);
    await row.getByLabel("Category").fill("E2E");
    await page.getByRole("button", { name: "Next" }).click();
    await page.getByLabel("New zone").fill(`E2E zone ${tag}`);
    await page.getByRole("button", { name: "Add zone" }).click();
    await page.getByRole("button", { name: "Next" }).click();
    const type = page.getByRole("region", { name: `E2E Cottage ${tag}` });
    await type.getByText("A list", { exact: true }).click();   // the styled label covers the radio
    await type.getByRole("textbox", { name: "Numbers" }).fill(numbers.join(", "));
    await type.getByRole("button", { name: "Add these rooms" }).click();
    await page.getByRole("button", { name: "Next" }).click();
    await page.getByRole("button", { name: "Save rooms" }).click();
    await expect(page.getByRole("heading", { name: "Rooms are set up" })).toBeVisible();
    await page.getByRole("button", { name: "Go to rooms" }).click();
    await list.click();   // the page opens on the board (2.3-M5, D-482); these steps use the list
  } else {
    await list.click();
    await page.getByRole("button", { name: "Add rooms" }).click();
    const dialog = page.getByRole("dialog", { name: "Add rooms" });
    await dialog.getByText("A list", { exact: true }).click();   // the styled label covers the radio
    await dialog.getByRole("textbox", { name: "Numbers" }).fill(numbers.join(", "));
    await dialog.getByRole("button", { name: `Add ${numbers.length} ${rooms}` }).click();
    await expect(page.getByRole("status")).toContainText(`${numbers.length} ${rooms} added`);
  }
}

/**
 * The same person in another page of the same browser. The Auth0 session is there already: the ERP opens by itself, or
 * after one press on the sign-in page (the browser may block the silent check, auth.ts), at most with a fresh code.
 */
export async function openSignedIn(page: Page, card: "Sales Admin" | "Sales Executive", key: string) {
  const inside = page.getByRole("button", { name: "Sign out" });
  const start = page.getByRole("button", { name: new RegExp(`^${card}`) });
  const code = page.getByRole("textbox", { name: "Enter your one-time code" });
  await page.goto("/erp/");
  await expect(inside.or(start).first()).toBeVisible();
  if (await inside.isVisible()) return;
  await start.click();
  await expect(inside.or(code).first()).toBeVisible();
  if (await code.isVisible()) {
    await code.fill(await freshCode(key));
    await page.getByRole("button", { name: "Continue" }).click();
  }
  await expect(inside).toBeVisible();
}
