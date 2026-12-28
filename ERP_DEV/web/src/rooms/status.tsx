// Room status words, the housekeeping status change and the status history, shared by the room list, the board and the
// housekeeping screens (2.3-M3 plan §3.7, D-467…D-471; 2.3-M5). The words live in i18n/en.json.
import { useEffect, useState } from "react";
import { ApiError } from "../api";
import { t, word } from "../i18n";
import { errorText, type Request } from "./shared";

/** Every derived room status with a tone for its colour; the words always show, never colour alone. */
export const TONE: Record<string, string> = { READY: "ok", VC: "info", VD: "warn", OC: "neutral", OD: "neutral", OOS: "bad", OOO: "bad" };
export const ROOM_STATUSES = Object.keys(TONE);

export interface StatusTarget { id: string; number: string; statusVersion: number }

/**
 * A housekeeping status change with the version the user saw; asks for the reason first when one is needed. Returns what
 * to tell the user (stale: someone changed the room first, load it again), or null when they cancelled.
 */
export async function postStatus(request: Request, room: StatusTarget, to: string, reasonRequired: boolean):
  Promise<{ ok: boolean; stale: boolean; text: string } | null> {
  let note: string | undefined;
  if (reasonRequired) {
    note = window.prompt(t("action.reason", { number: room.number, state: word("state", to) }))?.trim();
    if (!note) return null;
  }
  try {
    await request(`/api/v1/rooms/${room.id}/status`, { method: "POST",
      body: JSON.stringify({ dimension: "HOUSEKEEPING", to, expectedVersion: room.statusVersion, ...(note ? { note } : {}) }) });
    return { ok: true, stale: false, text: t("action.done", { number: room.number, state: word("state", to) }) };
  } catch (e) {
    return { ok: false, stale: e instanceof ApiError && e.body?.code === "STALE", text: errorText(e) };
  }
}

interface HistoryEntry {
  id: string; dimension: string; from: string; to: string; derivedBefore: string; derivedAfter: string; source: string;
  override: boolean; reasonCode: string | null; note: string | null; actor: string; at: string;
}

/** The room's last 20 status changes, newest first (append-only on the server); read again when the status changes. */
export function StatusHistory({ room, request }: { room: { id: string; statusVersion: number }; request: Request }) {
  const [items, setItems] = useState<HistoryEntry[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    let old = false;
    request<HistoryEntry[]>(`/api/v1/rooms/${room.id}/status-history?limit=20`).then(
      (h) => { if (!old) { setItems(h); setError(null); } }, (e) => { if (!old) setError(errorText(e)); });
    return () => { old = true; };
  }, [request, room.id, room.statusVersion]);
  return (
    <section className="room-history" aria-label={t("history.title")}>
      <h3>{t("history.title")}</h3>
      {error ? <p role="alert">{error}</p> : !items ? <p>{t("common.loading")}</p> : items.length === 0 ? <p className="is-empty">{t("history.none")}</p> : (
        <ul aria-label={t("history.title")}>
          {items.map((h) => (
            <li key={h.id}>
              <strong>{word("state", h.from)} → {word("state", h.to)}</strong>{h.override && <span className="row-sub"> {t("history.override")}</span>}
              {h.note && <span> · {h.note}</span>}
              <span className="row-sub"> · {h.actor} · {new Date(h.at).toLocaleString()}</span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
