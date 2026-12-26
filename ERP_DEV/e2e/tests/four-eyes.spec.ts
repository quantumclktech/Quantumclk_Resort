// Four-eyes for a sensitive role, clicked through in a real browser against the Auth0 dev tenant (2.2-R6a plan §4 and
// §10; D-224, D-440, D-443, D-444, D-445). One story, in order: the E2E Admin adds a Manager, who signs in; the Admin
// asks for that Manager to become an Administrator and can't approve the request themselves; the second E2E Admin
// approves it with a fresh OTP; the Manager's next click asks them to sign in again, and they come back as an
// Administrator (Audit log in the menu, Permissions tab). Clean-up deactivates the test Managers (D-403).
//
// Needs both E2E Admins (README "One-time setup": npm run create-admin and npm run create-admin2).
import { expect, test, type BrowserContext, type Page } from "@playwright/test";
import {
  ADMIN, ADMIN2, answerPrompt, authEmailAndPassword, enrolAuthenticator, freshCode, latestMail, linkIn, newPerson,
  setPasswordFromInvite, staffSignIn,
} from "./helpers";

test.describe.configure({ mode: "serial" });

const person = newPerson("mgr");
const name = `${person.firstName} ${person.lastName}`;
let admin: Page;
let admin2: Page;
let mgrCtx: BrowserContext;
let mgr: Page;
let mgrKey = "";

test.beforeAll(async ({ browser }) => {
  test.skip(!ADMIN2.password || !ADMIN2.key, "E2E_ADMIN2_PASSWORD / E2E_ADMIN2_TOTP_SECRET are not in ERP_DEV/.env (D-445)");
  admin = await (await browser.newContext()).newPage();
  admin2 = await (await browser.newContext()).newPage();
  mgrCtx = await browser.newContext();
});

const rowIn = (page: Page, text: string) => page.getByRole("row").filter({ hasText: text });

/** Another page and back reloads the list (a page reload would start a new sign-in: tokens live in memory). */
async function reopenEmployees(page: Page) {
  await page.getByRole("link", { name: "Audit log" }).click();
  await page.getByRole("link", { name: "Employees" }).click();
}

test("the Admin adds a Manager, who sets a password, enrols an authenticator and signs in without Administrator pages", async () => {
  await staffSignIn(admin, "Sales Admin", ADMIN);
  const form = admin.getByRole("form", { name: "Add employee" });
  await form.getByRole("textbox", { name: "First name" }).fill(person.firstName);
  await form.getByRole("textbox", { name: "Last name" }).fill(person.lastName);
  await form.getByRole("textbox", { name: "Email" }).fill(person.email);
  await form.getByRole("textbox", { name: "Username" }).fill(person.username);
  await form.getByRole("textbox", { name: /Mobile/ }).fill(person.mobile);
  await form.getByRole("textbox", { name: "PAN" }).fill(person.pan);
  await form.getByRole("combobox", { name: /^Job role/ }).selectOption({ label: "Manager" });   // GIVE for roles.assign (D-447)
  const sentAfter = Date.now() - 5_000;
  await form.getByRole("button", { name: "Add employee" }).click();
  await expect(rowIn(admin, person.email)).toContainText(/Invited/i);
  await expect(rowIn(admin, person.email)).toContainText("Manager");

  const mail = await latestMail(person.email, sentAfter);
  mgr = await setPasswordFromInvite(mgrCtx, linkIn(mail.text), person.password);
  await mgr.goto("/erp/");
  await mgr.getByRole("button", { name: /^Sales Admin/ }).click();   // the card only starts the sign-in; the role decides
  await authEmailAndPassword(mgr, person.email, person.password);
  mgrKey = await enrolAuthenticator(mgr);
  await expect(mgr.getByRole("button", { name: "Sign out" })).toBeVisible();
  await expect(mgr.getByRole("link", { name: "Employees" })).toBeVisible();
  await expect(mgr.getByRole("link", { name: "Audit log" })).toHaveCount(0);   // audit.read is ADMIN-only
});

test("the Admin asks for Administrator: it becomes a four-eyes request the Admin can't approve themselves", async () => {
  // A fresh sign-in keeps the OTP younger than 5 minutes, so the request needs no step-up redirect (D-191).
  admin = await (await admin.context().browser()!.newContext()).newPage();
  await staffSignIn(admin, "Sales Admin", ADMIN);
  await admin.getByRole("button", { name: `Change role for ${name}` }).click();
  const dialog = admin.getByRole("dialog", { name: `Change role for ${name}` });
  await dialog.getByRole("combobox", { name: /^New role/ }).selectOption({ label: "Administrator — needs a second Administrator" });
  await expect(dialog.getByRole("note")).toContainText("another Administrator must approve");
  await dialog.getByRole("textbox", { name: /Reason/ }).fill("E2E: four-eyes test");
  await dialog.getByRole("button", { name: "Send for approval" }).click();
  await expect(admin.getByText(`Request sent. Another Administrator must approve it before ${name} becomes Administrator.`)).toBeVisible();

  await admin.getByRole("tab", { name: "Role requests" }).click();
  const request = rowIn(admin, person.username);
  await expect(request).toContainText("Manager → Administrator");
  await expect(request).toContainText("Four-eyes");
  await expect(request.getByRole("button", { name: `Approve request for ${name}` })).toHaveCount(0);   // D-444
  await expect(request.getByRole("button", { name: `Cancel request for ${name}` })).toBeVisible();
});

test("the second Admin approves; the Manager's next click asks them to sign in again and they return as Administrator", async () => {
  await staffSignIn(admin2, "Sales Admin", ADMIN2);
  await admin2.getByRole("tab", { name: "Role requests" }).click();
  const request = rowIn(admin2, person.username);
  await expect(request).toContainText("Four-eyes");
  await request.getByRole("button", { name: `Approve request for ${name}` }).click();
  await expect(admin2.getByText(`Approved: ${name} is now Administrator. They have been signed out.`)).toBeVisible();

  // The Manager's still-open browser: the next API call is refused (permission-change marker, D-434), and the app
  // starts a new sign-in. Auth0 ended the session, so it asks for the password and the code again.
  const refused = mgr.waitForResponse((r) => r.url().includes("/api/v1/") && r.status() === 401);
  await mgr.getByRole("link", { name: "Employees" }).click();
  expect((await refused).status()).toBe(401);
  await authEmailAndPassword(mgr, person.email, person.password);
  await expect(mgr.getByRole("heading", { name: "Enter your 6-digit code" })).toBeVisible();
  await mgr.getByRole("textbox", { name: "Enter your one-time code" }).fill(await freshCode(mgrKey));
  await mgr.getByRole("button", { name: "Continue" }).click();
  await expect(mgr.getByRole("button", { name: "Sign out" })).toBeVisible();
  await expect(mgr.getByRole("link", { name: "Audit log" })).toBeVisible();
  await mgr.getByRole("link", { name: "Employees" }).click();
  await expect(mgr.getByRole("tab", { name: "Permissions" })).toBeVisible();

  await admin2.getByRole("combobox", { name: /^Show/ }).selectOption({ label: "All" });
  await expect(rowIn(admin2, person.username).first()).toContainText("Approved");
});

let cleaned = false;

test("clean-up: the test Managers (now Administrators) of this and earlier runs are deactivated (D-403)", async () => {
  cleaned = true;
  await reopenEmployees(admin2);
  await expect(rowIn(admin2, person.email)).toContainText("Administrator");
  const leftovers = admin2.getByRole("row").filter({ hasText: /e2e\.mgr\./ }).filter({ has: admin2.getByRole("button", { name: "Deactivate" }) });
  for (let n = await leftovers.count(); n > 0; n = await leftovers.count()) {
    // Same pause-and-retry as staff.spec.ts: the dev tenant's Management API allows only a few calls a second.
    await expect(async () => {
      answerPrompt(admin2, "E2E: clean-up of the four-eyes test");
      await leftovers.first().getByRole("button", { name: "Deactivate" }).click();
      await expect(leftovers).toHaveCount(n - 1, { timeout: 5_000 });
    }).toPass({ timeout: 60_000, intervals: [5_000] });
  }
});

// When an earlier step failed (e.g. Auth0 refusing to end sessions, Q-218) the clean-up test above doesn't run: the
// first Admin deactivates this run's Manager here instead, so no test account is left active (2.2-R6b).
test.afterAll(async () => {
  if (cleaned || !admin || admin.isClosed()) return;
  try {
    await reopenEmployees(admin);
    await expect(admin.getByRole("row").filter({ hasText: /e2e\.admin@/ })).toBeVisible();
    const left = rowIn(admin, person.email).filter({ has: admin.getByRole("button", { name: "Deactivate" }) });
    if (await left.count()) {
      await expect(async () => {
        answerPrompt(admin, "E2E: clean-up after a failed four-eyes run");
        await left.first().getByRole("button", { name: "Deactivate" }).click();
        await expect(left).toHaveCount(0, { timeout: 5_000 });
      }).toPass({ timeout: 60_000, intervals: [5_000] });
    }
  } catch (e) {
    console.warn(`CLEAN-UP INCOMPLETE: ${person.email} may still be active (${(e as Error).message})`);
  }
});
