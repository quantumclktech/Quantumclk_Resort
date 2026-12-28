// Room status words, the housekeeping status change and the status history, shared by the room list, the board and the
// housekeeping screens (2.3-M3 plan §3.7, D-467…D-471; 2.3-M5). The words live in i18n/en.json.
import { useEffect, useRef, useState } from "react";
import { Radio, RefreshCw } from "lucide-react";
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
export async function postStatus(request: Request, room: StatusTarget, to: string, reasonRequired: boolean,
  question = t("action.reason", { number: room.number, state: word("state", to) })):
  Promise<{ ok: boolean; stale: boolean; text: string } | null> {
  let note: string | undefined;
  if (reasonRequired) {
    note = window.prompt(question)?.trim();
    if (!note) return null;
  }
  try {
    await request(`/api/v1/rooms/${room.id}/status`, { method: "POST",
      body: JSON.stringify({ dimension: "HOUSEKEEPING", to, expectedVersion: room.statusVersion, ...(note ? { note } : {}) }) });
    return { ok: true, stale: false, text: t("action.done", { number: room.number, state: word("state", to) }) };
  } catch (e) {
    return { ok: false, stale: e instanceof ApiError && e.body?.code === "STALE", text: e instanceof TypeError ? t("action.noConnection") : errorText(e) };   // TypeError: fetch got no answer
  }
}

/** How long ago, in words short enough for a tile. */
export function ago(since: string, now: number): string {
  const minutes = Math.floor((now - Date.parse(since)) / 60_000);
  if (minutes < 1) return t("ago.now");
  if (minutes < 60) return t("ago.minutes", { n: minutes });
  if (minutes < 48 * 60) return t("ago.hours", { n: Math.floor(minutes / 60) });
  return t("ago.days", { n: Math.floor(minutes / 1440) });
}

/** The time, moving on every half minute, for "waiting 40 min". */
export function useNow(): number {
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    const clock = setInterval(() => setNow(Date.now()), 30_000);
    return () => clearInterval(clock);
  }, []);
  return now;
}

/** Whether the screen is live or loading every 15 s (D-479). */
export function LivePill({ live }: { live: boolean }) {
  const Icon = live ? Radio : RefreshCw;
  return <span className={`status-pill tone-${live ? "ok" : "neutral"}`}><Icon size={14} aria-hidden="true" />{t(live ? "board.live" : "board.polling")}</span>;
}

/** How long the buttons stay off after a change went through. */
const SETTLE_MS = 700;
/** How long "Room C1: Cleaning" shows; a refusal stays until the next tap. */
const SHOW_MS = 5_000;

/**
 * Status buttons in a list whose rows move: after a change another button takes the tapped one's place, so all of them
 * stay off for a moment and a double tap can't finish a room just started, or pass the next one unseen.
 */
export function useStatusTap(request: Request, load: () => void) {
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null);
  const settle = useRef<ReturnType<typeof setTimeout>>(undefined);
  const hide = useRef<ReturnType<typeof setTimeout>>(undefined);
  useEffect(() => () => { clearTimeout(settle.current); clearTimeout(hide.current); }, []);
  /** With a question, the user must answer it (the reason) first. */
  async function tap(room: StatusTarget, to: string, question?: string) {
    clearTimeout(hide.current);
    setBusy(true); setMessage(null);
    const result = await postStatus(request, room, to, question !== undefined, question);
    if (!result) return setBusy(false);
    setMessage(result);
    if (result.ok || result.stale) load();
    if (result.ok) hide.current = setTimeout(() => setMessage(null), SHOW_MS);
    settle.current = setTimeout(() => setBusy(false), SETTLE_MS);
  }
  return { busy, message, tap };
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
