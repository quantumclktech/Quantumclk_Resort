// The live room board and the housekeeping screens in a real browser (2.3-M5 plan §4 test 8; D-478…D-482).
// The E2E Admin keeps the room board open in one page and, in a second page, cleans a new room from the phone view and
// passes it in the inspection queue. The board must follow by itself: it is never reloaded or clicked in between.
// The room's number carries a random part, so a rerun never collides; clean-up archives it (nothing is deleted).
//
// Needs pms-service running, inspection switched on (the default, D-470) and the ADMIN role holding the room and
// housekeeping permissions on the tenant: until the roles deploy goes through (Q-217) the test is skipped with that
// reason, not worked around.
import { expect, test, type Page } from "@playwright/test";
import { ADMIN, addRooms, answerPrompt, openSignedIn, staffSignIn } from "./helpers";

const tag = Math.random().toString(36).slice(2, 6).toUpperCase();
const number = `H${tag}`;
let board: Page;
let made = false;

test("a room cleaned on the phone and passed by the supervisor turns Ready on an open board", async ({ browser }) => {
  const context = await browser.newContext();
  board = await context.newPage();
  await staffSignIn(board, "Sales Admin", ADMIN);
  const menu = board.getByRole("navigation", { name: "Modules" });
  await expect(menu).toBeVisible();
  test.skip(!(await menu.getByRole("link", { name: "Rooms", exact: true }).isVisible())
    || !(await menu.getByRole("link", { name: "Housekeeping", exact: true }).isVisible()),
  "Q-217: the ADMIN role has no room and housekeeping permissions on the tenant yet (roles deploy refused)");

  await addRooms(board, tag, [number]);
  made = true;
  await board.getByRole("tab", { name: "Board" }).click();
  await expect(board.getByText("Live", { exact: true })).toBeVisible();
  const tile = board.getByRole("button", { name: new RegExp(`^${number}\\b`) });
  await expect(tile).toContainText("Vacant dirty");   // new rooms start VACANT·DIRTY (D-468)
  // Gone after a reload: proves the board changed by itself.
  await board.evaluate(() => { (window as { e2eSamePage?: boolean }).e2eSamePage = true; });

  const phone = await context.newPage();
  await phone.setViewportSize({ width: 360, height: 740 });
  await openSignedIn(phone, "Sales Admin", ADMIN.key);
  await phone.getByRole("link", { name: "Housekeeping", exact: true }).click();
  await phone.getByRole("tab", { name: "My rooms" }).click();
  await phone.getByRole("button", { name: `Start room ${number}` }).click();
  await expect(tile).toContainText("Being cleaned", { timeout: 5_000 });   // under the 15-s poll: it came by the stream
  await phone.getByRole("button", { name: `Finish room ${number}` }).click();
  await expect(tile).toContainText("Vacant clean", { timeout: 5_000 });
  await expect(phone.getByRole("button", { name: new RegExp(`room ${number}$`) })).toHaveCount(0);

  await phone.getByRole("tab", { name: "Inspection" }).click();
  await expect(phone.getByRole("row").filter({ hasText: number })).toBeVisible();
  await phone.getByRole("button", { name: `Pass room ${number}` }).click();
  await expect(tile).toContainText("Ready", { timeout: 5_000 });
  await expect(phone.getByRole("row").filter({ hasText: number })).toHaveCount(0);
  expect(await board.evaluate(() => (window as { e2eSamePage?: boolean }).e2eSamePage)).toBe(true);
});

test.afterAll(async () => {
  if (!made) return;
  await board.getByRole("tab", { name: "Rooms" }).click();
  answerPrompt(board, "E2E clean-up");
  await board.getByRole("button", { name: `Archive ${number}` }).click();
  await expect(board.getByRole("status")).toContainText(`Room ${number} archived`);
});
