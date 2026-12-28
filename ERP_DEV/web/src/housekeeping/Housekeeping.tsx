// The Housekeeping module (SOW §19 "Housekeeping & Room Readiness"; 2.3-M5 plan §3.3, §3.4, §3.6; D-478, D-480, D-481):
// the housekeeper's phone view "My rooms" and the supervisor's inspection queue. Both change a room through the status
// endpoint of 2.3-M3 and stay up to date through the live stream (rooms/live.ts). UX only: pms-service checks every
// request. All text is in i18n/en.json.
import { useState } from "react";
import { Brush, ClipboardCheck } from "lucide-react";
import { t, word } from "../i18n";
import { usePermission } from "../permissions";
import { useLiveData, type StreamEvent } from "../rooms/live";
import { LivePill, ago, useNow, useStatusTap } from "../rooms/status";
import type { Request } from "../rooms/shared";

export function Housekeeping({ request }: { request: Request }) {
  const canInspect = usePermission("housekeeping.inspect");
  const readsOwn = usePermission("housekeeping.tasks_read_own");
  const canClean = usePermission("housekeeping.tasks_complete");
  const tabs = [
    ...(canInspect ? [{ id: "inspection", label: t("inspect.title") }] : []),
    ...(readsOwn || canClean ? [{ id: "rooms", label: t("hk.rooms") }] : []),
  ];
  const [picked, setPicked] = useState<string | null>(null);
  const tab = picked ?? tabs[0]?.id;
  return (
    <section className="hk" aria-label={t("hk.title")}>
      {tabs.length > 1 && (
        <div className="mem-tabs" role="tablist" aria-label={t("hk.title")}>
          {tabs.map((x) => (
            <button key={x.id} type="button" role="tab" aria-selected={tab === x.id} className={tab === x.id ? "active" : ""}
                    onClick={() => setPicked(x.id)}>{x.label}</button>
          ))}
        </div>
      )}
      {tab === "inspection" && <InspectionQueue request={request} />}
      {tab === "rooms" && <MyRooms request={request} canClean={canClean} />}
    </section>
  );
}

function Message({ message }: { message: { ok: boolean; text: string } | null }) {
  return message && <div className={`hk-message tone-${message.ok ? "ok" : "bad"}`}><p role={message.ok ? "status" : "alert"}>{message.text}</p></div>;
}

const place = (r: { zoneName: string; floor: string | null }) => (r.floor ? `${r.zoneName} · ${t("board.floorName", { floor: r.floor })}` : r.zoneName);

// ---------------------------------------------------------------- my rooms

interface PhoneRoom {
  id: string; number: string; roomTypeName: string; zoneName: string; floor: string | null; housekeeping: string; occupied: boolean;
  statusVersion: number; listed: boolean;
}
/** What the stream sends instead to someone with rooms.read: the board's tile. */
interface StreamTile extends Omit<PhoneRoom, "occupied" | "listed"> { occupancy: string; service: string }

function phoneRoom(data: PhoneRoom | StreamTile): PhoneRoom {
  if (!("occupancy" in data)) return data;
  return { id: data.id, number: data.number, roomTypeName: data.roomTypeName, zoneName: data.zoneName, floor: data.floor,
    housekeeping: data.housekeeping, occupied: data.occupancy === "OCCUPIED", statusVersion: data.statusVersion,
    listed: data.service === "IN_SERVICE" && (data.housekeeping === "DIRTY" || data.housekeeping === "CLEANING") };
}

/** null: a room that is new here or was started by someone else; the server knows the order (being cleaned first). */
function applyToRooms(rooms: PhoneRoom[], e: StreamEvent): PhoneRoom[] | null {
  if (e.name === "removed") return rooms.filter((x) => x.id !== (e.data as { id: string }).id);
  if (e.name !== "room") return rooms;
  const room = phoneRoom(e.data as PhoneRoom | StreamTile);
  if (!room.listed) return rooms.filter((x) => x.id !== room.id);
  if (rooms.find((x) => x.id === room.id)?.housekeeping !== room.housekeeping) return null;
  return rooms.map((x) => (x.id === room.id ? room : x));
}

function MyRooms({ request, canClean }: { request: Request; canClean: boolean }) {
  const { data: rooms, error, live, load } = useLiveData(request, "/api/v1/housekeeping/rooms", applyToRooms);
  const { busy, message, tap } = useStatusTap(request, load);
  return (
    <section className="table-card" aria-label={t("hk.rooms")}>
      <div className="table-header-bar">
        <div className="table-title-group"><Brush size={18} aria-hidden="true" /><h2>{t("hk.rooms")}</h2>{rooms && <span className="count-badge">{rooms.length}</span>}</div>
        <LivePill live={live} />
      </div>
      {error && <p role="alert" className="erp-notice">{error}</p>}
      <Message message={message} />
      {!rooms ? !error && <p className="is-empty">{t("common.loading")}</p> : (
        <>
          <p className="hk-hint">{t("hk.roomsHint")}</p>
          {rooms.length === 0 ? <p className="is-empty">{t("hk.roomsNone")}</p> : (
            <ul className="hk-rooms">
              {rooms.map((r) => {
                const cleaning = r.housekeeping === "CLEANING";
                return (
                  <li key={r.id} className={`hk-room tone-${cleaning ? "info" : "warn"}`}>
                    <div>
                      <h3>{r.number}</h3>
                      <p><strong>{word("state", r.housekeeping)}</strong> · {word("state", r.occupied ? "OCCUPIED" : "VACANT")}</p>
                      <p>{r.roomTypeName} · {place(r)}</p>
                    </div>
                    {canClean && (
                      <button type="button" disabled={busy} aria-label={t(cleaning ? "hk.finishRoom" : "hk.startRoom", { number: r.number })}
                              onClick={() => void tap(r, cleaning ? "CLEAN" : "CLEANING")}>{t(cleaning ? "hk.finish" : "hk.start")}</button>
                    )}
                  </li>
                );
              })}
            </ul>
          )}
        </>
      )}
    </section>
  );
}

// ---------------------------------------------------------------- inspection queue

interface QueueRow {
  id: string; number: string; roomTypeName: string; zoneName: string; floor: string | null; since: string; cleanedBy: string | null;
  statusVersion: number;
}
interface Queue { inspectionRequired: boolean; rooms: QueueRow[] }

/** null: a room to inspect that isn't shown as it is now (who cleaned it isn't in the event), or an event without the parts. */
function applyToQueue(queue: Queue, e: StreamEvent): Queue | null {
  const without = (id: string) => ({ ...queue, rooms: queue.rooms.filter((x) => x.id !== id) });
  if (e.name === "removed") return without((e.data as { id: string }).id);
  if (e.name !== "room") return queue;
  const room = e.data as StreamTile;
  if (!room.occupancy) return null;
  if (room.occupancy !== "VACANT" || room.service !== "IN_SERVICE" || room.housekeeping !== "CLEAN") return without(room.id);
  return queue.rooms.some((x) => x.id === room.id && x.statusVersion === room.statusVersion) ? queue : null;
}

function InspectionQueue({ request }: { request: Request }) {
  const { data: queue, error, live, load } = useLiveData(request, "/api/v1/housekeeping/inspection-queue", applyToQueue);
  const { busy, message, tap } = useStatusTap(request, load);
  const now = useNow();
  return (
    <section className="table-card hk-queue" aria-label={t("inspect.title")}>
      <div className="table-header-bar">
        <div className="table-title-group"><ClipboardCheck size={18} aria-hidden="true" /><h2>{t("inspect.title")}</h2>{queue && <span className="count-badge">{queue.rooms.length}</span>}</div>
        <LivePill live={live} />
      </div>
      {error && <p role="alert" className="erp-notice">{error}</p>}
      <Message message={message} />
      {!queue ? !error && <p className="is-empty">{t("common.loading")}</p>
        : !queue.inspectionRequired ? <p className="is-empty">{t("inspect.off")}</p>
          : queue.rooms.length === 0 ? <p className="is-empty">{t("inspect.none")}</p> : (
            <div className="table-container">
              <table className="cards-on-phone">
                <thead><tr><th>{t("inspect.room")}</th><th>{t("inspect.type")}</th><th>{t("inspect.place")}</th><th>{t("inspect.waiting")}</th>
                  <th>{t("inspect.cleanedBy")}</th><th style={{ textAlign: "right" }}>{t("inspect.actions")}</th></tr></thead>
                <tbody>
                  {queue.rooms.map((r) => (
                    <tr key={r.id}>
                      <td><span className="row-name">{r.number}</span></td>
                      <td data-label={t("inspect.type")}>{r.roomTypeName}</td>
                      <td data-label={t("inspect.place")}>{place(r)}</td>
                      <td data-label={t("inspect.waiting")}>{ago(r.since, now)}</td>
                      <td data-label={t("inspect.cleanedBy")}>{r.cleanedBy ?? "—"}</td>
                      <td className="actions">
                        <button type="button" disabled={busy} aria-label={t("inspect.passRoom", { number: r.number })}
                                onClick={() => void tap(r, "INSPECTED")}>{t("inspect.pass")}</button>
                        <button type="button" className="btn-outline" disabled={busy} aria-label={t("inspect.failRoom", { number: r.number })}
                                onClick={() => void tap(r, "DIRTY", t("inspect.reason", { number: r.number }))}>{t("inspect.fail")}</button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
    </section>
  );
}
