// The live room board and its room drawer (SOW §19 "Live room status"; 2.3-M5 plan §3.1, §3.2, §3.6; D-478, D-479, D-240).
// Tiles by zone and floor, counts that filter, changes from other people within about a second (live.ts). rooms.read to
// look; the drawer offers the changes the server allows this user, and Block with rooms.block. Text: i18n/en.json.
import { useCallback, useEffect, useRef, useState, type ComponentType } from "react";
import { Ban, Brush, CircleCheck, LayoutGrid, Radio, RefreshCw, Sparkles, UserRound, UserRoundX, Wrench } from "lucide-react";
import { ApiError, ForbiddenError } from "../api";
import { t, word } from "../i18n";
import { usePermission } from "../permissions";
import { BlockForm, RoomBlocks } from "./Blocks";
import { day } from "./dates";
import { POLL_MS, useLive, type StreamEvent } from "./live";
import { ROOM_STATUSES, StatusHistory, TONE, postStatus } from "./status";
import { Drawer, errorText, type Request } from "./shared";

export interface Tile {
  id: string; number: string; roomTypeId: string; roomTypeName: string; zoneId: string; zoneName: string; floor: string | null;
  roomStatus: string; occupancy: string; housekeeping: string; service: string; statusVersion: number;
  allowedChanges: { to: string; reasonRequired: boolean }[]; blockedUntil: string | null; since: string;
  nextBlock: { kind: string; from: string; to: string } | null;
}

const ICON: Record<string, ComponentType<{ size?: number }>> = {
  READY: CircleCheck, VC: Sparkles, VD: Brush, OC: UserRound, OD: UserRoundX, OOS: Ban, OOO: Wrench,
};

/** How long ago, in words short enough for a tile. */
function ago(since: string, now: number): string {
  const minutes = Math.floor((now - Date.parse(since)) / 60_000);
  if (minutes < 1) return t("ago.now");
  if (minutes < 60) return t("ago.minutes", { n: minutes });
  if (minutes < 48 * 60) return t("ago.hours", { n: Math.floor(minutes / 60) });
  return t("ago.days", { n: Math.floor(minutes / 1440) });
}

/** The rooms on the board, kept up to date. */
function useBoard(request: Request) {
  const [tiles, setTiles] = useState<Tile[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const shown = useRef<Tile[]>([]);
  const newest = useRef(0);
  /** Events that arrived while a load is on its way: its answer may be older than they are, so they go on top. */
  const late = useRef<StreamEvent[] | null>(null);
  const again = useRef<ReturnType<typeof setTimeout>>(undefined);
  const put = (next: Tile[]) => { shown.current = next; setTiles(next); };

  const load = useCallback(() => {
    const mine = ++newest.current;
    late.current = [];
    clearTimeout(again.current);
    request<{ rooms: Tile[] }>("/api/v1/rooms/board").then((b) => {
      if (mine !== newest.current) return;   // a later load answers for this one
      const missed = late.current ?? [];
      late.current = null;
      put(b.rooms);
      setError(null);
      missed.forEach((e) => apply.current(e));
    }, (e) => {
      if (mine !== newest.current) return;
      late.current = null;
      setError(e instanceof ApiError || e instanceof ForbiddenError ? errorText(e) : t("common.noConnection"));
      again.current = setTimeout(load, POLL_MS);   // also while the stream is open, when nothing else would load again
    });
  }, [request]);

  const apply = useRef<(e: StreamEvent) => void>(() => {});
  useEffect(() => {
    apply.current = (e) => {
      if (late.current) late.current.push(e);
      const room = e.data as Tile;
      if (e.name === "removed") put(shown.current.filter((x) => x.id !== room.id));
      if (e.name !== "room") return;
      const old = shown.current.find((x) => x.id === room.id);
      if (old && old.zoneId === room.zoneId && old.floor === room.floor && old.number === room.number) {
        put(shown.current.map((x) => (x.id === room.id ? room : x)));
      } else if (!late.current) load();   // new or moved: the server knows its place in the order
    };
  }, [load]);

  useEffect(() => {
    load();
    return () => { newest.current++; clearTimeout(again.current); };   // an answer still on its way is ignored
  }, [load]);
  const live = useLive(request, load, useCallback((e: StreamEvent) => apply.current(e), []));
  return { tiles, error, live, load };
}

export function Board({ request, onChanged }: { request: Request; onChanged: () => void }) {
  const { tiles, error, live, load } = useBoard(request);
  const [type, setType] = useState("");
  const [zone, setZone] = useState("");
  const [floor, setFloor] = useState("");
  const [status, setStatus] = useState("");
  const [open, setOpen] = useState<string | null>(null);
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    const clock = setInterval(() => setNow(Date.now()), 30_000);
    return () => clearInterval(clock);
  }, []);

  if (!tiles) return error ? <p role="alert" className="erp-notice">{error}</p> : <p>{t("common.loading")}</p>;

  const options = (id: (x: Tile) => string | null, name: (x: Tile) => string) =>
    [...new Map(tiles.filter((x) => id(x)).map((x) => [id(x)!, name(x)]))].map(([k, v]) => <option key={k} value={k}>{v}</option>);
  const inPlace = tiles.filter((x) => (!type || x.roomTypeId === type) && (!zone || x.zoneId === zone) && (!floor || x.floor === floor));
  const groups = new Map<string, { name: string; rooms: Tile[] }>();
  for (const x of inPlace.filter((r) => !status || r.roomStatus === status)) {
    const key = `${x.zoneId}/${x.floor ?? ""}`;
    if (!groups.has(key)) groups.set(key, { name: x.floor ? `${x.zoneName} · ${t("board.floorName", { floor: x.floor })}` : x.zoneName, rooms: [] });
    groups.get(key)!.rooms.push(x);
  }
  const selected = tiles.find((x) => x.id === open);

  return (
    <section className="table-card board" aria-label={t("board.title")}>
      <div className="table-header-bar">
        <div className="table-title-group"><LayoutGrid size={18} aria-hidden="true" /><h2>{t("board.title")}</h2></div>
        <span className={`status-pill tone-${live ? "ok" : "neutral"}`}>
          {live ? <Radio size={14} aria-hidden="true" /> : <RefreshCw size={14} aria-hidden="true" />}{live ? t("board.live") : t("board.polling")}
        </span>
      </div>
      {error && <p role="alert" className="erp-notice">{error}</p>}
      <div className="board-counts" role="group" aria-label={t("board.counts")}>
        <button type="button" aria-pressed={!status} onClick={() => setStatus("")}><strong>{inPlace.length}</strong> {t("common.all")}</button>
        {ROOM_STATUSES.map((s) => (
          <button key={s} type="button" className={`tone-${TONE[s]}`} aria-pressed={status === s} onClick={() => setStatus(status === s ? "" : s)}>
            <strong>{inPlace.filter((x) => x.roomStatus === s).length}</strong> {word("status", s)}
          </button>
        ))}
      </div>
      <div className="mem-filters">
        <label>{t("board.type")}
          <select value={type} onChange={(e) => setType(e.target.value)}>
            <option value="">{t("common.all")}</option>{options((x) => x.roomTypeId, (x) => x.roomTypeName)}
          </select>
        </label>
        <label>{t("board.zone")}
          <select value={zone} onChange={(e) => setZone(e.target.value)}>
            <option value="">{t("common.all")}</option>{options((x) => x.zoneId, (x) => x.zoneName)}
          </select>
        </label>
        <label>{t("board.floor")}
          <select value={floor} onChange={(e) => setFloor(e.target.value)}>
            <option value="">{t("common.all")}</option>{options((x) => x.floor, (x) => x.floor!)}
          </select>
        </label>
      </div>
      {groups.size === 0 && <p className="is-empty">{t("board.none")}</p>}
      {[...groups].map(([key, g]) => (
        <div key={key} className="board-group">
          <h3>{g.name}</h3>
          <div className="board-tiles">{g.rooms.map((x) => <RoomTile key={x.id} room={x} now={now} onOpen={() => setOpen(x.id)} />)}</div>
        </div>
      ))}
      {selected && <RoomDrawer key={selected.id} room={selected} now={now} request={request} onClose={() => setOpen(null)}
                               onChanged={() => { load(); onChanged(); }} />}
    </section>
  );
}

function RoomTile({ room, now, onOpen }: { room: Tile; now: number; onOpen: () => void }) {
  const Icon = ICON[room.roomStatus] ?? CircleCheck;
  const time = ago(room.since, now);
  const badge = room.blockedUntil && room.service !== "IN_SERVICE" ? t("board.until", { date: day(room.blockedUntil) })
    : room.service === "IN_SERVICE" && room.housekeeping === "CLEANING" ? t("board.cleaning", { time })
      : room.roomStatus === "VC" || room.roomStatus === "VD" ? t("board.waiting", { time }) : null;
  return (
    <button type="button" className={`board-tile tone-${TONE[room.roomStatus] ?? "neutral"}`} onClick={onOpen}>
      <strong className="board-number">{room.number}</strong>{" "}
      <span className="board-status"><Icon size={16} aria-hidden="true" />{word("status", room.roomStatus)}</span>{" "}
      <span className="board-type">{room.roomTypeName}</span>{" "}
      {badge && <span className="board-badge">{badge}</span>}{" "}
      {room.nextBlock && <span className="board-badge">{t("board.nextBlock", { date: day(room.nextBlock.from) })}</span>}
    </button>
  );
}

function RoomDrawer({ room, now, request, onClose, onChanged }: {
  room: Tile; now: number; request: Request; onClose: () => void; onChanged: () => void;
}) {
  const canBlock = usePermission("rooms.block");
  const [blocking, setBlocking] = useState(false);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<{ ok: boolean; text: string } | null>(null);
  const [counts, setCounts] = useState<{ last30: number; last90: number; upcoming: number } | null>(null);
  const [saved, setSaved] = useState(0);
  // The room's blocks are read again when this user blocks it, or when the board shows another block than before.
  const blocks = [saved, room.service, room.blockedUntil, room.nextBlock?.from, room.nextBlock?.to].join("|");
  useEffect(() => {
    let old = false;
    request<{ last30: number; last90: number; upcoming: number }>(`/api/v1/rooms/${room.id}/blocks-summary`).then(
      (c) => { if (!old) setCounts(c); }, () => { if (!old) setCounts(null); });
    return () => { old = true; };
  }, [request, room.id, blocks]);

  async function change(to: string, reasonRequired: boolean) {
    setBusy(true); setMessage(null);
    const result = await postStatus(request, room, to, reasonRequired);
    setBusy(false);
    if (!result) return;
    setMessage(result);
    if (result.ok || result.stale) onChanged();
  }

  if (blocking) {
    return <BlockForm room={room} request={request} onClose={() => setBlocking(false)}
                      onSaved={(text) => { setBlocking(false); setSaved(saved + 1); setMessage({ ok: true, text }); onChanged(); }} />;
  }
  return (
    <Drawer title={t("drawer.title", { number: room.number })} onClose={onClose}>
      {message && <p role={message.ok ? "status" : "alert"}>{message.text}</p>}
      <dl className="mem-details">
        <div><dt>{t("drawer.status")}</dt><dd>{word("status", room.roomStatus)}{room.blockedUntil && ` · ${t("board.until", { date: day(room.blockedUntil) })}`}</dd></div>
        <div><dt>{t("drawer.since")}</dt><dd>{ago(room.since, now)}</dd></div>
        <div><dt>{t("drawer.occupancy")}</dt><dd>{word("state", room.occupancy)}</dd></div>
        <div><dt>{t("drawer.housekeeping")}</dt><dd>{word("state", room.housekeeping)}</dd></div>
        <div><dt>{t("drawer.service")}</dt><dd>{word("state", room.service)}</dd></div>
        <div><dt>{t("board.type")}</dt><dd>{room.roomTypeName}</dd></div>
      </dl>
      {room.allowedChanges.length > 0 && (
        <div className="board-actions" role="group" aria-label={t("drawer.change")}>
          {room.allowedChanges.map((c) => (
            <button key={c.to} type="button" disabled={busy} onClick={() => void change(c.to, c.reasonRequired)}>{word("action", c.to)}</button>
          ))}
        </div>
      )}
      {canBlock && <button type="button" className="btn-outline" onClick={() => setBlocking(true)}>{t("drawer.block")}</button>}
      <StatusHistory room={room} request={request} />
      <RoomBlocks key={blocks} room={room} request={request} />
      {counts && <p className="row-sub">{t("drawer.blockCounts", counts)}</p>}
      <section className="room-history" aria-label={t("drawer.maintenance")}>
        <h3>{t("drawer.maintenance")}</h3>
        <p className="is-empty">{t("drawer.maintenanceLater")}</p>
      </section>
    </Drawer>
  );
}
