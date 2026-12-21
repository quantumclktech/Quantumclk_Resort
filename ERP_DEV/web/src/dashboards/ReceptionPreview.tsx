// Reception / front desk preview (2.2-P1). Layout from the 2.4 plan §3.9: today strip, arrivals, in-house guests,
// alerts, quick actions. The real screen arrives with 2.1-A5 and reads the same FrontDeskData from the API.
import { BedDouble, CalendarCheck, Bell } from "lucide-react";
import type { FrontDeskData, Tone } from "./types";
import { AlertList, Card, ListCard, Pill, PreviewActions, StatRow, StatTile } from "./widgets";

const ROOM_TONE: Record<string, Tone> = { READY: "ok", CLEANING: "info", DIRTY: "warn" };
const ROOM_LABEL: Record<string, string> = { READY: "Ready", CLEANING: "Cleaning", DIRTY: "Dirty" };
const SOURCE_LABEL: Record<string, string> = { DIRECT: "Direct", OTA: "OTA", WALK_IN: "Walk-in", MEMBER: "Member" };
const ALERT_TONE: Record<FrontDeskData["alerts"][number]["kind"], Tone> = {
  ROOM_READY: "ok", NEEDS_REASSIGNMENT: "warn", SETTLEMENT_PENDING: "info", OVERBOOKED: "bad",
};

export function ReceptionPreview({ data }: { data: FrontDeskData }) {
  const t = data.today;
  return (
    <>
      <p className="preview-date">Business date: {data.businessDate}</p>
      <StatRow label="Today">
        <StatTile label="Arrivals" value={t.arrivals.total} hint={`${t.arrivals.assigned} assigned · ${t.arrivals.unassigned} unassigned · ${t.arrivals.ready} ready`} />
        <StatTile label="In-house" value={t.inHouse} />
        <StatTile label="Departures" value={t.departures} hint={`${t.lateDueOuts} late`} />
        <StatTile label="Waiting in lobby" value={t.waiting} tone={t.waiting > 0 ? "warn" : undefined} />
        <StatTile label="Rooms ready" value={t.roomsReady} tone="ok" />
      </StatRow>

      <PreviewActions actions={["New booking", "Walk-in", "Check in", "Check out", "Find a guest"]} />

      <div className="preview-grid">
        <div className="preview-wide">
          <ListCard
            title="Arrivals today"
            icon={<CalendarCheck size={18} aria-hidden="true" />}
            rows={data.arrivals}
            rowKey={(a) => a.booking}
            columns={[
              { header: "Guest", cell: (a) => <>{a.guest}{a.vip && <span className="vip-tag">VIP</span>}</> },
              { header: "Booking", cell: (a) => a.booking },
              { header: "Room type", cell: (a) => a.roomType },
              { header: "Room", cell: (a) => a.room
                  ? <>{a.room.number} <Pill tone={ROOM_TONE[a.room.status]}>{ROOM_LABEL[a.room.status]}</Pill></>
                  : <Pill tone="warn">Not assigned</Pill> },
              { header: "Source", cell: (a) => a.sourceName ?? SOURCE_LABEL[a.source] },
              { header: "ETA", cell: (a) => a.eta, align: "right" },
            ]}
          />
        </div>
        <Card title="Alerts" icon={<Bell size={18} aria-hidden="true" />}>
          <AlertList label="Alerts" items={data.alerts.map((a) => ({ tone: ALERT_TONE[a.kind], text: a.text, ref: a.ref }))} />
        </Card>
        <ListCard
          title="In-house guests"
          icon={<BedDouble size={18} aria-hidden="true" />}
          rows={data.inHouse}
          rowKey={(g) => g.room}
          columns={[
            { header: "Room", cell: (g) => g.room },
            { header: "Guest", cell: (g) => g.guest },
            { header: "Leaves", cell: (g) => g.nightsLeft === 0 ? <Pill tone="warn">Today</Pill> : g.departure, align: "right" },
          ]}
        />
      </div>
    </>
  );
}
