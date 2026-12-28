// The live room board and its room drawer (SOW §19 "Live room status"; 2.3-M5 plan §3.1, §3.2, §3.6; D-478, D-479, D-240).
// Tiles by zone and floor, counts that filter, changes from other people within about a second (live.ts). rooms.read to
// look; the drawer offers the changes the server allows this user, and Block with rooms.block. Text: i18n/en.json.
import { useEffect, useState, type ComponentType } from "react";
import { Ban, Brush, CircleCheck, LayoutGrid, Sparkles, UserRound, UserRoundX, Wrench } from "lucide-react";
import { t, word } from "../i18n";
import { usePermission } from "../permissions";
import { BlockForm, RoomBlocks } from "./Blocks";
import { day } from "./dates";
import { useLiveData, type StreamEvent } from "./live";
import { LivePill, ROOM_STATUSES, StatusHistory, TONE, ago, postStatus, useNow } from "./status";
import { Drawer, type Request } from "./shared";

export interface Tile {
  id: string; number: string; roomTypeId: string; roomTypeName: string; zoneId: string; zoneName: string; floor: string | null;
  roomStatus: string; occupancy: string; housekeeping: string; service: string; statusVersion: number;
  allowedChanges: { to: string; reasonRequired: boolean }[]; blockedUntil: string | null; since: string;
  nextBlock: { kind: string; from: string; to: string } | null;
}

const ICON: Record<string, ComponentType<{ size?: number }>> = {
  READY: CircleCheck, VC: Sparkles, VD: Brush, OC: UserRound, OD: UserRoundX, OOS: Ban, OOO: Wrench,
};

/** A changed room on the board; null: a new or moved room, whose place in the order only the server knows. */
function applyToBoard(board: { rooms: Tile[] }, e: StreamEvent): { rooms: Tile[] } | null {
  const room = e.data as Tile;
  if (e.name === "removed") return { rooms: board.rooms.filter((x) => x.id !== room.id) };
  if (e.name !== "room") return board;
  const old = board.rooms.find((x) => x.id === room.id);
  if (!old || old.zoneId !== room.zoneId || old.floor !== room.floor || old.number !== room.number) return null;
  return { rooms: board.rooms.map((x) => (x.id === room.id ? room : x)) };
}

export function Board({ request, onChanged }: { request: Request; onChanged: () => void }) {
  const { data, error, live, load } = useLiveData(request, "/api/v1/rooms/board", applyToBoard);
  const tiles = data?.rooms;
  const [type, setType] = useState("");
  const [zone, setZone] = useState("");
  const [floor, setFloor] = useState("");
  const [status, setStatus] = useState("");
  const [open, setOpen] = useState<string | null>(null);
  const now = useNow();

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
        <LivePill live={live} />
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
