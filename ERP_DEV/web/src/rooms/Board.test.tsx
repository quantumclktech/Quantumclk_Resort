// 2.3-M5 plan §4 test 7, board part (slice 3): the live room board, its drawer (D-240) and the 15-second fallback (D-479).
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { PermissionsProvider } from "../permissions";
import { ApiError } from "../api";
import { Board } from "./Board";

type Req = <T>(path: string, init?: RequestInit) => Promise<T>;
type Sent = { path: string; init?: RequestInit };

const NOW = new Date("2026-12-28T06:00:00Z");
const tile = (number: string, over = {}) => ({ id: `r-${number}`, number, roomTypeId: "t1", roomTypeCode: "WOODEN_COTTAGE",
  roomTypeName: "Wooden Cottage", zoneId: "z1", zoneName: "Cottage zone", floor: null as string | null, roomStatus: "VD",
  occupancy: "VACANT", housekeeping: "DIRTY", service: "IN_SERVICE", statusVersion: 3,
  allowedChanges: [] as { to: string; reasonRequired: boolean }[], blockedUntil: null as string | null,
  since: "2026-12-28T05:20:00Z", nextBlock: null as { kind: string; from: string; to: string } | null, ...over });

const C1 = tile("C1", { allowedChanges: [{ to: "CLEANING", reasonRequired: false }, { to: "INSPECTED", reasonRequired: true }] });
const C2 = tile("C2", { roomStatus: "OOO", service: "OUT_OF_ORDER", blockedUntil: "2026-12-29" });
const R101 = tile("101", { zoneId: "z2", zoneName: "Main building", floor: "1", roomTypeId: "t2", roomTypeName: "Premium Queen",
  roomStatus: "READY", housekeeping: "INSPECTED", nextBlock: { kind: "OOS", from: "2027-01-05", to: "2027-01-06" } });
const R201 = tile("201", { zoneId: "z2", zoneName: "Main building", floor: "2", roomTypeId: "t2", roomTypeName: "Premium Queen",
  roomStatus: "OC", occupancy: "OCCUPIED", housekeeping: "CLEAN" });

/** A stream the test writes to and ends, as the server would. */
function fakeStream() {
  let out!: ReadableStreamDefaultController<Uint8Array>;
  const response = new Response(new ReadableStream<Uint8Array>({ start: (c) => { out = c; } }), { headers: { "Content-Type": "text/event-stream" } });
  return {
    response,
    send: (name: string, data: unknown) => act(async () => {
      out.enqueue(new TextEncoder().encode(`event:${name}\ndata:${JSON.stringify(data)}\n\n`));
      await vi.advanceTimersByTimeAsync(1);
    }),
    end: () => act(async () => { out.close(); await vi.advanceTimersByTimeAsync(1); }),
  };
}

/** The API: the board as it is in `state.rooms` now, one stream per connect (none left: the connect fails). */
function server(rooms: unknown[], streams: ReturnType<typeof fakeStream>[] = [], posts: Record<string, unknown | Error> = {}, sent: Sent[] = []) {
  const state = { rooms, boards: 0, connects: 0, fail: false };
  const request = vi.fn(async (path: string, init?: RequestInit) => {
    if ((init?.method ?? "GET") !== "GET") {
      sent.push({ path, init });
      const hit = posts[path];
      if (hit === undefined) throw new Error(`unexpected ${path}`);
      if (hit instanceof Error) throw hit;
      return hit;
    }
    if (path === "/api/v1/rooms/stream") {
      const s = streams[state.connects++];
      if (!s) throw new TypeError("Failed to fetch");
      return s.response;
    }
    if (state.fail) throw new TypeError("Failed to fetch");
    if (path === "/api/v1/rooms/board") { state.boards++; return { total: state.rooms.length, counts: {}, rooms: state.rooms }; }
    if (path.endsWith("/blocks-summary")) return { last30: 1, last90: 3, upcoming: 2 };
    if (path.includes("/status-history")) return [{ id: "h1", dimension: "HOUSEKEEPING", from: "CLEAN", to: "DIRTY", derivedBefore: "VC",
      derivedAfter: "VD", source: "USER", override: false, reasonCode: null, note: "missed the bathroom", actor: "Asha", at: "2026-12-28T05:20:00Z" }];
    if (path.startsWith("/api/v1/room-blocks")) return [];
    throw new Error(`unexpected GET ${path}`);
  });
  return { state, request: request as unknown as Req };
}

const show = async (request: Req, perms = ["rooms.read"]) => {
  const view = render(<PermissionsProvider permissions={perms}><Board request={request} onChanged={() => {}} /></PermissionsProvider>);
  await tick(1);
  return view;
};
const tick = (ms: number) => act(async () => { await vi.advanceTimersByTimeAsync(ms); });
const tileOf = (number: string) => screen.getByRole("button", { name: new RegExp(`^${number}\\b`) });
const count = (label: string) => within(screen.getByRole("group", { name: "Rooms by status" })).getByRole("button", { name: new RegExp(label) });

beforeEach(() => { vi.useFakeTimers(); vi.setSystemTime(NOW); });
afterEach(() => { cleanup(); vi.useRealTimers(); vi.restoreAllMocks(); });

describe("the room board", () => {
  it("groups tiles by zone and floor, with the status in words, and counts them", async () => {
    await show(server([C1, C2, R101, R201]).request);
    expect(screen.getAllByRole("heading", { level: 3 }).map((h) => h.textContent)).toEqual(
      ["Cottage zone", "Main building · Floor 1", "Main building · Floor 2"]);
    expect(tileOf("C1").textContent).toMatch(/Vacant dirty/);
    expect(tileOf("201").textContent).toMatch(/Occupied clean/);
    expect(count("All").textContent).toMatch(/4/);
    expect(count("Vacant dirty").textContent).toMatch(/1/);
    expect(count("Vacant clean").textContent).toMatch(/0/);
  });

  it("says how long a room waits, until when it is blocked and when the next block starts", async () => {
    await show(server([C1, C2, R101, tile("C3", { housekeeping: "CLEANING" })]).request);
    expect(tileOf("C1").textContent).toMatch(/Waiting 40 min/);
    expect(tileOf("C2").textContent).toMatch(/Until 29 Dec/);
    expect(tileOf("C2").textContent).not.toMatch(/Waiting/);
    expect(tileOf("101").textContent).toMatch(/Block from 5 Jan/);
    expect(tileOf("C3").textContent).toMatch(/Being cleaned, 40 min/);
    await tick(60_000);
    expect(tileOf("C1").textContent).toMatch(/Waiting 41 min/);
  });

  it("a count filters the board; zone, floor and type narrow the counts too", async () => {
    await show(server([C1, C2, R101, R201]).request);
    fireEvent.click(count("Ready"));
    expect(count("Ready").getAttribute("aria-pressed")).toBe("true");
    expect(screen.queryByRole("button", { name: /^C1\b/ })).toBeNull();
    expect(tileOf("101")).toBeTruthy();
    fireEvent.click(count("Ready"));   // again: back to all
    expect(tileOf("C1")).toBeTruthy();
    fireEvent.change(screen.getByLabelText("Zone"), { target: { value: "z2" } });
    expect(count("All").textContent).toMatch(/2/);
    fireEvent.change(screen.getByLabelText("Floor"), { target: { value: "2" } });
    expect(count("All").textContent).toMatch(/1/);
    fireEvent.click(count("Ready"));
    expect(screen.getByText("No rooms match.")).toBeTruthy();
  });
});

describe("live updates on the board (D-479)", () => {
  it("an event changes its tile and the counts, without loading the board again", async () => {
    const s = fakeStream();
    const { state, request } = server([C1, R101], [s]);
    await show(request);
    expect(screen.getByText("Updating every 15 s")).toBeTruthy();
    await s.send("ready", { view: "board" });
    expect(screen.getByText("Live")).toBeTruthy();
    const loads = state.boards;
    await s.send("room", { ...C1, roomStatus: "VC", housekeeping: "CLEAN", statusVersion: 5 });
    expect(tileOf("C1").textContent).toMatch(/Vacant clean/);
    expect(count("Vacant clean").textContent).toMatch(/1/);
    expect(count("Vacant dirty").textContent).toMatch(/0/);
    await tick(20_000);
    expect(state.boards).toBe(loads);   // live: no polling
  });

  it("an archived room leaves the board; a new room or a bulk change loads it once", async () => {
    const s = fakeStream();
    const { state, request } = server([C1, R101], [s]);
    await show(request);
    await s.send("ready", {});
    await s.send("removed", { id: "r-C1" });
    expect(screen.queryByRole("button", { name: /^C1\b/ })).toBeNull();
    let loads = state.boards;
    state.rooms = [R101, R201];
    await s.send("room", R201);
    expect(state.boards).toBe(++loads);
    expect(tileOf("201")).toBeTruthy();
    await s.send("reload", {});
    expect(state.boards).toBe(++loads);
  });

  it("when the stream drops early it says so and polls; reconnecting loads the board once and polling stops", async () => {
    const [a, b] = [fakeStream(), fakeStream()];
    const { state, request } = server([C1], [a, b]);
    await show(request);
    await a.send("ready", {});
    await a.end();
    expect(screen.getByText("Updating every 15 s")).toBeTruthy();
    const loads = state.boards;
    await tick(14_000);
    expect(state.connects).toBe(1);   // a stream that dies young isn't hammered (e.g. the 6th tab closed it)
    await tick(1_100);
    expect(state.boards).toBe(loads + 1);   // the poll
    expect(state.connects).toBe(2);
    await b.send("ready", {});
    expect(state.boards).toBe(loads + 2);
    await tick(16_000);
    expect(state.boards).toBe(loads + 2);
  });

  it("a stream that ends after a while (the token expired) is opened again at once, and the board loads once", async () => {
    const [a, b] = [fakeStream(), fakeStream()];
    const { state, request } = server([C1], [a, b]);
    await show(request);
    await a.send("ready", {});
    for (let i = 0; i < 4; i++) { await tick(25_000); await a.send("ping", {}); }
    await a.end();
    expect(screen.getByText("Updating every 15 s")).toBeTruthy();
    const loads = state.boards;
    await tick(1_100);
    expect(state.connects).toBe(2);
    await b.send("ready", {});
    expect(screen.getByText("Live")).toBeTruthy();
    expect(state.boards).toBe(loads + 1);
  });

  it("without a stream the board loads every 15 seconds and keeps the last rooms when the network is gone", async () => {
    const { state, request } = server([C1]);
    await show(request);
    const loads = state.boards;
    state.rooms = [{ ...C1, roomStatus: "VC", housekeeping: "CLEAN" }];
    await tick(15_000);
    expect(state.boards).toBe(loads + 1);
    expect(tileOf("C1").textContent).toMatch(/Vacant clean/);
    state.fail = true;
    await tick(15_000);
    expect(screen.getByRole("alert").textContent).toMatch(/No connection/);
    expect(tileOf("C1")).toBeTruthy();
    state.fail = false;
    await tick(15_000);
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("a silent stream (no ping for a minute) counts as dropped", async () => {
    const s = fakeStream();
    await show(server([C1], [s]).request);
    await s.send("ready", {});
    expect(screen.getByText("Live")).toBeTruthy();
    await tick(61_000);
    expect(screen.getByText("Updating every 15 s")).toBeTruthy();
  });

  it("a change that arrives while the board is loading is not lost", async () => {
    const s = fakeStream();
    const { request } = server([C1], [s]);
    let release!: () => void;
    let hold = false;
    const slow = (async (path: string, init?: RequestInit) => {
      const answer = await request(path, init);
      if (path === "/api/v1/rooms/board" && hold) await new Promise<void>((r) => { release = r; });
      return answer;
    }) as unknown as Req;
    await show(slow);
    hold = true;
    await s.send("ready", {});   // starts a load that hangs with the old tile
    await s.send("room", { ...C1, roomStatus: "VC", housekeeping: "CLEAN", statusVersion: 5 });
    release();
    await tick(1);
    expect(tileOf("C1").textContent).toMatch(/Vacant clean/);
  });

  it("a load that fails while live is tried again", async () => {
    const s = fakeStream();
    const { state, request } = server([C1], [s]);
    await show(request);
    state.fail = true;
    await s.send("ready", {});
    expect(screen.getByRole("alert").textContent).toMatch(/No connection/);
    state.fail = false;
    await tick(15_000);
    expect(screen.queryByRole("alert")).toBeNull();
    expect(screen.getByText("Live")).toBeTruthy();
  });

  it("leaving the board closes the stream", async () => {
    const s = fakeStream();
    const { request } = server([C1], [s]);
    const view = await show(request);
    await s.send("ready", {});
    const init = (request as unknown as { mock: { calls: [string, RequestInit][] } }).mock.calls.find(([p]) => p.endsWith("/stream"))![1];
    view.unmount();
    expect(init.signal!.aborted).toBe(true);
  });
});

describe("the room drawer", () => {
  const open = async (number: string) => { fireEvent.click(tileOf(number)); await tick(1); return screen.getByRole("dialog", { name: `Room ${number}` }); };

  it("shows the state in words, the history and how often the room was blocked", async () => {
    await show(server([C1]).request);
    const d = await open("C1");
    expect(d.textContent).toMatch(/Vacant dirty/);
    expect(d.textContent).toMatch(/missed the bathroom/);
    expect(d.textContent).toMatch(/1 in the last 30 days, 3 in the last 90, 2 planned/);
    expect(within(d).queryByRole("button", { name: "Block room" })).toBeNull();   // no rooms.block
  });

  it("offers only the server's allowed changes and sends the version it saw", async () => {
    const sent: Sent[] = [];
    const { state, request } = server([C1], [], { "/api/v1/rooms/r-C1/status": {} }, sent);
    await show(request);
    const d = await open("C1");
    expect(within(within(d).getByRole("group", { name: "Change status" })).getAllByRole("button").map((b) => b.textContent))
      .toEqual(["Start cleaning", "Pass inspection"]);
    state.rooms = [{ ...C1, housekeeping: "CLEANING", statusVersion: 4, allowedChanges: [{ to: "CLEAN", reasonRequired: false }] }];
    fireEvent.click(within(d).getByRole("button", { name: "Start cleaning" }));
    await tick(1);
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({ dimension: "HOUSEKEEPING", to: "CLEANING", expectedVersion: 3 });
    expect(within(d).getByRole("status").textContent).toMatch(/Room C1: Cleaning/);
    expect(within(d).getByRole("button", { name: "Mark clean" })).toBeTruthy();   // the drawer follows the board
  });

  it("asks for a reason when one is needed, and sends nothing if cancelled", async () => {
    vi.spyOn(window, "prompt").mockReturnValueOnce(null).mockReturnValueOnce("checked by GM");
    const sent: Sent[] = [];
    await show(server([C1], [], { "/api/v1/rooms/r-C1/status": {} }, sent).request);
    const d = await open("C1");
    fireEvent.click(within(d).getByRole("button", { name: "Pass inspection" }));
    await tick(1);
    expect(sent).toHaveLength(0);
    fireEvent.click(within(d).getByRole("button", { name: "Pass inspection" }));
    await tick(1);
    expect(JSON.parse(String(sent[0].init?.body))).toMatchObject({ to: "INSPECTED", note: "checked by GM" });
  });

  it("a stale tap says who changed the room, inside the drawer, and loads the board", async () => {
    const { state, request } = server([C1], [], { "/api/v1/rooms/r-C1/status": new ApiError(409, {
      code: "STALE", message: "Room C1 was changed by Ravi. Check again." }) });
    await show(request);
    const d = await open("C1");
    const loads = state.boards;
    fireEvent.click(within(d).getByRole("button", { name: "Start cleaning" }));
    await tick(1);
    expect(within(d).getByRole("alert").textContent).toMatch(/changed by Ravi/);
    expect(state.boards).toBe(loads + 1);
  });

  it("with rooms.block the drawer opens the Block form", async () => {
    await show(server([C1]).request, ["rooms.read", "rooms.block"]);
    fireEvent.click(within(await open("C1")).getByRole("button", { name: "Block room" }));
    expect(screen.getByRole("form", { name: "Block room C1" })).toBeTruthy();
  });

  it("closes when the room is archived meanwhile", async () => {
    const s = fakeStream();
    await show(server([C1, R101], [s]).request);
    await s.send("ready", {});
    await open("C1");
    await s.send("removed", { id: "r-C1" });
    expect(screen.queryByRole("dialog")).toBeNull();
  });
});
