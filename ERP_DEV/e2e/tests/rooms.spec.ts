// Room setup, clicked through in a real browser against the Auth0 dev tenant (2.3-M2 plan §4 test 10; D-463…D-465).
// The E2E Admin opens Rooms. On an empty pms_db they run the guided setup from scratch; when rooms already exist they
// use Add rooms instead. Either way they see the new rooms and archive one with a reason; then (2.3-M3) they clean and
// inspect the other until it shows Ready, and see its status history; then (2.3-M4) block it out of service for today
// and release it, and it comes back dirty. Numbers carry a random part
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
    await page.click();   // the page opens on the board (2.3-M5, D-482); these steps use the list
  } else {
    await page.click();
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

test("the Admin cleans and inspects a new room until it is Ready, and sees the history", async () => {   // 2.3-M3 plan §4 test 10
  test.skip(!ready, "skipped with the first step (Q-217 or a failure there)");
  const n = numbers[1];
  const row = () => admin.getByRole("row").filter({ hasText: n });
  await expect(row()).toContainText("Vacant dirty");   // new rooms start VACANT·DIRTY (D-468)
  for (const [action, now] of [["Start cleaning", "Cleaning"], ["Mark clean", "Clean"], ["Pass inspection", "Inspected"]]) {
    await admin.getByRole("button", { name: `Change status of ${n}` }).click();
    await admin.getByRole("menu", { name: `Status of ${n}` }).getByRole("menuitem", { name: action }).click();
    await expect(admin.getByRole("status")).toContainText(`Room ${n}: ${now}`);
  }
  await expect(row()).toContainText("Ready");   // inspection on by default (D-470)
  await admin.getByRole("button", { name: `Edit ${n}` }).click();
  const history = admin.getByRole("list", { name: "Status history" });
  await expect(history).toContainText("Clean → Inspected");
  await expect(history).toContainText("Dirty → Cleaning");
  await admin.getByRole("dialog", { name: `Edit room ${n}` }).getByRole("button", { name: "Cancel" }).click();
});

test("the Admin blocks a room out of service for today and releases it", async () => {   // 2.3-M4 plan §4 test 10
  test.skip(!ready, "skipped with the first step (Q-217 or a failure there)");
  const n = numbers[1];
  const row = () => admin.getByRole("row").filter({ hasText: n });
  await admin.getByRole("button", { name: `Block ${n}` }).click();
  const form = admin.getByRole("form", { name: `Block room ${n}` });
  await form.getByRole("radio", { name: /Out of service/ }).check();   // from and to default to today
  await form.getByRole("button", { name: "Block room" }).click();
  await expect(admin.getByRole("status")).toContainText(`Room ${n} blocked`);
  await expect(row()).toContainText("Out of service until");

  await admin.getByRole("tab", { name: "Blocks" }).click();
  await expect(admin.getByRole("row").filter({ hasText: n })).toContainText("Running");
  answerPrompt(admin, "E2E: AC checked, fine");
  await admin.getByRole("button", { name: `Release block ${n}` }).click();
  await expect(admin.getByRole("status")).toContainText(`Block on ${n} released`);
  await admin.getByRole("tab", { name: "Rooms" }).click();
  await expect(row()).toContainText("Vacant dirty");   // back in service, needs cleaning (D-476)
});

test.afterAll(async () => {
  // Release any block this run left running, so the room can be archived (2.3-M4 archive guard).
  if (ready && admin) {
    await admin.getByRole("tab", { name: "Blocks" }).click().catch(() => undefined);
    for (const n of numbers) {
      const release = admin.getByRole("button", { name: `Release block ${n}` });
      if (await release.isVisible().catch(() => false)) {
        answerPrompt(admin, "E2E clean-up");
        await release.click();
        await expect(admin.getByRole("status")).toContainText("released");
      }
    }
    await admin.getByRole("tab", { name: "Rooms" }).click().catch(() => undefined);
  }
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
