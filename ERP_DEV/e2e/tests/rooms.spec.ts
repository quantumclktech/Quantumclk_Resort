// Room setup, clicked through in a real browser against the Auth0 dev tenant (2.3-M2 plan §4 test 10; D-463…D-465).
// The E2E Admin opens Rooms. On an empty pms_db they run the guided setup from scratch; when rooms already exist they
// use Add rooms instead. Either way they see the new rooms and archive one with a reason. Numbers carry a random part
// so a rerun never collides (numbers are unique for ever). Clean-up archives what the test made (nothing is deleted).
//
// Needs pms-service running and the ADMIN role holding rooms.read and rooms.configure on the tenant: until the roles
// deploy goes through (Q-217) the test is skipped with that reason, not worked around.
import { expect, test, type Page } from "@playwright/test";
import { ADMIN, answerPrompt, staffSignIn } from "./helpers";

test.describe.configure({ mode: "serial" });

const tag = Math.random().toString(36).slice(2, 6).toUpperCase();
const numbers = [`E${tag}1`, `E${tag}2`];
let admin: Page;
let ready = false;   // false while Q-217 keeps the room permissions off the ADMIN role: the archive step is skipped too

test.beforeAll(async ({ browser }) => {
  admin = await (await browser.newContext()).newPage();
});

test("the Admin sets up or adds rooms and sees them", async () => {
  await staffSignIn(admin, "Sales Admin", ADMIN);
  const rooms = admin.getByRole("link", { name: "Rooms", exact: true });
  await expect(admin.getByRole("button", { name: "Sign out" })).toBeVisible();
  test.skip(!(await rooms.isVisible()), "Q-217: the ADMIN role has no rooms.read on the tenant yet (roles deploy refused)");
  await rooms.click();

  const fresh = admin.getByRole("button", { name: /Start from scratch/ });
  const page = admin.getByRole("tab", { name: "Rooms" });
  await expect(fresh.or(page).first()).toBeVisible();
  if (await fresh.isVisible()) {
    await fresh.click();
    const row = admin.getByRole("group", { name: "Room type 1" });
    await row.getByLabel("Name").fill(`E2E Cottage ${tag}`);
    await row.getByLabel("Category").fill("E2E");
    await admin.getByRole("button", { name: "Next" }).click();
    await admin.getByLabel("New zone").fill(`E2E zone ${tag}`);
    await admin.getByRole("button", { name: "Add zone" }).click();
    await admin.getByRole("button", { name: "Next" }).click();
    const type = admin.getByRole("region", { name: `E2E Cottage ${tag}` });
    await type.getByRole("radio", { name: "A list" }).check();
    await type.getByLabel("Numbers").fill(numbers.join(", "));
    await type.getByRole("button", { name: "Add these rooms" }).click();
    await admin.getByRole("button", { name: "Next" }).click();
    await admin.getByRole("button", { name: "Save rooms" }).click();
    await expect(admin.getByRole("heading", { name: "Rooms are set up" })).toBeVisible();
    await admin.getByRole("button", { name: "Go to rooms" }).click();
  } else {
    await admin.getByRole("button", { name: "Add rooms" }).click();
    const dialog = admin.getByRole("dialog", { name: "Add rooms" });
    await dialog.getByRole("radio", { name: "A list" }).check();
    await dialog.getByLabel("Numbers").fill(numbers.join(", "));
    await dialog.getByRole("button", { name: "Add 2 rooms" }).click();
    await expect(admin.getByRole("status")).toContainText("2 rooms added");
  }
  for (const n of numbers) await expect(admin.getByRole("row").filter({ hasText: n })).toBeVisible();
  ready = true;
});

test("the Admin archives a room with a reason", async () => {
  test.skip(!ready, "skipped with the first step (Q-217 or a failure there)");
  answerPrompt(admin, "E2E: closing this test room");
  await admin.getByRole("button", { name: `Archive ${numbers[0]}` }).click();
  await expect(admin.getByRole("status")).toContainText(`Room ${numbers[0]} archived`);
  await expect(admin.getByRole("row").filter({ hasText: numbers[0] })).toHaveCount(0);   // archived rooms are hidden
});

test.afterAll(async () => {
  // Archive what is left of this run's rooms, also when a step failed.
  for (const n of numbers.slice(1)) {
    const archive = admin?.getByRole("button", { name: `Archive ${n}` });
    if (archive && (await archive.isVisible().catch(() => false))) {
      answerPrompt(admin, "E2E clean-up");
      await archive.click();
      await expect(admin.getByRole("status")).toContainText("archived");
    }
  }
});
