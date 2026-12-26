// Temporary access, clicked through in a real browser against the Auth0 dev tenant (2.2-R6b plan §4, §10; D-148,
// D-224, D-453…D-456). One story, in order: the E2E Admin adds a Sales Executive, who signs in without the Audit log;
// the Admin gives them audit.read for 1 hour and their next click brings the Audit log; the Admin revokes it and it
// goes; a sensitive permission (employees.manage) waits for the second E2E Admin, who approves it. Clean-up deactivates
// the test Sales Executive, also when a step failed (afterAll), which ends their grants too (D-456).
//
// Needs both E2E Admins (README "One-time setup") and the ADMIN role holding grants.manage on the tenant: until the
// slice 1 roles deploy goes through (Q-217) the give step is skipped with that reason, not worked around.
import { expect, test, type BrowserContext, type Locator, type Page } from "@playwright/test";
import {
  ADMIN, ADMIN2, answerPrompt, authEmailAndPassword, enrolAuthenticator, freshCode, latestMail, linkIn, newPerson,
  setPasswordFromInvite, staffSignIn,
} from "./helpers";

test.describe.configure({ mode: "serial" });

const person = newPerson("exec");
const name = `${person.firstName} ${person.lastName}`;
let admin: Page;
let admin2: Page;
let execCtx: BrowserContext;
let exec: Page;
let execKey = "";
let granting = false;   // false while Q-217 keeps grants.manage off the ADMIN role: the later steps are skipped too

test.beforeAll(async ({ browser }) => {
  test.skip(!ADMIN2.password || !ADMIN2.key, "E2E_ADMIN2_PASSWORD / E2E_ADMIN2_TOTP_SECRET are not in ERP_DEV/.env (D-445)");
  admin = await (await browser.newContext()).newPage();
  admin2 = await (await browser.newContext()).newPage();
  execCtx = await browser.newContext();
});

const rowIn = (within: Page | Locator, text: string) => within.getByRole("row").filter({ hasText: text });

/** A fresh sign-in keeps the Admin's OTP younger than 5 minutes, so giving or revoking needs no step-up redirect (D-191). */
async function freshAdmin(who: typeof ADMIN): Promise<Page> {
  const page = await (await admin.context().browser()!.newContext()).newPage();
  await staffSignIn(page, "Sales Admin", who);
  return page;
}

async function openStaffPage(page: Page) {
  await page.getByRole("link", { name, exact: true }).click();
  await expect(page.getByRole("heading", { name })).toBeVisible();
}

/**
 * After a grant changes, the Sales Executive's next API call is refused (permission-change marker, D-434) and the app
 * signs in again. Auth0 may let them straight back in (session kept) or ask for the password and code (session ended).
 */
async function nextClick(page: Page, link: string) {
  const refused = page.waitForResponse((r) => r.url().includes("/api/v1/") && r.status() === 401);
  await page.getByRole("link", { name: link }).click();
  expect((await refused).status()).toBe(401);
  const password = page.getByRole("textbox", { name: /password/i });
  const back = page.getByRole("button", { name: "Sign out" });
  await expect(password.or(back).first()).toBeVisible({ timeout: 30_000 });
  if (await password.isVisible()) {
    await authEmailAndPassword(page, person.email, person.password);
    await page.getByRole("textbox", { name: "Enter your one-time code" }).fill(await freshCode(execKey));
    await page.getByRole("button", { name: "Continue" }).click();
  }
  await expect(back).toBeVisible();
}

test("the Admin adds a Sales Executive, who signs in without the Audit log", async () => {
  await staffSignIn(admin, "Sales Admin", ADMIN);
  const form = admin.getByRole("form", { name: "Add employee" });
  await form.getByRole("textbox", { name: "First name" }).fill(person.firstName);
  await form.getByRole("textbox", { name: "Last name" }).fill(person.lastName);
  await form.getByRole("textbox", { name: "Email" }).fill(person.email);
  await form.getByRole("textbox", { name: "Username" }).fill(person.username);
  await form.getByRole("textbox", { name: /Mobile/ }).fill(person.mobile);
  await form.getByRole("textbox", { name: "PAN" }).fill(person.pan);
  const sentAfter = Date.now() - 5_000;
  await form.getByRole("button", { name: "Add employee" }).click();
  await expect(rowIn(admin, person.email)).toContainText(/Invited/i);

  const mail = await latestMail(person.email, sentAfter);
  exec = await setPasswordFromInvite(execCtx, linkIn(mail.text), person.password);
  await exec.goto("/erp/");
  await exec.getByRole("button", { name: /^Sales Executive/ }).click();
  await authEmailAndPassword(exec, person.email, person.password);
  execKey = await enrolAuthenticator(exec);
  await expect(exec.getByRole("button", { name: "Sign out" })).toBeVisible();
  await expect(exec.getByRole("link", { name: "Audit log" })).toHaveCount(0);
});

test("the Admin gives audit.read for 1 hour; the Sales Executive's next click brings the Audit log", async () => {
  admin = await freshAdmin(ADMIN);
  await openStaffPage(admin);
  // The Give button is offered for ACTIVE employees only; the E2E account sync marks them ACTIVE within ~15 s.
  await expect(async () => {
    await admin.getByRole("link", { name: "Memberships" }).click();
    await admin.getByRole("link", { name: "Employees" }).click();
    await openStaffPage(admin);
    await expect(admin.getByText(/^ACTIVE/)).toBeVisible({ timeout: 2_000 });
  }).toPass({ timeout: 60_000, intervals: [5_000] });
  const section = admin.getByRole("region", { name: "Temporary access" });
  await expect(section).toBeVisible();
  const give = section.getByRole("button", { name: "Give temporary access" });
  // The ADMIN role must hold grants.manage on the tenant; the slice 1 roles deploy is blocked by the plan (Q-217).
  test.skip(!(await give.isVisible()), "Q-217: the ADMIN role has no grants.manage on the tenant yet (roles deploy refused)");
  granting = true;
  await give.click();
  const dialog = admin.getByRole("dialog", { name: `Give temporary access to ${name}` });
  await dialog.getByRole("combobox", { name: "Permission" }).selectOption({ label: "View the audit log" });
  await dialog.getByRole("spinbutton", { name: "For" }).fill("1");
  await dialog.getByRole("combobox", { name: "Unit" }).selectOption("hours");
  await dialog.getByRole("textbox", { name: /Reason/ }).fill("E2E: temporary access test");
  await dialog.getByRole("button", { name: "Give access" }).click();
  await expect(admin.getByText(/Temporary access given/)).toBeVisible();
  await expect(rowIn(section, "View the audit log")).toContainText("Active");

  await nextClick(exec, "Memberships");
  await expect(exec.getByRole("link", { name: "Audit log" })).toBeVisible();
  await exec.getByRole("link", { name: "Audit log" }).click();
  await expect(exec.getByText("You don't have permission to do this.")).toHaveCount(0);   // the server allows it too
});

test("the Admin revokes it; the next click takes the Audit log away", async () => {
  test.skip(!granting, "skipped with the give step (Q-217)");
  const section = admin.getByRole("region", { name: "Temporary access" });
  answerPrompt(admin, "E2E: revoke test");
  await section.getByRole("button", { name: "Revoke View the audit log" }).click();
  await expect(admin.getByText(/Revoked:/)).toBeVisible();

  await nextClick(exec, "Memberships");
  await expect(exec.getByRole("link", { name: "Audit log" })).toHaveCount(0);
});

test("a sensitive permission waits for the second Admin, who approves it", async () => {
  test.skip(!granting, "skipped with the give step (Q-217)");
  await admin.getByRole("button", { name: "Give temporary access" }).click();
  const dialog = admin.getByRole("dialog", { name: `Give temporary access to ${name}` });
  await dialog.getByRole("combobox", { name: "Permission" }).selectOption({ label: "Manage employees — needs a second Administrator" });
  await expect(dialog.getByRole("note")).toContainText("another Administrator must approve");
  await dialog.getByRole("textbox", { name: /Reason/ }).fill("E2E: four-eyes temporary access");
  await dialog.getByRole("button", { name: "Send for approval" }).click();
  await expect(admin.getByText(`Request sent. Another Administrator must approve it before ${name} gets Manage employees.`)).toBeVisible();

  admin2 = await freshAdmin(ADMIN2);
  await admin2.getByRole("tab", { name: "Role requests" }).click();
  const requests = admin2.getByRole("region", { name: "Temporary access requests" });
  const row = rowIn(requests, person.username);
  await row.getByRole("button", { name: `Approve Manage employees for ${name}` }).click();
  await expect(admin2.getByText(`Approved: ${name} has Manage employees from their next click.`)).toBeVisible();
});

test.afterAll(async () => {
  // Clean-up (D-403), also after a failure: deactivating ends the person's grants (D-456). Also catches test Sales
  // Executives and Managers left active by earlier runs that stopped before their clean-up. Reports what is left.
  if (!admin) return;
  const page = admin;
  try {
    await page.getByRole("link", { name: "Employees" }).click();
    await expect(page.getByRole("row").filter({ hasText: /e2e\.admin@/ })).toBeVisible();   // the roster has loaded
    const leftovers = page.getByRole("row").filter({ hasText: /e2e\.(exec|mgr)\./ })
      .filter({ has: page.getByRole("button", { name: "Deactivate" }) });
    for (let n = await leftovers.count(); n > 0; n = await leftovers.count()) {
      await expect(async () => {   // the dev tenant allows only a few Management API calls a second (as staff.spec.ts)
        answerPrompt(page, "E2E: clean-up of the temporary access test");
        await leftovers.first().getByRole("button", { name: "Deactivate" }).click();
        await expect(leftovers).toHaveCount(n - 1, { timeout: 5_000 });
      }).toPass({ timeout: 60_000, intervals: [5_000] });
    }
  } catch (e) {
    console.warn(`CLEAN-UP INCOMPLETE: test accounts may still be active (${(e as Error).message})`);
  }
});
