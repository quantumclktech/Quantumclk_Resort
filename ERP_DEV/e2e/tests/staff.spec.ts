// Staff sign-in, clicked through in a real browser against the Auth0 dev tenant (2.0 plan §2B #1, §11 #3 and #9;
// SECURITY-TESTS.md). One story, in order: the E2E Admin signs in, adds a Sales Executive, the new person sets a
// password from the invite email and enrols an authenticator, the Admin resets their OTP, then deactivates them.
import { expect, test, type BrowserContext, type Page } from "@playwright/test";
import { ADMIN, authEmailAndPassword, freshCode, latestMail, linkIn, newPerson, staffSignIn } from "./helpers";

test.describe.configure({ mode: "serial" });

const person = newPerson();
let admin: Page;
let execCtx: BrowserContext;
let exec: Page;
let execKey = "";
let inviteLink = "";

test.beforeAll(async ({ browser }) => {
  admin = await (await browser.newContext()).newPage();
  execCtx = await browser.newContext();
  exec = await execCtx.newPage();
});

const row = (email: string) => admin.getByRole("row").filter({ hasText: email });

/** Answers the ERP's reason prompt (window.prompt) once. */
function answerPrompt(page: Page, reason: string) {
  page.once("dialog", (d) => void d.accept(reason));
}

/**
 * On Auth0's "Protect your account" page: shows the setup key, reads it, enters the first code, then confirms the
 * one-time recovery code page ("Almost There!", 2.0 §2A: recovery codes are shown once). Neither value is logged.
 */
async function enrolAuthenticator(page: Page): Promise<string> {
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

async function waitForStatus(email: string, status: RegExp) {
  await expect(async () => {
    // Another page and back reloads the roster (a page reload would start a new sign-in: tokens live in memory).
    await admin.getByRole("link", { name: "Audit log" }).click();
    await admin.getByRole("link", { name: "Employees" }).click();
    await expect(row(email)).toContainText(status, { timeout: 3_000 });
  }).toPass({ timeout: 90_000, intervals: [5_000] });
}

test("the Admin signs in with password and authenticator code and lands on Employees", async () => {
  await staffSignIn(admin, "Sales Admin", ADMIN);
  await expect(admin.getByRole("heading", { name: "Employees", level: 1 })).toBeVisible();
  await expect(admin.getByRole("complementary").getByText("E2E Admin", { exact: true })).toBeVisible();
});

test("the Admin adds a Sales Executive and the invite email names the role, with a link and no password", async () => {
  const form = admin.getByRole("form", { name: "Add employee" });
  await form.getByRole("textbox", { name: "First name" }).fill(person.firstName);
  await form.getByRole("textbox", { name: "Last name" }).fill(person.lastName);
  await form.getByRole("textbox", { name: "Email" }).fill(person.email);
  await form.getByRole("textbox", { name: "Username" }).fill(person.username);
  await form.getByRole("textbox", { name: /Mobile/ }).fill(person.mobile);
  await form.getByRole("textbox", { name: "PAN" }).fill(person.pan);
  await form.getByRole("checkbox", { name: "Membership" }).check();   // 2.2-R3: an extra department; Sales is the main one
  const sentAfter = Date.now() - 5_000;
  await form.getByRole("button", { name: "Add employee" }).click();
  await expect(row(person.email)).toContainText(/Invited/i);
  await expect(row(person.email)).toContainText("Sales (main) · Membership");

  const mail = await latestMail(person.email, sentAfter);
  expect(mail.subject).toBe("You've been added to the Golden Hills ERP");
  expect(mail.text).toContain("as Sales Executive by e2e.admin");
  inviteLink = linkIn(mail.text);
  expect(mail.text.replace(inviteLink, "")).not.toMatch(/\b\d{6}\b|password:/i);
});

test("the link sets the password once; the first sign-in enrols the authenticator and opens Memberships", async () => {
  await exec.goto(inviteLink);
  await expect(exec.getByRole("heading", { name: "Set your password" })).toBeVisible();
  await exec.getByRole("textbox", { name: "New password", exact: true }).fill(person.password);
  await exec.getByRole("textbox", { name: "Re-enter new password" }).fill(person.password);
  await exec.getByRole("button", { name: "Reset password" }).click();
  await expect(exec.getByRole("heading", { name: "Password Changed!" })).toBeVisible();

  // The same link a second time: Auth0 must not offer to set a password again (§11 #9 "works once").
  const again = await execCtx.newPage();
  await again.goto(inviteLink);
  await expect(again.getByRole("heading", { name: "Set your password" })).toHaveCount(0, { timeout: 10_000 });
  await again.close();

  await exec.goto("/erp/");
  await exec.getByRole("button", { name: /^Sales Executive/ }).click();
  await authEmailAndPassword(exec, person.email, person.password);
  execKey = await enrolAuthenticator(exec);
  await expect(exec.getByRole("button", { name: "Sign out" })).toBeVisible();
  await expect(exec.getByRole("heading", { name: "Loyalty Membership", level: 1 })).toBeVisible();
  await waitForStatus(person.email, /Active/);
});

test("Reset OTP signs the person out and the next sign-in asks for a new authenticator", async () => {
  answerPrompt(admin, "E2E: lost phone");
  await row(person.email).getByRole("button", { name: `Reset OTP for ${person.firstName} ${person.lastName}` }).click();
  await expect(admin.getByText(`OTP reset for ${person.firstName} ${person.lastName}.`)).toBeVisible();

  await exec.goto("/erp/");
  await exec.getByRole("button", { name: /^Sales Executive/ }).click();
  await authEmailAndPassword(exec, person.email, person.password);
  const newKey = await enrolAuthenticator(exec);
  expect(newKey).not.toBe(execKey);
  execKey = newKey;
  await expect(exec.getByRole("heading", { name: "Loyalty Membership", level: 1 })).toBeVisible();
});

test("after Deactivate the open session is refused on its next call and the person can't sign in again", async () => {
  answerPrompt(admin, "E2E: test finished");
  await row(person.email).getByRole("button", { name: "Deactivate" }).click();
  await expect(row(person.email)).toContainText(/Disabled/i);

  // The still-open browser of the Sales Executive: its next API call is refused at once (blocklist, no 5-minute gap).
  const refused = exec.waitForResponse((r) => r.url().includes("/api/v1/") && r.status() === 401);
  await exec.getByRole("tab", { name: "My members" }).click();
  expect((await refused).status()).toBe(401);

  // A fresh sign-in is stopped by Auth0 (blocked, and the staff-login Action refuses erp_status DISABLED).
  const fresh = await (await exec.context().browser()!.newContext()).newPage();
  await fresh.goto("/erp/");
  await fresh.getByRole("button", { name: /^Sales Executive/ }).click();
  await authEmailAndPassword(fresh, person.email, person.password);
  await expect(fresh.getByRole("button", { name: "Sign out" })).toHaveCount(0, { timeout: 15_000 });
  await expect(fresh.getByText(/blocked|disabled|not allowed|denied|unauthori[sz]ed/i).first()).toBeVisible();
});

test("clean-up: every other E2E Sales Executive left from earlier runs is deactivated (D-403)", async () => {
  await admin.getByRole("link", { name: "Audit log" }).click();
  await admin.getByRole("link", { name: "Employees" }).click();
  await expect(row(person.email)).toContainText(/Disabled/i);   // the roster has loaded before anything is counted
  const leftovers = admin.getByRole("row").filter({ hasText: /e2e\.exec\./ }).filter({ has: admin.getByRole("button", { name: "Deactivate" }) });
  for (let n = await leftovers.count(); n > 0; n = await leftovers.count()) {
    // The dev tenant's Management API allows only a few calls a second; a refused call shows "try again" and
    // changes nothing (502), so try again after a pause.
    await expect(async () => {
      answerPrompt(admin, "E2E: clean-up of an earlier test run");
      await leftovers.first().getByRole("button", { name: "Deactivate" }).click();
      await expect(leftovers).toHaveCount(n - 1, { timeout: 5_000 });
    }).toPass({ timeout: 60_000, intervals: [5_000] });
  }
});
