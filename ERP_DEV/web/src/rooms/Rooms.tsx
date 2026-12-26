// The Rooms module (SOW ERP-02 / ERP-03; 2.3-M2 plan §3.2–§3.3): the guided setup while there are no rooms, then the Rooms
// page with tabs for rooms, room types, zones and features, and categories. rooms.read to look, rooms.configure to
// change (D-465). Room status (2.3-M3 plan §3.7, D-467…D-471): a status column and filter, a menu with only the changes the
// server allows this user, and the room's recent status changes in the edit drawer. Blocks (2.3-M4, D-475): Block per room,
// the Blocks tab and the room's blocks in the edit drawer (Blocks.tsx). UX only: pms-service checks every request.
import { useCallback, useEffect, useState, type FormEvent } from "react";
import { BedDouble, Building2, ChevronDown, Layers, Pencil, Plus, Tags } from "lucide-react";
import { ApiError } from "../api";
import { usePermission } from "../permissions";
import { RoomSetup } from "./RoomSetup";
import { BlockForm, BlocksTab, RoomBlocks, day } from "./Blocks";
import {
  BatchInput, Drawer, EMPTY_BATCH, Field, TypeInputs, errorText, newKey, preview, typeBody, typeErrors,
  type BatchForm, type NamedView, type Request, type RoomView, type TypeFields, type TypeView,
} from "./shared";

export function Rooms({ request }: { request: Request }) {
  const canConfigure = usePermission("rooms.configure");
  const [empty, setEmpty] = useState<boolean | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    request<{ empty: boolean }>("/api/v1/rooms/setup-status").then((s) => setEmpty(s.empty), (e) => setError(errorText(e)));
  }, [request]);
  useEffect(load, [load]);

  if (error) return <p role="alert" className="erp-notice">{error}</p>;
  if (empty === null) return <p>Loading…</p>;
  if (empty) {
    return canConfigure ? <RoomSetup request={request} onDone={load} /> : (
      <section className="setup" aria-label="Rooms">
        <p className="erp-notice">No rooms are set up yet. An administrator sets them up here; then you will see them.</p>
      </section>
    );
  }
  return <RoomsPage request={request} canConfigure={canConfigure} />;
}

type Tab = "rooms" | "types" | "zones" | "categories" | "blocks";
const TABS: { id: Tab; label: string }[] = [
  { id: "rooms", label: "Rooms" }, { id: "types", label: "Room types" }, { id: "zones", label: "Zones & features" },
  { id: "categories", label: "Categories" }, { id: "blocks", label: "Blocks" },
];

interface Data { rooms: RoomView[]; types: TypeView[]; zones: NamedView[]; features: NamedView[]; categories: NamedView[] }

function RoomsPage({ request, canConfigure }: { request: Request; canConfigure: boolean }) {
  const canBlock = usePermission("rooms.block");
  const [tab, setTab] = useState<Tab>("rooms");
  const [data, setData] = useState<Data | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(() => {
    Promise.all([
      request<RoomView[]>("/api/v1/rooms"), request<TypeView[]>("/api/v1/room-types"), request<NamedView[]>("/api/v1/room-zones"),
      request<NamedView[]>("/api/v1/room-features"), request<NamedView[]>("/api/v1/room-categories"),
    ]).then(([rooms, types, zones, features, categories]) => setData({ rooms, types, zones, features, categories }),
      (e) => setError(errorText(e)));
  }, [request]);
  useEffect(load, [load]);

  /** Every change goes through here: the server's refusal (e.g. IN_USE with its reason) is shown as is. */
  const act = useCallback(async (path: string, body: unknown, done: string, method = "POST") => {
    setError(null); setNotice(null);
    try {
      await request(path, { method, body: JSON.stringify(body) });
      setNotice(done);
      load();
      return true;
    } catch (e) {
      setError(errorText(e));
      return false;
    }
  }, [request, load]);

  /** A housekeeping status change. A stale tap (someone changed the room first) shows who and reloads the list. */
  const changeStatus: ChangeStatus = useCallback(async (room, to, reasonRequired) => {
    let note: string | undefined;
    if (reasonRequired) {
      note = window.prompt(`Why set room ${room.number} to ${HK[to] ?? to}? Kept in the room's history.`)?.trim();
      if (!note) return;
    }
    setError(null); setNotice(null);
    try {
      await request(`/api/v1/rooms/${room.id}/status`, { method: "POST",
        body: JSON.stringify({ dimension: "HOUSEKEEPING", to, expectedVersion: room.statusVersion, ...(note ? { note } : {}) }) });
      setNotice(`Room ${room.number}: ${HK[to] ?? to}.`);
      load();
    } catch (e) {
      setError(errorText(e));
      if (e instanceof ApiError && e.body?.code === "STALE") load();
    }
  }, [request, load]);

  /** Archive or restore with a reason, which the audit log keeps. */
  const toggle = (path: string, name: string, archived: boolean) => {
    const reason = window.prompt(`${archived ? "Why bring back" : "Why archive"} ${name}? Kept in the audit log.`)?.trim();
    if (reason) void act(`${path}/${archived ? "restore" : "archive"}`, { reason }, `${name} ${archived ? "restored" : "archived"}.`);
  };

  return (
    <section className="rooms" aria-label="Rooms">
      <div className="mem-tabs" role="tablist" aria-label="Rooms">
        {TABS.map((t) => (
          <button key={t.id} type="button" role="tab" aria-selected={tab === t.id} className={tab === t.id ? "active" : ""}
                  onClick={() => setTab(t.id)}>{t.label}</button>
        ))}
      </div>
      {error && <p role="alert" className="erp-notice">{error}</p>}
      {notice && <p role="status">{notice}</p>}
      {!data ? <p>Loading…</p> : (
        <>
          {tab === "rooms" && <RoomList data={data} request={request} canConfigure={canConfigure} act={act} toggle={toggle} changeStatus={changeStatus}
                                         canBlock={canBlock} onBlocked={(text) => { setNotice(text); load(); }}
                                         onAdded={(n) => { setNotice(`${n} ${n === 1 ? "room" : "rooms"} added.`); load(); }} />}
          {tab === "blocks" && <BlocksTab request={request} canBlock={canBlock} act={act} />}
          {tab === "types" && <TypeList data={data} canConfigure={canConfigure} act={act} toggle={toggle} />}
          {tab === "zones" && (
            <>
              <NamedList title="Zones" hint="Buildings or areas; they group the room board and housekeeping." noun="zone" path="/api/v1/room-zones"
                         items={data.zones} uses={(z) => data.rooms.filter((r) => r.zoneId === z.id && r.status === "ACTIVE").length}
                         canConfigure={canConfigure} act={act} toggle={toggle} />
              <NamedList title="Features" hint="Something a room has, like a view or a private pool." noun="feature" path="/api/v1/room-features"
                         items={data.features} uses={(f) => data.rooms.filter((r) => r.status === "ACTIVE" && r.features.some((x) => x.id === f.id)).length}
                         canConfigure={canConfigure} act={act} toggle={toggle} />
            </>
          )}
          {tab === "categories" && (
            <NamedList title="Categories" hint="Groups of room types for the website and reports." noun="category" path="/api/v1/room-categories"
                       items={data.categories} uses={(c) => data.types.filter((t) => t.categoryId === c.id && t.status === "ACTIVE").length}
                       usesNoun="room types" canConfigure={canConfigure} act={act} toggle={toggle} />
          )}
        </>
      )}
    </section>
  );
}

type Act = (path: string, body: unknown, done: string, method?: string) => Promise<boolean>;
type Toggle = (path: string, name: string, archived: boolean) => void;
type ChangeStatus = (room: RoomView, to: string, reasonRequired: boolean) => Promise<void>;
const STATUS: Record<string, string> = { ACTIVE: "Active", ARCHIVED: "Archived" };
/** The derived room status in words, with a tone for its colour; the words always show, never colour alone. */
const ROOM_STATUS: Record<string, { label: string; tone: string }> = {
  READY: { label: "Ready", tone: "ok" }, VC: { label: "Vacant clean", tone: "info" }, VD: { label: "Vacant dirty", tone: "warn" },
  OC: { label: "Occupied clean", tone: "neutral" }, OD: { label: "Occupied dirty", tone: "neutral" },
  OOS: { label: "Out of service", tone: "bad" }, OOO: { label: "Out of order", tone: "bad" },
};
const HK: Record<string, string> = { DIRTY: "Dirty", CLEANING: "Cleaning", CLEAN: "Clean", INSPECTED: "Inspected",
  VACANT: "Vacant", OCCUPIED: "Occupied", IN_SERVICE: "In service", OUT_OF_SERVICE: "Out of service", OUT_OF_ORDER: "Out of order" };
/** What the menu item says for each target housekeeping state. */
const ACTION: Record<string, string> = { CLEANING: "Start cleaning", CLEAN: "Mark clean", INSPECTED: "Pass inspection", DIRTY: "Mark dirty" };

// ---------------------------------------------------------------- rooms

function RoomList({ data, request, canConfigure, act, toggle, changeStatus, canBlock, onBlocked, onAdded }: {
  data: Data; request: Request; canConfigure: boolean; act: Act; toggle: Toggle; changeStatus: ChangeStatus; canBlock: boolean;
  onBlocked: (text: string) => void; onAdded: (n: number) => void;
}) {
  const [blocking, setBlocking] = useState<RoomView | null>(null);
  const [find, setFind] = useState("");
  const [type, setType] = useState("");
  const [status, setStatus] = useState("");
  const [archived, setArchived] = useState(false);
  const [adding, setAdding] = useState(false);
  const [editing, setEditing] = useState<RoomView | null>(null);
  const q = find.trim().toLowerCase();
  const shown = data.rooms.filter((r) => (archived || r.status === "ACTIVE") && (!type || r.roomTypeId === type)
    && (!status || (r.status === "ACTIVE" && r.roomStatus === status))
    && (!q || r.number.toLowerCase().includes(q) || r.zoneName.toLowerCase().includes(q)));
  const active = data.rooms.filter((r) => r.status === "ACTIVE").length;

  return (
    <section className="table-card" aria-label="Room list">
      <div className="table-header-bar">
        <div className="table-title-group"><BedDouble size={18} aria-hidden="true" /><h2>Rooms</h2><span className="count-badge">{active}</span></div>
        {canConfigure && <button type="button" onClick={() => setAdding(true)}><Plus size={16} aria-hidden="true" /> Add rooms</button>}
      </div>
      <div className="mem-filters">
        <label>Find<input value={find} onChange={(e) => setFind(e.target.value)} placeholder="Number or zone" /></label>
        <label>Room type
          <select value={type} onChange={(e) => setType(e.target.value)}>
            <option value="">All</option>
            {data.types.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
          </select>
        </label>
        <label>Status
          <select value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">All</option>
            {Object.entries(ROOM_STATUS).map(([code, s]) => <option key={code} value={code}>{s.label}</option>)}
          </select>
        </label>
        <label className="checkbox-label"><input type="checkbox" checked={archived} onChange={(e) => setArchived(e.target.checked)} />Show archived</label>
      </div>
      {shown.length === 0 ? <p className="is-empty">No rooms match.</p> : (
        <div className="table-container">
          <table className="cards-on-phone">
            <thead><tr><th>Number</th><th>Room type</th><th>Zone</th><th>Floor</th><th>Features</th><th>Status</th>
              {(canConfigure || canBlock) && <th style={{ textAlign: "right" }}>Actions</th>}</tr></thead>
            <tbody>
              {shown.map((r) => (
                <tr key={r.id}>
                  <td><span className="row-name">{r.number}</span>{r.accessible && <span className="row-sub">Accessible</span>}</td>
                  <td data-label="Room type">{r.roomTypeName}</td>
                  <td data-label="Zone">{r.zoneName}</td>
                  <td data-label="Floor">{r.floor ?? "—"}</td>
                  <td data-label="Features">{r.features.map((f) => f.name).join(", ") || "—"}</td>
                  <td data-label="Status"><RoomStatusCell room={r} changeStatus={changeStatus} /></td>
                  {(canConfigure || canBlock) && (
                    <td className="actions">
                      {canBlock && r.status === "ACTIVE" && (
                        <button className="btn-outline" aria-label={`Block ${r.number}`} onClick={() => setBlocking(r)}>Block</button>
                      )}
                      {canConfigure && r.status === "ACTIVE" && (
                        <button className="btn-outline" aria-label={`Edit ${r.number}`} onClick={() => setEditing(r)}><Pencil size={14} aria-hidden="true" /></button>
                      )}
                      {canConfigure && (
                        <button className="btn-outline" aria-label={`${r.status === "ACTIVE" ? "Archive" : "Restore"} ${r.number}`}
                                onClick={() => toggle(`/api/v1/rooms/${r.id}`, `Room ${r.number}`, r.status !== "ACTIVE")}>
                          {r.status === "ACTIVE" ? "Archive" : "Restore"}
                        </button>
                      )}
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {adding && <AddRooms data={data} request={request} onClose={() => setAdding(false)} onSaved={(n) => { setAdding(false); onAdded(n); }} />}
      {editing && <EditRoom room={editing} data={data} request={request} act={act} onClose={() => setEditing(null)} />}
      {blocking && <BlockForm room={blocking} request={request} onClose={() => setBlocking(null)}
                              onSaved={(text) => { setBlocking(null); onBlocked(text); }} />}
    </section>
  );
}

/** The status label and, when the server allows this user any change, a small menu with only those changes. */
function RoomStatusCell({ room, changeStatus }: { room: RoomView; changeStatus: ChangeStatus }) {
  const [open, setOpen] = useState(false);
  if (room.status !== "ACTIVE") return <span className="status-pill room-status tone-neutral">{STATUS[room.status] ?? room.status}</span>;
  const base = ROOM_STATUS[room.roomStatus] ?? { label: room.roomStatus, tone: "neutral" };
  const s = room.blockedUntil && (room.roomStatus === "OOO" || room.roomStatus === "OOS")
    ? { ...base, label: `${base.label} until ${day(room.blockedUntil)}` } : base;
  return (
    <span className="room-status-cell">
      <span className={`status-pill room-status tone-${s.tone}`} title={`${HK[room.occupancy] ?? room.occupancy}, ${HK[room.housekeeping] ?? room.housekeeping}`}>
        <span className="status-dot" aria-hidden="true" />{s.label}
      </span>
      {room.allowedChanges.length > 0 && (
        <>
          <button type="button" className="btn-outline btn-small" aria-label={`Change status of ${room.number}`} aria-haspopup="menu"
                  aria-expanded={open} onClick={() => setOpen(!open)}>
            <ChevronDown size={14} aria-hidden="true" />
          </button>
          {open && (
            <span className="room-status-menu" role="menu" aria-label={`Status of ${room.number}`}
                  onKeyDown={(e) => { if (e.key === "Escape") setOpen(false); }}>
              {room.allowedChanges.map((c) => (
                <button key={c.to} type="button" role="menuitem"
                        onClick={() => { setOpen(false); void changeStatus(room, c.to, c.reasonRequired); }}>
                  {ACTION[c.to] ?? HK[c.to] ?? c.to}
                </button>
              ))}
            </span>
          )}
        </>
      )}
    </span>
  );
}

interface HistoryEntry {
  id: string; dimension: string; from: string; to: string; derivedBefore: string; derivedAfter: string; source: string;
  override: boolean; reasonCode: string | null; note: string | null; actor: string; at: string;
}

/** The room's last 20 status changes, newest first (append-only on the server). */
function StatusHistory({ room, request }: { room: RoomView; request: Request }) {
  const [items, setItems] = useState<HistoryEntry[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    request<HistoryEntry[]>(`/api/v1/rooms/${room.id}/status-history?limit=20`).then(setItems, (e) => setError(errorText(e)));
  }, [request, room.id]);
  return (
    <section className="room-history" aria-label="Recent status changes">
      <h3>Status history</h3>
      {error ? <p role="alert">{error}</p> : !items ? <p>Loading…</p> : items.length === 0 ? <p className="is-empty">No changes yet.</p> : (
        <ul aria-label="Status history">
          {items.map((h) => (
            <li key={h.id}>
              <strong>{HK[h.from] ?? h.from} → {HK[h.to] ?? h.to}</strong>{h.override && <span className="row-sub"> (override)</span>}
              {h.note && <span> · {h.note}</span>}
              <span className="row-sub"> · {h.actor} · {new Date(h.at).toLocaleString()}</span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}


/** The same batch input as the setup's step 3; numbers of existing rooms (archived too) are marked before sending. */
function AddRooms({ data, request, onClose, onSaved }: { data: Data; request: Request; onClose: () => void; onSaved: (n: number) => void }) {
  const types = data.types.filter((t) => t.status === "ACTIVE");
  const zones = data.zones.filter((z) => z.status === "ACTIVE");
  const features = data.features.filter((f) => f.status === "ACTIVE");
  const [type, setType] = useState(types[0]?.id ?? "");
  const [zone, setZone] = useState(zones[0]?.id ?? "");
  const [floor, setFloor] = useState("");
  const [picked, setPicked] = useState<string[]>([]);
  const [form, setForm] = useState<BatchForm>(EMPTY_BATCH);
  const [key] = useState(newKey);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const saved = new Set(data.rooms.map((r) => r.number.toLowerCase()));
  const result = preview(form, new Map(), saved);

  async function save(ev: FormEvent) {
    ev.preventDefault();
    if (!result.ok) return;
    setBusy(true); setMessage(null);
    try {
      const r = await request<{ created: number }>("/api/v1/rooms/bulk", { method: "POST", headers: { "Idempotency-Key": key },
        body: JSON.stringify({ roomTypeId: type, zoneId: zone, floor: floor.trim() || null, featureIds: picked, numbers: result.numbers }) });
      onSaved(r.created);
    } catch (e) {
      setMessage(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Drawer title="Add rooms" onClose={onClose}>
      <form onSubmit={(ev) => void save(ev)} aria-label="Add rooms">
        <Field label="Room type">
          <select value={type} onChange={(e) => setType(e.target.value)}>{types.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}</select>
        </Field>
        <div className="form-row two-col">
          <Field label="Zone">
            <select value={zone} onChange={(e) => setZone(e.target.value)}>{zones.map((z) => <option key={z.id} value={z.id}>{z.name}</option>)}</select>
          </Field>
          <Field label="Floor" hint="Optional."><input value={floor} onChange={(e) => setFloor(e.target.value)} maxLength={10} /></Field>
        </div>
        {features.length > 0 && (
          <div className="feature-picks" role="group" aria-label="Features of these rooms">
            {features.map((f) => (
              <label key={f.id} className="checkbox-label">
                <input type="checkbox" checked={picked.includes(f.id)}
                       onChange={(e) => setPicked(e.target.checked ? [...picked, f.id] : picked.filter((x) => x !== f.id))} />{f.name}
              </label>
            ))}
          </div>
        )}
        <BatchInput value={form} onChange={setForm} result={result} />
        {message && <p role="alert">{message}</p>}
        <div className="mem-drawer-actions">
          <button type="button" className="btn-outline" onClick={onClose}>Cancel</button>
          <button type="submit" disabled={busy || !result.ok || !type || !zone}>
            {busy ? "Saving…" : result.numbers.length ? `Add ${result.numbers.length} ${result.numbers.length === 1 ? "room" : "rooms"}` : "Add rooms"}
          </button>
        </div>
      </form>
    </Drawer>
  );
}

function EditRoom({ room, data, request, act, onClose }: { room: RoomView; data: Data; request: Request; act: Act; onClose: () => void }) {
  const [number, setNumber] = useState(room.number);
  const [type, setType] = useState(room.roomTypeId);
  const [zone, setZone] = useState(room.zoneId);
  const [floor, setFloor] = useState(room.floor ?? "");
  const [picked, setPicked] = useState(room.features.map((f) => f.id));
  const [accessible, setAccessible] = useState(room.accessible);
  const [notes, setNotes] = useState(room.notes ?? "");
  const [busy, setBusy] = useState(false);
  const usable = <T extends { id: string; status: string }>(xs: T[], current: string[]) => xs.filter((x) => x.status === "ACTIVE" || current.includes(x.id));

  async function save(ev: FormEvent) {
    ev.preventDefault();
    setBusy(true);
    const ok = await act(`/api/v1/rooms/${room.id}`, { number: number.trim(), roomTypeId: type, zoneId: zone, floor: floor.trim() || null,
      featureIds: picked, accessible, notes: notes.trim() || null, version: room.version }, `Room ${number.trim()} saved.`, "PUT");
    setBusy(false);
    if (ok) onClose();
  }

  return (
    <Drawer title={`Edit room ${room.number}`} onClose={onClose}>
      <form onSubmit={(ev) => void save(ev)} aria-label={`Edit room ${room.number}`}>
        <div className="form-row two-col">
          <Field label="Number"><input value={number} onChange={(e) => setNumber(e.target.value)} maxLength={10} required /></Field>
          <Field label="Floor"><input value={floor} onChange={(e) => setFloor(e.target.value)} maxLength={10} /></Field>
        </div>
        <Field label="Room type">
          <select value={type} onChange={(e) => setType(e.target.value)}>
            {usable(data.types, [room.roomTypeId]).map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
          </select>
        </Field>
        <Field label="Zone">
          <select value={zone} onChange={(e) => setZone(e.target.value)}>
            {usable(data.zones, [room.zoneId]).map((z) => <option key={z.id} value={z.id}>{z.name}</option>)}
          </select>
        </Field>
        <div className="feature-picks" role="group" aria-label="Features">
          {usable(data.features, room.features.map((f) => f.id)).map((f) => (
            <label key={f.id} className="checkbox-label">
              <input type="checkbox" checked={picked.includes(f.id)}
                     onChange={(e) => setPicked(e.target.checked ? [...picked, f.id] : picked.filter((x) => x !== f.id))} />{f.name}
            </label>
          ))}
          <label className="checkbox-label"><input type="checkbox" checked={accessible} onChange={(e) => setAccessible(e.target.checked)} />Accessible</label>
        </div>
        <Field label="Notes" hint="For staff, up to 500 characters.">
          <textarea rows={2} value={notes} onChange={(e) => setNotes(e.target.value)} maxLength={500} />
        </Field>
        <div className="mem-drawer-actions">
          <button type="button" className="btn-outline" onClick={onClose}>Cancel</button>
          <button type="submit" disabled={busy}>{busy ? "Saving…" : "Save"}</button>
        </div>
      </form>
      <StatusHistory room={room} request={request} />
      <RoomBlocks room={room} request={request} />
    </Drawer>
  );
}

// ---------------------------------------------------------------- room types

function TypeList({ data, canConfigure, act, toggle }: { data: Data; canConfigure: boolean; act: Act; toggle: Toggle }) {
  const [editing, setEditing] = useState<TypeView | "new" | null>(null);
  const [archived, setArchived] = useState(false);
  const shown = data.types.filter((t) => archived || t.status === "ACTIVE");
  return (
    <section className="table-card" aria-label="Room types">
      <div className="table-header-bar">
        <div className="table-title-group"><Layers size={18} aria-hidden="true" /><h2>Room types</h2></div>
        {canConfigure && <button type="button" onClick={() => setEditing("new")}><Plus size={16} aria-hidden="true" /> Add room type</button>}
      </div>
      <label className="checkbox-label"><input type="checkbox" checked={archived} onChange={(e) => setArchived(e.target.checked)} />Show archived</label>
      <div className="table-container">
        <table className="cards-on-phone">
          <thead><tr><th>Room type</th><th>Category</th><th>Guests</th><th>Rooms</th><th>Status</th>
            {canConfigure && <th style={{ textAlign: "right" }}>Actions</th>}</tr></thead>
          <tbody>
            {shown.map((t) => (
              <tr key={t.id}>
                <td><span className="row-name">{t.name}</span><code className="row-sub">{t.code}</code></td>
                <td data-label="Category">{t.categoryName}</td>
                <td data-label="Guests">{t.baseOccupancy} included, up to {t.maxOccupancy}{t.extraBedAllowed ? " · extra bed" : ""}</td>
                <td data-label="Rooms">{t.plannedRooms !== null ? `${t.activeRooms} of ${t.plannedRooms}` : t.activeRooms}</td>
                <td data-label="Status">{STATUS[t.status] ?? t.status}</td>
                {canConfigure && (
                  <td className="actions">
                    {t.status === "ACTIVE" && (
                      <button className="btn-outline" aria-label={`Edit ${t.name}`} onClick={() => setEditing(t)}><Pencil size={14} aria-hidden="true" /></button>
                    )}
                    <button className="btn-outline" aria-label={`${t.status === "ACTIVE" ? "Archive" : "Restore"} ${t.name}`}
                            onClick={() => toggle(`/api/v1/room-types/${t.id}`, t.name, t.status !== "ACTIVE")}>
                      {t.status === "ACTIVE" ? "Archive" : "Restore"}
                    </button>
                  </td>
                )}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {editing && <TypeDrawer type={editing === "new" ? null : editing} data={data} act={act} onClose={() => setEditing(null)} />}
    </section>
  );
}

function TypeDrawer({ type, data, act, onClose }: { type: TypeView | null; data: Data; act: Act; onClose: () => void }) {
  const categories = data.categories.filter((c) => c.status === "ACTIVE" || c.id === type?.categoryId);
  const [value, setValue] = useState<TypeFields>(() => type ? {
    name: type.name, category: type.categoryName, beds: type.bedConfig ?? "", base: String(type.baseOccupancy), adults: String(type.maxAdults),
    children: String(type.maxChildren), max: String(type.maxOccupancy), extraBed: type.extraBedAllowed,
    planned: type.plannedRooms === null ? "" : String(type.plannedRooms),
  } : { name: "", category: "", beds: "", base: "2", adults: "2", children: "0", max: "2", extraBed: false, planned: "" });
  const [busy, setBusy] = useState(false);
  const errors = typeErrors(value, data.types.filter((t) => t.id !== type?.id).map((t) => t.name));
  const ok = Object.keys(errors).length === 0;

  async function save(ev: FormEvent) {
    ev.preventDefault();
    if (!ok) return;
    const categoryId = categories.find((c) => c.name === value.category)?.id;
    setBusy(true);
    const body = { ...typeBody(value), categoryId, ...(type ? { version: type.version, sort: type.sort } : {}) };
    const done = await act(type ? `/api/v1/room-types/${type.id}` : "/api/v1/room-types", body, `${value.name.trim()} saved.`, type ? "PUT" : "POST");
    setBusy(false);
    if (done) onClose();
  }

  return (
    <Drawer title={type ? `Edit ${type.name}` : "Add a room type"} onClose={onClose}>
      <form onSubmit={(ev) => void save(ev)} aria-label={type ? `Edit ${type.name}` : "Add a room type"}>
        <TypeInputs value={value} onChange={setValue} errors={errors} categories={categories.map((c) => c.name)} categoryAsSelect />
        <div className="mem-drawer-actions">
          <button type="button" className="btn-outline" onClick={onClose}>Cancel</button>
          <button type="submit" disabled={busy || !ok}>{busy ? "Saving…" : "Save"}</button>
        </div>
      </form>
    </Drawer>
  );
}

// ---------------------------------------------------------------- zones, features, categories

function NamedList({ title, hint, noun, path, items, uses, usesNoun = "rooms", canConfigure, act, toggle }: {
  title: string; hint: string; noun: string; path: string; items: NamedView[]; uses: (x: NamedView) => number; usesNoun?: string;
  canConfigure: boolean; act: Act; toggle: Toggle;
}) {
  const [name, setName] = useState("");
  const [archived, setArchived] = useState(false);
  const shown = items.filter((x) => archived || x.status === "ACTIVE");
  const Icon = noun === "zone" ? Building2 : Tags;

  async function add(ev: FormEvent) {
    ev.preventDefault();
    if (name.trim() && (await act(path, { name: name.trim() }, `${name.trim()} added.`))) setName("");
  }
  const rename = (x: NamedView) => {
    const next = window.prompt(`New name for ${x.name}`, x.name)?.trim();
    if (next && next !== x.name) void act(`${path}/${x.id}`, { name: next, version: x.version }, `Renamed to ${next}.`, "PUT");
  };

  return (
    <section className="table-card" aria-label={title}>
      <div className="table-header-bar">
        <div className="table-title-group"><Icon size={18} aria-hidden="true" /><h2>{title}</h2></div>
        <label className="checkbox-label"><input type="checkbox" checked={archived} onChange={(e) => setArchived(e.target.checked)} />Show archived</label>
      </div>
      <p className="row-sub">{hint}</p>
      {shown.length === 0 ? <p className="is-empty">None yet.</p> : (
        <div className="table-container">
          <table className="cards-on-phone">
            <thead><tr><th>Name</th><th>Used by</th><th>Status</th>{canConfigure && <th style={{ textAlign: "right" }}>Actions</th>}</tr></thead>
            <tbody>
              {shown.map((x) => (
                <tr key={x.id}>
                  <td><span className="row-name">{x.name}</span><code className="row-sub">{x.code}</code></td>
                  <td data-label="Used by">{uses(x)} {usesNoun}</td>
                  <td data-label="Status">{STATUS[x.status] ?? x.status}</td>
                  {canConfigure && (
                    <td className="actions">
                      {x.status === "ACTIVE" && (
                        <button className="btn-outline" aria-label={`Rename ${x.name}`} onClick={() => rename(x)}><Pencil size={14} aria-hidden="true" /></button>
                      )}
                      <button className="btn-outline" aria-label={`${x.status === "ACTIVE" ? "Archive" : "Restore"} ${x.name}`}
                              onClick={() => toggle(`${path}/${x.id}`, x.name, x.status !== "ACTIVE")}>
                        {x.status === "ACTIVE" ? "Archive" : "Restore"}
                      </button>
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {canConfigure && (
        <form className="chip-add" onSubmit={(ev) => void add(ev)} aria-label={`Add a ${noun}`}>
          <label>New {noun}<input value={name} onChange={(e) => setName(e.target.value)} maxLength={80} /></label>
          <button type="submit" className="btn-secondary" disabled={!name.trim()}>Add {noun}</button>
        </form>
      )}
    </section>
  );
}
