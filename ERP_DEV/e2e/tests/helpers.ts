// Shared steps for the staff E2E tests (2.0-I9a). Auth0 Universal Login pages are found by their roles and labels
// (D-390 Identifier First; texts from infra/auth0 prompts), not CSS, so a restyle doesn't break them.
import { expect, type Page } from "@playwright/test";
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

/** A new Sales Executive with unique, valid values (name prefix E2E, D-403). */
export function newPerson() {
  const n = Date.now().toString().slice(-7);
  const letters = (s: string) => s.replace(/\d/g, (d) => "ABCDEFGHIJ"[+d]);
  return {
    firstName: "E2E",
    lastName: `Exec ${letters(n.slice(-4))}`,
    email: `e2e.exec.${n}@goldenhills.local`,
    username: `e2e.exec.${n}`,
    mobile: `+9198${n}0`.slice(0, 13),
    pan: `ABC${"P"}${letters(n.slice(-1))}${n.slice(-4)}Z`,
    password: `E2e-${n}-${Math.random().toString(36).slice(2, 10)}!Aa`,
  };
}
