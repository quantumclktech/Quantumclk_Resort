// Owner preview (2.2-P1). Tiles from the 2.9 plan §2.6: occupancy / ADR / RevPAR trend, revenue by category month to
// date vs last month, outstanding and ageing, members active/new, OTA share. Each KPI shows how it is worked out
// (D-296, definitions 2.9 §2.3, to be confirmed with the client: Q-117). Phone-friendly (D-295): the grid stacks.
// The real dashboard arrives with 2.9-P6 from the reporting read models; nothing here is calculated from bookings.
import { Hourglass, LineChart, PieChart, ReceiptIndianRupee, Users } from "lucide-react";
import { rupees } from "./labels";
import type { OwnerData } from "./types";
import { BarList, Card, ListCard, StatRow, StatTile, TrendChart } from "./widgets";

const AGE_TONE = ["info", "warn", "warn", "bad"] as const;
const change = (now: number, before: number) => {
  const p = Math.round(((now - before) / before) * 100);
  return p === 0 ? "0%" : `${p > 0 ? "+" : "−"}${Math.abs(p)}%`;
};

export function OwnerPreview({ data }: { data: OwnerData }) {
  const y = data.trend[data.trend.length - 1];
  const mtd = data.revenue.reduce((s, r) => s + r.monthToDate, 0);
  const before = data.revenue.reduce((s, r) => s + r.lastMonthSameDays, 0);
  return (
    <div className="owner-preview">
      <p className="preview-date">{data.asOf}</p>
      <StatRow label="Yesterday">
        <StatTile label="Occupancy" value={`${y.occupancy}%`} hint="Rooms sold ÷ (rooms − out of order); to be confirmed" />
        <StatTile label="ADR" value={rupees(y.adr)} hint="Room revenue ÷ paid room nights; to be confirmed" />
        <StatTile label="RevPAR" value={rupees(y.revpar)} hint="Room revenue ÷ rooms available; to be confirmed" />
        <StatTile label="Revenue, month to date" value={rupees(mtd)} hint={`${change(mtd, before)} vs last month, without taxes`} />
      </StatRow>

      <div className="preview-grid">
        <div className="preview-wide">
          <Card title="Occupancy, last 14 days" icon={<LineChart size={18} aria-hidden="true" />}>
            <TrendChart label="Daily occupancy, ADR and RevPAR" rows={data.trend} max={100}
              series={[
                { header: "Occupancy", value: (r) => r.occupancy, format: (v) => `${v}%` },
                { header: "ADR", value: (r) => r.adr, format: rupees },
                { header: "RevPAR", value: (r) => r.revpar, format: rupees },
              ]} />
          </Card>
        </div>
        <div className="preview-wide">
          <ListCard title="Revenue by category, month to date" icon={<ReceiptIndianRupee size={18} aria-hidden="true" />}
            rows={data.revenue} rowKey={(r) => r.category}
            columns={[
              { header: "Category", cell: (r) => r.category },
              { header: "This month", cell: (r) => rupees(r.monthToDate), align: "right" },
              { header: "Last month, same days", cell: (r) => rupees(r.lastMonthSameDays), align: "right" },
              { header: "Change", cell: (r) => change(r.monthToDate, r.lastMonthSameDays), align: "right" },
            ]} />
        </div>
        <Card title="Outstanding by age" icon={<Hourglass size={18} aria-hidden="true" />}>
          <BarList label="Outstanding by age" format={rupees}
            items={data.ageing.map((a, i) => ({ label: a.bucket, value: a.amount, tone: AGE_TONE[i] }))} />
        </Card>
        <Card title="Members" icon={<Users size={18} aria-hidden="true" />}>
          <dl className="owner-members">
            <div><dt>Active</dt><dd>{data.members.active}</dd></div>
            <div><dt>New this month</dt><dd>{data.members.newThisMonth}</dd></div>
            <div><dt>Renewals due in 30 days</dt><dd>{data.members.renewalsDue30Days}</dd></div>
          </dl>
        </Card>
        <Card title="Room nights by source, this month" icon={<PieChart size={18} aria-hidden="true" />}>
          <BarList label="Room nights by source" max={100} format={(v) => `${v}%`}
            items={data.sourceShare.map((s) => ({ label: s.source, value: s.percent, tone: s.source.startsWith("OTA") ? "warn" : "info" }))} />
        </Card>
      </div>
    </div>
  );
}
