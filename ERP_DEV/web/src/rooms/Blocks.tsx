// Room blocks on the Rooms page (SOW §19/§20; 2.3-M4 plan §3.8, D-472…D-476): block a room out of order or out of
// service for set dates, the Blocks tab (list or calendar; extend, release, cancel with a reason; the block job's last run), and a room's
// blocks in its edit drawer. rooms.read to look, rooms.block to change. UX only: pms-service checks every request.
import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Ban } from "lucide-react";
import { BlocksCalendar } from "./BlocksCalendar";
import { dates, day, today } from "./dates";
import { Drawer, Field, errorText, newKey, type Request } from "./shared";

export interface BlockView {
  id: string; roomId: string; number: string; roomTypeId: string; roomTypeName: string; kind: string; from: string; to: string;
  reasonCode: string; note: string | null; state: string; createdBy: string; createdAt: string; endedBy: string | null;
  endedAt: string | null; endReason: string | null; waitingForJob: boolean; version: number;
}
interface JobView { lastRunAt: string | null; activated: number; released: number; lastError: string | null }

export const KIND: Record<string, string> = { OOO: "Out of order", OOS: "Out of service" };
const KIND_HINT: Record<string, string> = { OOO: "broken: not sold", OOS: "short problem: still sold, no check-in" };
export const REASON: Record<string, string> = {
  MAINTENANCE: "Maintenance", DEEP_CLEAN: "Deep clean", RENOVATION: "Renovation", OWNER_USE: "Owner use", OTHER: "Other",
};
export const STATE: Record<string, string> = { SCHEDULED: "Planned", ACTIVE: "Running", RELEASED: "Released", CANCELLED: "Cancelled" };
type Act = (path: string, body: unknown, done: string, method?: string) => Promise<boolean>;

// ---------------------------------------------------------------- block a room

export function BlockForm({ room, request, onClose, onSaved }: {
  room: { id: string; number: string }; request: Request; onClose: () => void; onSaved: (text: string) => void;
}) {
  const [kind, setKind] = useState("OOO");
  const [from, setFrom] = useState(today);
  const [to, setTo] = useState(today);
  const [reason, setReason] = useState("MAINTENANCE");
  const [note, setNote] = useState("");
  const [key] = useState(newKey);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);
  const fromError = from && from < today() ? "The first day can't be in the past." : undefined;
  const toError = !to ? "The last day is required." : from && to < from ? "The last day can't be before the first." : undefined;
  const noteError = reason === "OTHER" && !note.trim() ? "Say what the reason is." : undefined;
  const ok = !!from && !fromError && !toError && !noteError;

  async function save(ev: FormEvent) {
    ev.preventDefault();
    if (!ok) return;
    setBusy(true); setMessage(null);
    try {
      await request("/api/v1/room-blocks", { method: "POST", headers: { "Idempotency-Key": key },
        body: JSON.stringify({ roomId: room.id, kind, from, to, reasonCode: reason, ...(note.trim() ? { note: note.trim() } : {}) }) });
      onSaved(`Room ${room.number} blocked ${from === to ? `on ${day(from)}` : `from ${day(from)} to ${day(to)}`}.`);
    } catch (e) {
      setMessage(errorText(e));
    } finally {
      setBusy(false);
    }
  }

  return (
    <Drawer title={`Block room ${room.number}`} onClose={onClose}>
      <form onSubmit={(ev) => void save(ev)} aria-label={`Block room ${room.number}`}>
        <fieldset className="block-kinds">
          <legend>Kind</legend>
          {Object.entries(KIND).map(([k, label]) => (
            <label key={k} className="checkbox-label">
              <input type="radio" name="kind" value={k} checked={kind === k} onChange={() => setKind(k)} />
              {label} <span className="row-sub">({KIND_HINT[k]})</span>
            </label>
          ))}
        </fieldset>
        <div className="form-row two-col">
          <Field label="From" error={fromError}><input type="date" value={from} onChange={(e) => setFrom(e.target.value)} required /></Field>
          <Field label="To (last day)" error={toError}><input type="date" value={to} onChange={(e) => setTo(e.target.value)} required /></Field>
        </div>
        <Field label="Reason">
          <select value={reason} onChange={(e) => setReason(e.target.value)}>
            {Object.entries(REASON).map(([k, label]) => <option key={k} value={k}>{label}</option>)}
          </select>
        </Field>
        <Field label="Note" hint="Optional, except for Other. Up to 500 characters." error={noteError}>
          <textarea rows={2} value={note} onChange={(e) => setNote(e.target.value)} maxLength={500} />
        </Field>
        <p className="row-sub">Both days are included. On the first day the room shows {KIND[kind]}; after the last day it comes back and needs cleaning.</p>
        {message && <p role="alert">{message}</p>}
        <div className="mem-drawer-actions">
          <button type="button" className="btn-outline" onClick={onClose}>Cancel</button>
          <button type="submit" disabled={busy || !ok}>{busy ? "Saving…" : "Block room"}</button>
        </div>
      </form>
    </Drawer>
  );
}

// ---------------------------------------------------------------- the Blocks tab

export function BlocksTab({ request, canBlock, act }: { request: Request; canBlock: boolean; act: Act }) {
  const [ended, setEnded] = useState(false);
  const [blocks, setBlocks] = useState<BlockView[] | null>(null);
  const [job, setJob] = useState<JobView | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [extending, setExtending] = useState<BlockView | null>(null);
  const [calendar, setCalendar] = useState(false);
  const [open, setOpen] = useState<BlockView | null>(null);   // a bar of the calendar

  const load = useCallback(() => {
    request<BlockView[]>(`/api/v1/room-blocks${ended ? "?state=ALL" : ""}`).then(setBlocks, (e) => setError(errorText(e)));
    request<JobView>("/api/v1/room-blocks/job").then(setJob, () => setJob(null));
  }, [request, ended]);
  useEffect(load, [load]);

  const end = async (b: BlockView, what: "release" | "cancel") => {
    const reason = window.prompt(`Why ${what} the block on room ${b.number}? Kept in the audit log.`)?.trim();
    if (!reason) return;
    setOpen(null);
    if (await act(`/api/v1/room-blocks/${b.id}/${what}`, { reason, version: b.version },
      `Block on ${b.number} ${what === "release" ? "released" : "cancelled"}.`)) load();
  };

  /** What may be done with a block now: the same buttons in the list and in the calendar's drawer. */
  const actions = (b: BlockView) => (
    <>
      {(b.state === "SCHEDULED" || b.state === "ACTIVE") && (
        <button className="btn-outline" aria-label={`Extend block ${b.number}`} onClick={() => { setOpen(null); setExtending(b); }}>Extend</button>
      )}
      {b.state === "ACTIVE" && (
        <button className="btn-outline" aria-label={`Release block ${b.number}`} onClick={() => void end(b, "release")}>Release</button>
      )}
      {b.state === "SCHEDULED" && (
        <button className="btn-outline" aria-label={`Cancel block ${b.number}`} onClick={() => void end(b, "cancel")}>Cancel</button>
      )}
    </>
  );

  return (
    <section className="table-card" aria-label="Room blocks">
      <div className="table-header-bar">
        <div className="table-title-group"><Ban size={18} aria-hidden="true" /><h2>Blocks</h2>
          <span className="count-badge">{blocks?.filter((b) => b.state === "ACTIVE").length ?? 0}</span></div>
        <div className="seg" role="group" aria-label="Show blocks as">
          <button type="button" aria-pressed={!calendar} onClick={() => setCalendar(false)}>List</button>
          <button type="button" aria-pressed={calendar} onClick={() => setCalendar(true)}>Calendar</button>
        </div>
      </div>
      <div className="mem-filters">
        <label className="checkbox-label"><input type="checkbox" checked={ended} onChange={(e) => setEnded(e.target.checked)} />Show ended</label>
        <p className="row-sub">{job?.lastRunAt
          ? `Block job last ran ${new Date(job.lastRunAt).toLocaleString()} (${job.activated} started, ${job.released} ended)${job.lastError ? `; last error: ${job.lastError}` : ""}`
          : "The block job hasn't run yet; it runs every 5 minutes."}</p>
      </div>
      {error && <p role="alert">{error}</p>}
      {!blocks ? <p>Loading…</p> : calendar ? <BlocksCalendar blocks={blocks} onOpen={setOpen} /> : blocks.length === 0 ? <p className="is-empty">No blocks.</p> : (
        <div className="table-container">
          <table className="cards-on-phone">
            <thead><tr><th>Room</th><th>Kind</th><th>Dates</th><th>Reason</th><th>State</th><th>Made by</th>
              {canBlock && <th style={{ textAlign: "right" }}>Actions</th>}</tr></thead>
            <tbody>
              {blocks.map((b) => (
                <tr key={b.id}>
                  <td><span className="row-name">{b.number}</span><span className="row-sub">{b.roomTypeName}</span></td>
                  <td data-label="Kind"><span className={`status-pill tone-${b.kind === "OOO" ? "bad" : "warn"}`}>{KIND[b.kind] ?? b.kind}</span></td>
                  <td data-label="Dates">{dates(b)}</td>
                  <td data-label="Reason">{REASON[b.reasonCode] ?? b.reasonCode}{b.note && <span className="row-sub"> · {b.note}</span>}</td>
                  <td data-label="State">{STATE[b.state] ?? b.state}{b.waitingForJob && <span className="row-sub"> (waiting for the block job)</span>}
                    {b.endReason && <span className="row-sub"> · {b.endReason}</span>}</td>
                  <td data-label="Made by">{b.createdBy}</td>
                  {canBlock && (
                    <td className="actions">
                      {actions(b)}
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {open && (
        <Drawer title={`Block on ${open.number}`} onClose={() => setOpen(null)}>
          <p><strong>{KIND[open.kind] ?? open.kind}</strong>, {dates(open)} · {STATE[open.state] ?? open.state}</p>
          <p>{REASON[open.reasonCode] ?? open.reasonCode}{open.note && ` · ${open.note}`}</p>
          <p className="row-sub">Made by {open.createdBy}{open.endReason && ` · ended: ${open.endReason}`}</p>
          {canBlock && <div className="board-actions">{actions(open)}</div>}
        </Drawer>
      )}
      {extending && <ExtendBlock block={extending} act={act} onClose={(done) => { setExtending(null); if (done) load(); }} />}
    </section>
  );
}

function ExtendBlock({ block, act, onClose }: { block: BlockView; act: Act; onClose: (done: boolean) => void }) {
  const [to, setTo] = useState(block.to);
  const [busy, setBusy] = useState(false);
  const ok = !!to && to > block.to;

  async function save(ev: FormEvent) {
    ev.preventDefault();
    if (!ok) return;
    setBusy(true);
    const done = await act(`/api/v1/room-blocks/${block.id}/extend`, { to, version: block.version },
      `Block on ${block.number} extended to ${day(to)}.`);
    setBusy(false);
    if (done) onClose(true);
  }

  return (
    <Drawer title={`Extend block ${block.number}`} onClose={() => onClose(false)}>
      <form onSubmit={(ev) => void save(ev)} aria-label={`Extend block ${block.number}`}>
        <p>{KIND[block.kind]} {dates(block)}. To end it sooner, release it instead.</p>
        <Field label="New last day" error={to && !ok ? `Pick a day after ${day(block.to)}.` : undefined}>
          <input type="date" value={to} min={block.to} onChange={(e) => setTo(e.target.value)} required />
        </Field>
        <div className="mem-drawer-actions">
          <button type="button" className="btn-outline" onClick={() => onClose(false)}>Cancel</button>
          <button type="submit" disabled={busy || !ok}>{busy ? "Saving…" : "Extend"}</button>
        </div>
      </form>
    </Drawer>
  );
}

// ---------------------------------------------------------------- a room's blocks (edit drawer, part of D-240)

export function RoomBlocks({ room, request }: { room: { id: string }; request: Request }) {
  const [items, setItems] = useState<BlockView[] | null>(null);
  useEffect(() => {
    request<BlockView[]>(`/api/v1/room-blocks?roomId=${room.id}&state=ALL`)
      .then((bs) => setItems(bs.filter((b) => b.roomId === room.id)), () => setItems([]));
  }, [request, room.id]);
  return (
    <section className="room-history" aria-label="Room blocks">
      <h3>Blocks</h3>
      {!items ? <p>Loading…</p> : items.length === 0 ? <p className="is-empty">No blocks.</p> : (
        <ul aria-label="Blocks of this room">
          {items.map((b) => (
            <li key={b.id}><strong>{KIND[b.kind]}</strong> {dates(b)} · {REASON[b.reasonCode] ?? b.reasonCode} · {STATE[b.state] ?? b.state}</li>
          ))}
        </ul>
      )}
    </section>
  );
}
