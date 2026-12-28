// 2.3-M5 plan §4 test 7, housekeeping part (slice 4): the housekeeper's phone view (D-480) and the inspection queue.
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { ApiError } from "../api";
import { PermissionsProvider } from "../permissions";
import { fakeStream } from "../rooms/fakeStream";
import { Housekeeping } from "./Housekeeping";

type Req = <T>(path: string, init?: RequestInit) => Promise<T>;

const phone = (number: string, over = {}) => ({ id: `r-${number}`, number, roomTypeName: "Wooden Cottage", zoneName: "Cottage zone",
  floor: null as string | null, housekeeping: "DIRTY", occupied: false, statusVersion: 3, listed: true, ...over });
const queued = (number: string, over = {}) => ({ id: `r-${number}`, number, roomTypeName: "Wooden Cottage", zoneName: "Cottage zone",
  floor: "1" as string | null, since: "2026-12-28T05:20:00Z", cleanedBy: "Lata K" as string | null, statusVersion: 7, ...over });
/** The same room as the stream sends it to someone with rooms.read. */
const tile = (number: string, over = {}) => ({ id: `r-${number}`, number, roomTypeId: "t1", roomTypeName: "Wooden Cottage", zoneId: "z1",
  zoneName: "Cottage zone", floor: null, roomStatus: "VD", occupancy: "VACANT", housekeeping: "DIRTY", service: "IN_SERVICE",
  statusVersion: 4, allowedChanges: [], blockedUntil: null, since: "2026-12-28T05:55:00Z", nextBlock: null, ...over });

const KEEPER = ["housekeeping.tasks_read_own", "housekeeping.tasks_complete"];
const SUPERVISOR = ["rooms.read", "housekeeping.tasks_complete", "housekeeping.inspect"];

function server({ rooms = [] as unknown[], queue = [] as unknown[], inspectionRequired = true, streams = [] as ReturnType<typeof fakeStream>[] } = {}) {
  const state = { rooms, queue, inspectionRequired, loads: 0, fail: false, answer: null as Error | null, posts: [] as { path: string; body: unknown }[] };
  let connects = 0;
  const request = vi.fn(async (path: string, init?: RequestInit) => {
    if (init?.method === "POST") {
      if (state.answer) throw state.answer;
      state.posts.push({ path, body: JSON.parse(String(init.body)) });
      return {};
    }
    if (path === "/api/v1/rooms/stream") {
      const s = streams[connects++];
      if (!s) throw new TypeError("Failed to fetch");
      return s.response;
    }
    if (state.fail) throw new TypeError("Failed to fetch");
    state.loads++;
    if (path === "/api/v1/housekeeping/rooms") return state.rooms;
    if (path === "/api/v1/housekeeping/inspection-queue") return { inspectionRequired: state.inspectionRequired, rooms: state.queue };
    throw new Error(`unexpected GET ${path}`);
  });
  return { state, request: request as unknown as Req };
}

const tick = (ms: number) => act(async () => { await vi.advanceTimersByTimeAsync(ms); });
const show = async (request: Req, perms: string[]) => {
  render(<PermissionsProvider permissions={perms}><Housekeeping request={request} /></PermissionsProvider>);
  await tick(1);
};
const button = (name: string) => screen.getByRole("button", { name }) as HTMLButtonElement;
const numbers = () => screen.queryAllByRole("listitem").map((li) => within(li).getByRole("heading").textContent);
const queueRows = () => screen.queryAllByRole("row").slice(1).map((r) => within(r).getAllByRole("cell")[0].textContent);

beforeEach(() => { vi.useFakeTimers(); vi.setSystemTime(new Date("2026-12-28T06:00:00Z")); });
afterEach(() => { cleanup(); vi.useRealTimers(); vi.restoreAllMocks(); });

describe("My rooms, the housekeeper's phone view", () => {
  it("lists the rooms to clean in the server's order, with Finish or Start, and whether a guest is staying", async () => {
    await show(server({ rooms: [phone("C2", { housekeeping: "CLEANING" }), phone("101", { occupied: true, floor: "1" })] }).request, KEEPER);
    expect(numbers()).toEqual(["C2", "101"]);
    const [c2, r101] = screen.getAllByRole("listitem");
    expect(c2.textContent).toMatch(/Cleaning/);
    expect(c2.textContent).toMatch(/Vacant/);
    expect(r101.textContent).toMatch(/Dirty.*Occupied|Occupied.*Dirty/);
    expect(r101.textContent).toMatch(/Floor 1/);
    expect(button("Finish room C2")).toBeTruthy();
    expect(button("Start room 101")).toBeTruthy();
    expect(screen.getByText(/Every room that needs cleaning/)).toBeTruthy();   // until 2.4 assigns tasks (D-480)
  });

  it("Start and Finish send the version seen, and the list loads again", async () => {
    const { state, request } = server({ rooms: [phone("C1")] });
    await show(request, KEEPER);
    state.rooms = [phone("C1", { housekeeping: "CLEANING", statusVersion: 4 })];
    fireEvent.click(button("Start room C1"));
    await tick(1);
    expect(state.posts[0]).toEqual({ path: "/api/v1/rooms/r-C1/status", body: { dimension: "HOUSEKEEPING", to: "CLEANING", expectedVersion: 3 } });
    expect(screen.getByRole("status").textContent).toMatch(/Room C1: Cleaning/);
    await tick(5_000);
    expect(screen.queryByRole("status")).toBeNull();   // out of the way again
    state.rooms = [];
    fireEvent.click(button("Finish room C1"));
    await tick(1);
    expect(state.posts[1].body).toEqual({ dimension: "HOUSEKEEPING", to: "CLEAN", expectedVersion: 4 });
    expect(screen.getByText("No rooms need cleaning.")).toBeTruthy();
  });

  it("a double tap on Start doesn't also press the Finish that takes its place", async () => {
    const { state, request } = server({ rooms: [phone("C1")] });
    await show(request, KEEPER);
    state.rooms = [phone("C1", { housekeeping: "CLEANING", statusVersion: 4 })];
    fireEvent.click(button("Start room C1"));
    await tick(200);
    expect(button("Finish room C1").disabled).toBe(true);
    fireEvent.click(button("Finish room C1"));
    await tick(1_000);
    expect(state.posts).toHaveLength(1);
    expect(button("Finish room C1").disabled).toBe(false);
  });

  it("a stale tap says who changed the room and loads the list", async () => {
    const { state, request } = server({ rooms: [phone("104")] });
    await show(request, KEEPER);
    state.answer = new ApiError(409, { code: "STALE", message: "Room 104 was changed by Ravi. Check again." });
    const loads = state.loads;
    fireEvent.click(button("Start room 104"));
    await tick(1);
    expect(screen.getByRole("alert").textContent).toMatch(/changed by Ravi/);
    expect(state.loads).toBe(loads + 1);
  });

  it("without a connection a tap says to try again, in plain words", async () => {
    const { state, request } = server({ rooms: [phone("C1")] });
    await show(request, KEEPER);
    state.answer = new TypeError("Failed to fetch");
    fireEvent.click(button("Start room C1"));
    await tick(1);
    expect(screen.getByRole("alert").textContent).toBe("No connection, try again.");
    expect(button("Start room C1")).toBeTruthy();
  });

  it("follows the stream: a cleaned room leaves, a changed one updates, a new dirty one is loaded", async () => {
    const s = fakeStream();
    const { state, request } = server({ rooms: [phone("C1"), phone("C2")], streams: [s] });
    await show(request, KEEPER);
    await s.send("ready", { view: "phone" });
    expect(screen.getByText("Live")).toBeTruthy();
    const loads = state.loads;
    await s.send("room", phone("C1", { housekeeping: "CLEAN", listed: false, statusVersion: 5 }));
    expect(numbers()).toEqual(["C2"]);
    await s.send("room", phone("C2", { occupied: true, statusVersion: 4 }));
    expect(screen.getByRole("listitem").textContent).toMatch(/Occupied/);
    await s.send("room", phone("C9", { housekeeping: "CLEAN", listed: false }));   // never on the list
    expect(state.loads).toBe(loads);
    state.rooms = [phone("C2"), phone("C3")];
    await s.send("room", phone("C3"));
    expect(state.loads).toBe(loads + 1);
    expect(numbers()).toEqual(["C2", "C3"]);
    await s.send("removed", { id: "r-C3" });
    expect(numbers()).toEqual(["C2"]);
  });

  it("understands the board's tiles, which someone with rooms.read gets on the same stream", async () => {
    const s = fakeStream();
    const { state, request } = server({ rooms: [phone("C1"), phone("C2"), phone("C3")], streams: [s] });
    await show(request, ["rooms.read", "housekeeping.tasks_complete"]);
    await s.send("ready", { view: "board" });
    const loads = state.loads;
    await s.send("room", tile("C1", { occupancy: "OCCUPIED" }));
    expect(screen.getAllByRole("listitem")[0].textContent).toMatch(/Occupied/);
    await s.send("room", tile("C2", { housekeeping: "CLEAN" }));
    await s.send("room", tile("C3", { service: "OUT_OF_ORDER" }));   // blocked: nothing to clean now
    expect(numbers()).toEqual(["C1"]);
    expect(state.loads).toBe(loads);
  });

  it("someone who may only look gets no buttons", async () => {
    await show(server({ rooms: [phone("C1")] }).request, ["housekeeping.tasks_read_own"]);
    expect(numbers()).toEqual(["C1"]);
    expect(screen.queryByRole("button")).toBeNull();
  });
});

describe("the inspection queue", () => {
  it("shows a supervisor the waiting rooms in the server's order, how long, and who cleaned", async () => {
    await show(server({ queue: [queued("C1"), queued("C2", { cleanedBy: null, since: "2026-12-28T05:50:00Z" })] }).request, SUPERVISOR);
    expect(screen.getAllByRole("tab").map((t) => t.textContent)).toEqual(["Inspection", "My rooms"]);
    expect(queueRows()).toEqual(["C1", "C2"]);
    const [, c1, c2] = screen.getAllByRole("row");
    expect(c1.textContent).toMatch(/40 min/);
    expect(c1.textContent).toMatch(/Lata K/);
    expect(c2.textContent).toMatch(/10 min/);
  });

  it("Pass sends INSPECTED at once; a double tap can't pass the next room", async () => {
    const { state, request } = server({ queue: [queued("C1"), queued("C2")] });
    await show(request, SUPERVISOR);
    state.queue = [queued("C2")];
    fireEvent.click(button("Pass room C1"));
    await tick(200);
    expect(state.posts).toEqual([{ path: "/api/v1/rooms/r-C1/status", body: { dimension: "HOUSEKEEPING", to: "INSPECTED", expectedVersion: 7 } }]);
    expect(queueRows()).toEqual(["C2"]);
    fireEvent.click(button("Pass room C2"));
    await tick(1);
    expect(state.posts).toHaveLength(1);
  });

  it("Fail asks what is wrong and sends the reason; cancelling sends nothing", async () => {
    const ask = vi.spyOn(window, "prompt").mockReturnValueOnce(null).mockReturnValueOnce("  towels missing ");
    const { state, request } = server({ queue: [queued("C1")] });
    await show(request, SUPERVISOR);
    fireEvent.click(button("Fail room C1"));
    await tick(1);
    expect(state.posts).toHaveLength(0);
    fireEvent.click(button("Fail room C1"));   // cancelling doesn't lock the buttons
    await tick(1);
    expect(ask.mock.calls[0][0]).toMatch(/What is wrong in room C1/);
    expect(state.posts[0].body).toEqual({ dimension: "HOUSEKEEPING", to: "DIRTY", expectedVersion: 7, note: "towels missing" });
  });

  it("follows the stream: a freshly cleaned room is loaded, one that is no longer waiting leaves", async () => {
    const s = fakeStream();
    const { state, request } = server({ queue: [queued("C1")], streams: [s] });
    await show(request, SUPERVISOR);
    await s.send("ready", { view: "board" });
    const loads = state.loads;
    await s.send("room", tile("C5"));   // dirty: not for this list
    expect(state.loads).toBe(loads);
    state.queue = [queued("C1"), queued("C5")];
    await s.send("room", tile("C5", { housekeeping: "CLEAN" }));
    expect(state.loads).toBe(loads + 1);
    expect(queueRows()).toEqual(["C1", "C5"]);
    await s.send("room", tile("C1", { housekeeping: "CLEAN", occupancy: "OCCUPIED" }));
    expect(queueRows()).toEqual(["C5"]);
  });

  it("says when nothing waits, and when inspection is switched off", async () => {
    await show(server().request, SUPERVISOR);
    expect(screen.getByText("No rooms waiting.")).toBeTruthy();
    cleanup();
    await show(server({ inspectionRequired: false }).request, SUPERVISOR);
    expect(screen.getByText("Inspection is switched off: clean rooms are Ready at once.")).toBeTruthy();
  });

  it("a housekeeper has no Inspection tab", async () => {
    await show(server({ rooms: [phone("C1")] }).request, KEEPER);
    expect(screen.queryByRole("tab")).toBeNull();
    expect(screen.queryByText("Inspection")).toBeNull();
  });
});
