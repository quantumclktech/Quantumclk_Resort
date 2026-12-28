// 2.3-M2 plan §4 test 9: the guided room setup (D-463) and the Rooms page (§3.3).
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { PermissionsProvider } from "../permissions";
import { ApiError } from "../api";
import { Rooms } from "./Rooms";
import { DRAFT_KEY } from "./RoomSetup";

afterEach(() => { cleanup(); vi.restoreAllMocks(); localStorage.clear(); });

type Req = <T>(path: string, init?: RequestInit) => Promise<T>;
type Sent = { path: string; init?: RequestInit };

const EMPTY = { empty: true, rooms: 0, types: [] };
const ADMIN = ["rooms.read", "rooms.configure"];
const BOARD = { total: 0, counts: {}, rooms: [] };

function api(gets: Record<string, unknown>, posts: Record<string, unknown | Error> = {}, sent: Sent[] = []): Req {
  return vi.fn(async (path: string, init?: RequestInit) => {
    const method = init?.method ?? "GET";
    const table = method === "GET" ? gets : posts;
    if (method !== "GET") sent.push({ path, init });
    const hit = Object.entries(table).sort((a, b) => b[0].length - a[0].length).find(([p]) => path.startsWith(p));
    if (!hit) throw new Error(`unexpected ${method} ${path}`);
    if (hit[1] instanceof Error) throw hit[1];
    return hit[1];
  }) as unknown as Req;
}

function show(req: Req, perms = ADMIN) {
  return render(<PermissionsProvider permissions={perms}><Rooms request={req} /></PermissionsProvider>);
}

/** The Rooms page opens on the board (2.3-M5, D-482); these tests are about the list tab. */
async function showList(req: Req, perms = ADMIN) {
  show(req, perms);
  fireEvent.click(await screen.findByRole("tab", { name: "Rooms" }));
}

const next = () => fireEvent.click(screen.getByRole("button", { name: "Next" }));
const field = (scope: HTMLElement, label: string) => within(scope).getByLabelText(label) as HTMLInputElement;

/** A from-scratch draft: one type, one zone, ready for step 3. */
async function scratchToRooms() {
  fireEvent.click(await screen.findByRole("button", { name: /Start from scratch/ }));
  const row = screen.getByRole("group", { name: "Room type 1" });
  fireEvent.change(field(row, "Name"), { target: { value: "Wooden Cottage" } });
  fireEvent.change(field(row, "Category"), { target: { value: "Cottage" } });
  fireEvent.change(field(row, "Rooms planned"), { target: { value: "3" } });
  next();
  fireEvent.change(screen.getByLabelText("New zone"), { target: { value: "Cottage zone" } });
  fireEvent.click(screen.getByRole("button", { name: "Add zone" }));
  next();
}

describe("the guided room setup", () => {
  it("an admin with no rooms is offered the Golden Hills mix or a fresh start", async () => {
    show(api({ "/api/v1/rooms/setup-status": EMPTY }));
    expect(await screen.findByRole("heading", { name: /No rooms yet/ })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: /Golden Hills room mix/ }));
    for (const name of ["Premium Queen", "Premium Twin", "Suite", "Wooden Cottage", "Private Pool Cottage"]) {
      expect(screen.getAllByDisplayValue(name).length).toBeGreaterThan(0);   // "Suite" is also a category
    }
    expect(screen.getByText(/to be confirmed/i)).toBeTruthy();
    expect(screen.getByRole("listitem", { current: "step" }).textContent).toMatch(/Room types/);
  });

  it("someone who can only look is told an administrator sets rooms up", async () => {
    show(api({ "/api/v1/rooms/setup-status": EMPTY }), ["rooms.read"]);
    expect(await screen.findByText(/No rooms are set up yet/)).toBeTruthy();
    expect(screen.queryByRole("button", { name: /Start from scratch/ })).toBeNull();
  });

  it("shows a problem next to the field and holds Next until it is fixed", async () => {
    show(api({ "/api/v1/rooms/setup-status": EMPTY }));
    fireEvent.click(await screen.findByRole("button", { name: /Start from scratch/ }));
    const row = screen.getByRole("group", { name: "Room type 1" });
    fireEvent.change(field(row, "Name"), { target: { value: "Suite" } });
    fireEvent.change(field(row, "Category"), { target: { value: "Suite" } });
    fireEvent.change(field(row, "Guests included"), { target: { value: "3" } });
    fireEvent.change(field(row, "Max guests"), { target: { value: "2" } });
    expect(within(row).getByText(/at least the guests included/i)).toBeTruthy();
    expect((screen.getByRole("button", { name: "Next" }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.change(field(row, "Max guests"), { target: { value: "3" } });
    expect((screen.getByRole("button", { name: "Next" }) as HTMLButtonElement).disabled).toBe(false);
  });

  it("previews a range as tiles, counts against the plan and marks numbers used twice", async () => {
    show(api({ "/api/v1/rooms/setup-status": EMPTY }));
    await scratchToRooms();
    const type = screen.getByRole("region", { name: "Wooden Cottage" });
    fireEvent.change(field(type, "From"), { target: { value: "C1" } });
    expect(within(type).getByText(/digits/i)).toBeTruthy();
    fireEvent.click(within(type).getByRole("radio", { name: "A count" }));
    fireEvent.change(field(type, "First number"), { target: { value: "C1" } });
    fireEvent.change(field(type, "How many"), { target: { value: "3" } });
    expect(within(type).getAllByRole("listitem").map((t) => t.textContent)).toEqual(["C1", "C2", "C3"]);
    fireEvent.click(within(type).getByRole("button", { name: "Add these rooms" }));
    expect(within(type).getByText("3 of 3 rooms")).toBeTruthy();

    fireEvent.click(within(type).getByRole("radio", { name: "A list" }));
    fireEvent.change(field(type, "Numbers"), { target: { value: "c2, C4" } });
    const tile = within(type).getByTitle(/already in this setup/i);
    expect(tile.textContent).toBe("c2");
    expect((within(type).getByRole("button", { name: "Add these rooms" }) as HTMLButtonElement).disabled).toBe(true);
  });

  it("keeps the draft in the browser and offers to resume it", async () => {
    const first = show(api({ "/api/v1/rooms/setup-status": EMPTY }));
    await scratchToRooms();
    first.unmount();
    expect(localStorage.getItem(DRAFT_KEY)).toContain("Wooden Cottage");
    show(api({ "/api/v1/rooms/setup-status": EMPTY }));
    fireEvent.click(await screen.findByRole("button", { name: /Resume setup/ }));
    expect(screen.getByRole("region", { name: "Wooden Cottage" })).toBeTruthy();
  });

  it("saves everything in one request with an Idempotency-Key and says what was set up", async () => {
    const sent: Sent[] = [];
    show(api({ "/api/v1/rooms/setup-status": EMPTY },
      { "/api/v1/rooms/setup": { categories: 1, types: 1, zones: 1, features: 0, rooms: 3 } }, sent));
    await scratchToRooms();
    const type = screen.getByRole("region", { name: "Wooden Cottage" });
    fireEvent.change(field(type, "From"), { target: { value: "1" } });
    fireEvent.change(field(type, "To"), { target: { value: "3" } });
    fireEvent.change(field(type, "Prefix"), { target: { value: "C" } });
    fireEvent.click(within(type).getByRole("button", { name: "Add these rooms" }));
    next();
    expect(screen.getByText(/3 rooms in 1 room type/)).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Save rooms" }));
    expect(await screen.findByRole("heading", { name: "Rooms are set up" })).toBeTruthy();

    expect(sent).toHaveLength(1);
    expect(new Headers(sent[0].init?.headers).get("Idempotency-Key")).toMatch(/^[0-9a-f-]{36}$/);
    const body = JSON.parse(String(sent[0].init?.body));
    expect(body.categories).toEqual([{ ref: "c1", name: "Cottage" }]);
    expect(body.types[0]).toMatchObject({ ref: "t1", name: "Wooden Cottage", categoryRef: "c1", plannedRooms: 3 });
    expect(body.rooms.map((r: { number: string }) => r.number)).toEqual(["C1", "C2", "C3"]);
    expect(body.rooms[0]).toMatchObject({ typeRef: "t1", zoneRef: "z1" });
    expect(localStorage.getItem(DRAFT_KEY)).toBeNull();
  });

  it("a refusal from the server opens the step it is about", async () => {
    show(api({ "/api/v1/rooms/setup-status": EMPTY }, { "/api/v1/rooms/setup": new ApiError(409, {
      code: "DUPLICATE_NUMBER", message: "Some room numbers are already used.", fields: { C1: "DUPLICATE_IN_BATCH" } }) }));
    await scratchToRooms();
    const type = screen.getByRole("region", { name: "Wooden Cottage" });
    fireEvent.click(within(type).getByRole("radio", { name: "A list" }));
    fireEvent.change(field(type, "Numbers"), { target: { value: "C1" } });
    fireEvent.click(within(type).getByRole("button", { name: "Add these rooms" }));
    next();
    fireEvent.click(screen.getByRole("button", { name: "Save rooms" }));
    expect((await screen.findByRole("alert")).textContent).toMatch(/C1/);
    expect(screen.getByRole("listitem", { current: "step" }).textContent).toMatch(/Rooms/);
  });
});

describe("the Rooms page", () => {
  const TYPES = [{ id: "t1", code: "WOODEN_COTTAGE", name: "Wooden Cottage", categoryId: "c1", categoryName: "Cottage", bedConfig: null,
    baseOccupancy: 2, maxAdults: 2, maxChildren: 1, maxOccupancy: 3, extraBedAllowed: true, plannedRooms: 12, activeRooms: 2, sort: 0,
    status: "ACTIVE", version: 0 }];
  const ZONES = [{ id: "z1", code: "COTTAGE_ZONE", name: "Cottage zone", sort: 0, status: "ACTIVE", version: 0 }];
  const room = (number: string, over = {}) => ({ id: `r-${number}`, number, roomTypeId: "t1", roomTypeCode: "WOODEN_COTTAGE",
    roomTypeName: "Wooden Cottage", zoneId: "z1", zoneName: "Cottage zone", floor: "G", features: [], accessible: false, notes: null,
    status: "ACTIVE", version: 0, occupancy: "VACANT", housekeeping: "DIRTY", service: "IN_SERVICE", roomStatus: "VD", statusVersion: 0,
    allowedChanges: [] as { to: string; reasonRequired: boolean }[], ...over });
  const gets = {
    "/api/v1/rooms/setup-status": { empty: false, rooms: 2, types: [] }, "/api/v1/rooms/board": BOARD, "/api/v1/rooms": [room("C1"), room("C2")],
    "/api/v1/room-types": TYPES, "/api/v1/room-zones": ZONES, "/api/v1/room-features": [], "/api/v1/room-categories": [],
  };

  it("lists rooms with tabs for the lists they are built from", async () => {
    await showList(api(gets));
    expect(await screen.findByRole("row", { name: /C1.*Wooden Cottage.*Cottage zone/ })).toBeTruthy();
    for (const tab of ["Board", "Rooms", "Room types", "Zones & features", "Categories"]) expect(screen.getByRole("tab", { name: tab })).toBeTruthy();
    fireEvent.click(screen.getByRole("tab", { name: "Room types" }));
    expect(await screen.findByRole("row", { name: /Wooden Cottage.*2 of 12/ })).toBeTruthy();
  });

  it("archiving asks for a reason and shows why the server refused", async () => {
    vi.spyOn(window, "prompt").mockReturnValue("closing for repairs");
    const sent: Sent[] = [];
    await showList(api(gets, { "/api/v1/rooms/r-C1/archive": new ApiError(409, { code: "IN_USE", message: "Room has a future stay" }) }, sent));
    fireEvent.click(await screen.findByRole("button", { name: "Archive C1" }));
    expect((await screen.findByRole("alert")).textContent).toMatch(/future stay/);
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({ reason: "closing for repairs" });
  });

  it("without rooms.configure there are no buttons that change anything", async () => {
    await showList(api(gets), ["rooms.read"]);
    await screen.findByRole("row", { name: /C1/ });
    expect(screen.queryByRole("button", { name: /Archive|Edit|Add rooms/ })).toBeNull();
  });
});

// 2.3-M3 plan §4 test 9 (slice 2): the status column, filter, status menu and history (§3.7; D-467…D-471).
describe("room status on the Rooms page", () => {
  const TYPES = [{ id: "t1", code: "WOODEN_COTTAGE", name: "Wooden Cottage", categoryId: "c1", categoryName: "Cottage", bedConfig: null,
    baseOccupancy: 2, maxAdults: 2, maxChildren: 1, maxOccupancy: 3, extraBedAllowed: true, plannedRooms: 12, activeRooms: 2, sort: 0,
    status: "ACTIVE", version: 0 }];
  const room = (number: string, over = {}) => ({ id: `r-${number}`, number, roomTypeId: "t1", roomTypeCode: "WOODEN_COTTAGE",
    roomTypeName: "Wooden Cottage", zoneId: "z1", zoneName: "Cottage zone", floor: "G", features: [], accessible: false, notes: null,
    status: "ACTIVE", version: 0, occupancy: "VACANT", housekeeping: "DIRTY", service: "IN_SERVICE", roomStatus: "VD", statusVersion: 3,
    allowedChanges: [] as { to: string; reasonRequired: boolean }[], ...over });
  const C1 = room("C1", { allowedChanges: [{ to: "CLEANING", reasonRequired: false }, { to: "INSPECTED", reasonRequired: true }] });
  const C2 = room("C2", { housekeeping: "INSPECTED", roomStatus: "READY" });
  const gets = (rooms = [C1, C2]) => ({
    "/api/v1/rooms/setup-status": { empty: false, rooms: 2, types: [] }, "/api/v1/rooms/board": BOARD, "/api/v1/rooms": rooms,
    "/api/v1/room-types": TYPES, "/api/v1/room-zones": [], "/api/v1/room-features": [], "/api/v1/room-categories": [],
    "/api/v1/rooms/r-C1/status-history": [
      { id: "h1", dimension: "HOUSEKEEPING", from: "CLEAN", to: "DIRTY", derivedBefore: "VC", derivedAfter: "VD", source: "USER",
        override: false, reasonCode: null, note: "missed the bathroom", actor: "Asha (supervisor)", at: "2026-12-26T10:00:00Z" },
    ],
  });
  const HK = ["rooms.read", "housekeeping.tasks_complete"];

  it("shows each room's status in words and filters by it", async () => {
    await showList(api(gets()), ["rooms.read"]);
    expect(await screen.findByRole("row", { name: /C1.*Vacant dirty/ })).toBeTruthy();
    expect(screen.getByRole("row", { name: /C2.*Ready/ })).toBeTruthy();
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "READY" } });
    expect(screen.queryByRole("row", { name: /C1/ })).toBeNull();
    expect(screen.getByRole("row", { name: /C2/ })).toBeTruthy();
  });

  it("the status menu offers only the changes the server allows and sends the version it saw", async () => {
    const sent: Sent[] = [];
    await showList(api(gets(), { "/api/v1/rooms/r-C1/status": C1 }, sent), HK);
    fireEvent.click(await screen.findByRole("button", { name: "Change status of C1" }));
    const menu = screen.getByRole("menu", { name: "Status of C1" });
    expect(within(menu).getAllByRole("menuitem").map((b) => b.textContent)).toEqual(["Start cleaning", "Pass inspection"]);
    fireEvent.click(within(menu).getByRole("menuitem", { name: "Start cleaning" }));
    expect(await screen.findByRole("status")).toBeTruthy();
    expect(sent[0].path).toBe("/api/v1/rooms/r-C1/status");
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({ dimension: "HOUSEKEEPING", to: "CLEANING", expectedVersion: 3 });
    expect(screen.queryByRole("button", { name: "Change status of C2" })).toBeNull();   // nothing allowed on C2
  });

  it("asks for a reason when the change needs one, and sends nothing if cancelled", async () => {
    const prompt = vi.spyOn(window, "prompt").mockReturnValueOnce(null).mockReturnValueOnce("checked by GM");
    const sent: Sent[] = [];
    await showList(api(gets(), { "/api/v1/rooms/r-C1/status": C1 }, sent), HK);
    fireEvent.click(await screen.findByRole("button", { name: "Change status of C1" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Pass inspection" }));
    expect(sent).toHaveLength(0);
    fireEvent.click(screen.getByRole("button", { name: "Change status of C1" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Pass inspection" }));
    await screen.findByRole("status");
    expect(prompt).toHaveBeenCalledTimes(2);
    expect(JSON.parse(String(sent[0].init?.body))).toMatchObject({ to: "INSPECTED", note: "checked by GM" });
  });

  it("a stale tap says who changed the room and reloads the list", async () => {
    const req = api(gets(), { "/api/v1/rooms/r-C1/status": new ApiError(409, {
      code: "STALE", message: "Room C1 was changed by Ravi (housekeeping). Check again." }) });
    await showList(req, HK);
    const listLoads = () => (req as unknown as { mock: { calls: [string][] } }).mock.calls.filter(([p]) => p === "/api/v1/rooms").length;
    fireEvent.click(await screen.findByRole("button", { name: "Change status of C1" }));
    const before = listLoads();
    fireEvent.click(screen.getByRole("menuitem", { name: "Start cleaning" }));
    expect((await screen.findByRole("alert")).textContent).toMatch(/changed by Ravi.*Check again/);
    expect(listLoads()).toBe(before + 1);
  });

  it("the edit drawer shows the room's recent status changes", async () => {
    await showList(api(gets()));
    fireEvent.click(await screen.findByRole("button", { name: "Edit C1" }));
    const history = await screen.findByRole("list", { name: "Status history" });
    expect(history.textContent).toMatch(/Clean → Dirty/);
    expect(history.textContent).toMatch(/missed the bathroom/);
    expect(history.textContent).toMatch(/Asha \(supervisor\)/);
  });
});


// 2.3-M4 plan §3.8, §4 test 9 (slice 2): blocking a room, the Blocks tab, "until" in the status column, blocks in the drawer.
describe("room blocks on the Rooms page", () => {
  const TYPES = [{ id: "t1", code: "WOODEN_COTTAGE", name: "Wooden Cottage", categoryId: "c1", categoryName: "Cottage", bedConfig: null,
    baseOccupancy: 2, maxAdults: 2, maxChildren: 1, maxOccupancy: 3, extraBedAllowed: true, plannedRooms: 12, activeRooms: 2, sort: 0,
    status: "ACTIVE", version: 0 }];
  const room = (number: string, over = {}) => ({ id: `r-${number}`, number, roomTypeId: "t1", roomTypeCode: "WOODEN_COTTAGE",
    roomTypeName: "Wooden Cottage", zoneId: "z1", zoneName: "Cottage zone", floor: "G", features: [], accessible: false, notes: null,
    status: "ACTIVE", version: 0, occupancy: "VACANT", housekeeping: "DIRTY", service: "IN_SERVICE", roomStatus: "VD", statusVersion: 0,
    allowedChanges: [] as { to: string; reasonRequired: boolean }[], blockedUntil: null as string | null, ...over });
  const block = (id: string, number: string, over = {}) => ({ id, roomId: `r-${number}`, number, roomTypeId: "t1",
    roomTypeName: "Wooden Cottage", kind: "OOO", from: "2026-12-27", to: "2026-12-29", reasonCode: "MAINTENANCE", note: "AC compressor",
    state: "ACTIVE", createdBy: "Meera (GM)", createdAt: "2026-12-26T09:00:00Z", endedBy: null, endedAt: null, endReason: null,
    waitingForJob: false, version: 1, ...over });
  const C1 = room("C1", { service: "OUT_OF_ORDER", roomStatus: "OOO", blockedUntil: "2026-12-29" });
  const C2 = room("C2");
  const BLOCKS = [block("b1", "C1"), block("b2", "C2", { kind: "OOS", state: "SCHEDULED", from: "2027-01-05", to: "2027-01-05",
    reasonCode: "DEEP_CLEAN", note: null })];
  const gets = {
    "/api/v1/rooms/setup-status": { empty: false, rooms: 2, types: [] }, "/api/v1/rooms/board": BOARD, "/api/v1/rooms": [C1, C2],
    "/api/v1/room-types": TYPES, "/api/v1/room-zones": [], "/api/v1/room-features": [], "/api/v1/room-categories": [],
    "/api/v1/room-blocks/job": { lastRunAt: "2026-12-26T13:50:00Z", activated: 1, released: 0, lastError: null },
    "/api/v1/room-blocks": BLOCKS,
    "/api/v1/rooms/r-C1/status-history": [],
  };
  const MANAGER = ["rooms.read", "rooms.block"];

  it("the status column says until when a block runs", async () => {
    await showList(api(gets), ["rooms.read"]);
    expect(await screen.findByRole("row", { name: /C1.*Out of order until 29 Dec/ })).toBeTruthy();
  });

  it("blocking a room sends the dates, kind and reason once, with an Idempotency-Key", async () => {
    const sent: Sent[] = [];
    await showList(api(gets, { "/api/v1/room-blocks": block("b3", "C2", { state: "SCHEDULED" }) }, sent), MANAGER);
    fireEvent.click(await screen.findByRole("button", { name: "Block C2" }));
    const form = screen.getByRole("form", { name: "Block room C2" });
    fireEvent.click(within(form).getByRole("radio", { name: /Out of service/ }));
    fireEvent.change(within(form).getByLabelText("From"), { target: { value: "2027-01-10" } });
    fireEvent.change(within(form).getByLabelText("To (last day)"), { target: { value: "2027-01-11" } });
    fireEvent.change(within(form).getByLabelText("Reason"), { target: { value: "OTHER" } });
    expect((within(form).getByRole("button", { name: "Block room" }) as HTMLButtonElement).disabled).toBe(true);   // Other needs a note
    fireEvent.change(within(form).getByLabelText("Note"), { target: { value: "wasps' nest" } });
    fireEvent.click(within(form).getByRole("button", { name: "Block room" }));
    expect((await screen.findByRole("status")).textContent).toMatch(/Room C2 blocked/);
    expect(sent).toHaveLength(1);
    expect(new Headers(sent[0].init?.headers).get("Idempotency-Key")).toMatch(/^[0-9a-f-]{36}$/);
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({ roomId: "r-C2", kind: "OOS", from: "2027-01-10", to: "2027-01-11",
      reasonCode: "OTHER", note: "wasps' nest" });
  });

  it("a last day before the first is shown at once and nothing is sent", async () => {
    const sent: Sent[] = [];
    await showList(api(gets, {}, sent), MANAGER);
    fireEvent.click(await screen.findByRole("button", { name: "Block C2" }));
    const form = screen.getByRole("form", { name: "Block room C2" });
    fireEvent.change(within(form).getByLabelText("From"), { target: { value: "2027-01-10" } });
    fireEvent.change(within(form).getByLabelText("To (last day)"), { target: { value: "2027-01-09" } });
    expect(within(form).getByText(/last day can't be before the first/i)).toBeTruthy();
    expect((within(form).getByRole("button", { name: "Block room" }) as HTMLButtonElement).disabled).toBe(true);
    expect(sent).toHaveLength(0);
  });

  it("the Blocks tab lists blocks with the job's last run, and release or cancel ask for a reason", async () => {
    vi.spyOn(window, "prompt").mockReturnValue("fixed early");
    const sent: Sent[] = [];
    await showList(api(gets, { "/api/v1/room-blocks/b1/release": block("b1", "C1", { state: "RELEASED" }),
      "/api/v1/room-blocks/b2/cancel": block("b2", "C2", { state: "CANCELLED" }) }, sent), MANAGER);
    fireEvent.click(await screen.findByRole("tab", { name: "Blocks" }));
    expect(await screen.findByRole("row", { name: /C1.*Out of order.*27 Dec.*29 Dec.*Maintenance.*Running/ })).toBeTruthy();
    expect(screen.getByRole("row", { name: /C2.*Out of service.*5 Jan.*Planned/ })).toBeTruthy();
    expect(screen.getByText(/last ran/i).textContent).toMatch(/1 started, 0 ended/);
    expect(screen.queryByRole("button", { name: "Cancel block C1" })).toBeNull();     // running: release, not cancel
    expect(screen.queryByRole("button", { name: "Release block C2" })).toBeNull();    // planned: cancel, not release
    fireEvent.click(screen.getByRole("button", { name: "Release block C1" }));
    await screen.findByRole("status");
    fireEvent.click(screen.getByRole("button", { name: "Cancel block C2" }));
    await screen.findByText(/C2.*cancelled/);
    expect(sent.map((s) => [s.path, JSON.parse(String(s.init?.body))])).toEqual([
      ["/api/v1/room-blocks/b1/release", { reason: "fixed early", version: 1 }],
      ["/api/v1/room-blocks/b2/cancel", { reason: "fixed early", version: 1 }],
    ]);
  });

  it("extending asks for a later last day", async () => {
    const sent: Sent[] = [];
    await showList(api(gets, { "/api/v1/room-blocks/b1/extend": block("b1", "C1", { to: "2026-12-31", version: 2 }) }, sent), MANAGER);
    fireEvent.click(await screen.findByRole("tab", { name: "Blocks" }));
    fireEvent.click(await screen.findByRole("button", { name: "Extend block C1" }));
    const form = screen.getByRole("form", { name: "Extend block C1" });
    fireEvent.change(within(form).getByLabelText("New last day"), { target: { value: "2026-12-29" } });
    expect((within(form).getByRole("button", { name: "Extend" }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.change(within(form).getByLabelText("New last day"), { target: { value: "2026-12-31" } });
    fireEvent.click(within(form).getByRole("button", { name: "Extend" }));
    await screen.findByText(/extended to 31 Dec/);
    expect(JSON.parse(String(sent[0].init?.body))).toEqual({ to: "2026-12-31", version: 1 });
  });

  it("without rooms.block there is nothing to block, release or cancel", async () => {
    await showList(api(gets), ["rooms.read"]);
    await screen.findByRole("row", { name: /C1/ });
    expect(screen.queryByRole("button", { name: /^Block / })).toBeNull();
    fireEvent.click(screen.getByRole("tab", { name: "Blocks" }));
    await screen.findByRole("row", { name: /C1.*Out of order/ });
    expect(screen.queryByRole("button", { name: /Release|Cancel block|Extend/ })).toBeNull();
  });

  it("the edit drawer lists the room's blocks", async () => {
    await showList(api(gets));
    fireEvent.click(await screen.findByRole("button", { name: "Edit C1" }));
    const list = await screen.findByRole("list", { name: "Blocks of this room" });
    expect(list.textContent).toMatch(/Out of order.*27 Dec.*29 Dec.*Running/);
  });

  // 2.3-M5 plan §3.6 (slice 3): the calendar, 14 days from today.
  describe("the blocks calendar", () => {
    beforeEach(() => { vi.useFakeTimers({ toFake: ["Date"] }); vi.setSystemTime(new Date("2026-12-28T06:00:00Z")); });
    afterEach(() => { vi.useRealTimers(); });
    const calendar = async (perms = MANAGER, posts = {}, sent: Sent[] = [], blocks: unknown[] = BLOCKS) => {
      await showList(api({ ...gets, "/api/v1/room-blocks": blocks }, posts, sent), perms);
      fireEvent.click(screen.getByRole("tab", { name: "Blocks" }));
      fireEvent.click(await screen.findByRole("button", { name: "Calendar" }));
      return screen.findByRole("list", { name: "Blocks from 28 Dec to 10 Jan" });
    };

    it("shows a bar per block with its dates in words, one row per room", async () => {
      const cal = await calendar();
      expect(within(cal).getAllByRole("listitem")).toHaveLength(2);
      const c1 = within(cal).getByRole("button", { name: "C1: Out of order, 27 Dec – 29 Dec, Maintenance, Running" });
      expect(c1.style.gridColumn).toBe("1 / span 2");        // started before the window: 28 and 29 Dec
      expect(within(cal).getByRole("button", { name: /^C2: Out of service, 5 Jan/ }).style.gridColumn).toBe("9 / span 1");
    });

    it("moves by a week and says when nothing is blocked", async () => {
      await calendar();
      fireEvent.click(screen.getByRole("button", { name: "Later" }));
      const next = screen.getByRole("list", { name: "Blocks from 4 Jan to 17 Jan" });
      expect(within(next).queryByRole("button", { name: /^C1/ })).toBeNull();
      fireEvent.click(screen.getByRole("button", { name: "Later" }));
      expect(screen.getByText("No blocks in these days.")).toBeTruthy();
      fireEvent.click(screen.getByRole("button", { name: "Today" }));
      expect(screen.getByRole("list", { name: "Blocks from 28 Dec to 10 Jan" })).toBeTruthy();
    });

    it("a block released early ends on that day, and cancelled ones are left out", async () => {
      const cal = await calendar(MANAGER, {}, [], [
        block("b4", "C1", { state: "RELEASED", from: "2026-12-27", to: "2027-01-08", endedAt: "2026-12-28T05:00:00Z" }),
        block("b5", "C2", { state: "CANCELLED", from: "2026-12-30", to: "2026-12-31" })]);
      expect(within(cal).getAllByRole("button")).toHaveLength(1);
      expect(within(cal).getByRole("button", { name: /^C1/ }).style.gridColumn).toBe("1 / span 1");
    });

    it("a bar opens the block with its actions; without rooms.block it only shows it", async () => {
      vi.spyOn(window, "prompt").mockReturnValue("fixed early");
      const sent: Sent[] = [];
      const cal = await calendar(MANAGER, { "/api/v1/room-blocks/b1/release": block("b1", "C1", { state: "RELEASED" }) }, sent);
      fireEvent.click(within(cal).getByRole("button", { name: /^C1/ }));
      const d = screen.getByRole("dialog", { name: "Block on C1" });
      expect(d.textContent).toMatch(/AC compressor/);
      expect(within(d).queryByRole("button", { name: /Cancel block/ })).toBeNull();
      fireEvent.click(within(d).getByRole("button", { name: "Release block C1" }));
      await screen.findByRole("status");
      expect(sent[0].path).toBe("/api/v1/room-blocks/b1/release");
      cleanup();
      fireEvent.click(within(await calendar(["rooms.read"])).getByRole("button", { name: /^C1/ }));
      expect(within(screen.getByRole("dialog", { name: "Block on C1" })).queryByRole("button", { name: /Extend|Release/ })).toBeNull();
    });
  });
});
