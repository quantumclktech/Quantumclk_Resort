// Spa / Facilities preview (2.2-P1). The spa appointment book (one column per therapist, rooms shown) from the 2.8
// plan §4, the facility board (status, hours, use against capacity) from §3.3, and a member verification result
// (2.7, §3.2 entry flow) with the loyalty-booklet spa benefits C13 and V14. The real screens arrive with 2.8-O8.
import { BadgeCheck, CalendarClock, Waves } from "lucide-react";
import type { SpaFacilitiesData, Tone } from "./types";
import { Card, ListCard, Pill, PreviewActions, StatRow, StatTile, Timeline } from "./widgets";

const APPT: Record<SpaFacilitiesData["therapists"][number]["appointments"][number]["status"], [Tone, string]> = {
  BOOKED: ["neutral", "Booked"], CONFIRMED: ["info", "Confirmed"], IN_PROGRESS: ["warn", "In progress"],
  COMPLETED: ["ok", "Completed"], NO_SHOW: ["bad", "No-show"],
};
const FACILITY: Record<SpaFacilitiesData["facilities"][number]["status"], [Tone, string]> = {
  OPEN: ["ok", "Open"], CLOSED: ["neutral", "Closed"], MAINTENANCE: ["bad", "Maintenance"],
};

export function SpaFacilitiesPreview({ data }: { data: SpaFacilitiesData }) {
  const appts = data.therapists.flatMap((t) => t.appointments);
  const open = data.facilities.filter((f) => f.status === "OPEN").length;
  const v = data.verification;
  return (
    <>
      <p className="preview-date">{data.businessDate}</p>
      <StatRow label="Summary">
        <StatTile label="Spa appointments today" value={appts.length} hint={`${appts.filter((a) => a.status === "COMPLETED").length} completed`} />
        <StatTile label="No-shows" value={appts.filter((a) => a.status === "NO_SHOW").length} tone="warn" />
        <StatTile label="Facilities open" value={`${open} of ${data.facilities.length}`} />
        <StatTile label="Facility check-ins today" value={data.facilities.reduce((s, f) => s + f.checkIns, 0)} />
      </StatRow>

      <PreviewActions actions={["New appointment", "Walk-in", "Facility check-in", "Verify member"]} />

      <div className="preview-grid">
        <div className="preview-wide">
          <Card title="Appointment book" icon={<CalendarClock size={18} aria-hidden="true" />}>
            <div className="appt-columns">
              {data.therapists.map((t) => (
                <div key={t.name} className="appt-column">
                  <h3>{t.name}</h3>
                  <Timeline label={`${t.name}'s appointments`} items={t.appointments.map((a) => ({
                    time: a.time, title: a.service, tone: APPT[a.status][0],
                    detail: `${a.guest} · ${a.room} · ${APPT[a.status][1]}`,
                  }))} />
                </div>
              ))}
            </div>
          </Card>
        </div>
        <div className="preview-wide">
          <ListCard title="Facilities today" icon={<Waves size={18} aria-hidden="true" />}
            rows={data.facilities} rowKey={(f) => f.name}
            columns={[
              { header: "Facility", cell: (f) => <>{f.name}{f.note && <span className="cell-sub">{f.note}</span>}</> },
              { header: "Status", cell: (f) => <Pill tone={FACILITY[f.status][0]}>{FACILITY[f.status][1]}</Pill> },
              { header: "Hours", cell: (f) => f.hours },
              { header: "Inside now", cell: (f) => `${f.inside} / ${f.capacity}`, align: "right" },
              { header: "Check-ins today", cell: (f) => f.checkIns, align: "right" },
            ]} />
        </div>
        <Card title="Member verification" icon={<BadgeCheck size={18} aria-hidden="true" />}>
          <div className="verify-result">
            <div className="task-head">
              <strong>{v.member}</strong>
              <Pill tone={v.status === "ACTIVE" ? "ok" : "bad"}>{v.status === "ACTIVE" ? "Active" : "Expired"}</Pill>
            </div>
            <span className="cell-sub">{v.tier} member · {v.number} · valid till {v.validTill}</span>
            <ul className="verify-benefits" aria-label="Spa benefits available">
              {v.benefits.map((b) => <li key={b.code}><strong>{b.code}</strong> {b.text}</li>)}
            </ul>
          </div>
        </Card>
      </div>
    </>
  );
}
