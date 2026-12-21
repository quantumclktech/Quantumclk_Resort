// Reservations Manager preview (2.2-P1). Content from 2.1-B5 (OTA dashboard: channels, sync status, failed jobs,
// review) and ADR-007 §3 (rate plans waiting for the GM). The real screen arrives with 2.1-A3.
import { BadgeIndianRupee, CalendarRange, RadioTower, TrendingUp } from "lucide-react";
import { rupees } from "./labels";
import type { ReservationsData, Tone } from "./types";
import { BarList, Card, ListCard, Pill, PreviewActions, StatRow, StatTile } from "./widgets";

const CHANNEL: Record<ReservationsData["channels"][number]["status"], [Tone, string]> = {
  HEALTHY: ["ok", "Healthy"], FAILED: ["bad", "Failed"], NEEDS_REVIEW: ["warn", "Needs review"],
};
const pct = (sold: number, available: number) => Math.round((sold / available) * 100);

export function ReservationsPreview({ data }: { data: ReservationsData }) {
  const week = data.occupancy.slice(0, 7);
  const weekPct = pct(week.reduce((s, d) => s + d.sold, 0), week.reduce((s, d) => s + d.available, 0));
  const soldOut = data.occupancy.filter((d) => d.sold >= d.available).length;
  const failed = data.channels.reduce((s, c) => s + c.failedJobs, 0);
  const review = data.channels.reduce((s, c) => s + c.needsReview, 0);
  return (
    <>
      <StatRow label="Summary">
        <StatTile label="Occupancy, next 7 days" value={`${weekPct}%`} />
        <StatTile label="Sold-out days (14)" value={soldOut} tone={soldOut ? "warn" : undefined} />
        <StatTile label="Rate changes for the GM" value={data.ratePlans.length} />
        <StatTile label="Failed channel jobs" value={failed} tone={failed ? "bad" : "ok"} hint={`${review} bookings to review`} />
      </StatRow>

      <PreviewActions actions={["Open availability", "Stop sell", "New rate plan", "Retry failed jobs"]} />

      <div className="preview-grid">
        <div className="preview-wide">
          <Card title="Occupancy, next 14 days" icon={<CalendarRange size={18} aria-hidden="true" />}>
            <BarList label="Occupancy, next 14 days" max={100} format={(v) => `${v}%`}
              items={data.occupancy.map((d) => {
                const v = pct(d.sold, d.available);
                return { label: d.day, value: v, tone: v >= 100 ? "bad" : v >= 85 ? "warn" : "info" };
              })} />
          </Card>
        </div>
        <ListCard title="Rate plans waiting for the GM" icon={<BadgeIndianRupee size={18} aria-hidden="true" />}
          rows={data.ratePlans} rowKey={(r) => r.plan + r.roomType}
          columns={[
            { header: "Plan", cell: (r) => <>{r.plan}<span className="cell-sub">{r.roomType} · from {r.from}</span></> },
            { header: "Now", cell: (r) => rupees(r.current), align: "right" },
            { header: "Proposed", cell: (r) => rupees(r.proposed), align: "right" },
            { header: "Asked by", cell: (r) => r.requestedBy },
          ]} />
        <ListCard title="OTA channels" icon={<RadioTower size={18} aria-hidden="true" />}
          rows={data.channels} rowKey={(c) => c.channel}
          columns={[
            { header: "Channel", cell: (c) => c.channel },
            { header: "Sync", cell: (c) => <Pill tone={CHANNEL[c.status][0]}>{CHANNEL[c.status][1]}</Pill> },
            { header: "Last push", cell: (c) => c.lastPush },
            { header: "Failed", cell: (c) => c.failedJobs, align: "right" },
            { header: "Review", cell: (c) => c.needsReview, align: "right" },
          ]} />
        <Card title="Pickup by source, last 7 days" icon={<TrendingUp size={18} aria-hidden="true" />}>
          <BarList label="Pickup by source" items={data.pickup.map((p) => ({ label: p.source, value: p.bookings }))} />
        </Card>
      </div>
    </>
  );
}
