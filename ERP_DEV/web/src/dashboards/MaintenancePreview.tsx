// Maintenance technician preview (2.2-P1): "My tickets" phone view from the 2.8 plan §2.2, ticket fields from §2.1
// (number, P1–P4 priority, category, location, resolution target, ON_HOLD pauses the clock). Start / Hold / Resolve.
// The real screen arrives with 2.8-O2 (tickets) and O3 (technician view).
import type { MyTicketsData, TicketPriority, Tone } from "./types";
import { Pill, useNotConnected } from "./widgets";

const PRIORITY: Record<TicketPriority, [Tone, string]> = {
  P1: ["bad", "P1 Urgent"], P2: ["warn", "P2 High"], P3: ["info", "P3 Normal"], P4: ["neutral", "P4 Low"],
};
const STATUS: Record<MyTicketsData["tickets"][number]["status"], string> = {
  ASSIGNED: "Assigned", IN_PROGRESS: "In progress", ON_HOLD: "On hold",
};

export function MaintenancePreview({ data }: { data: MyTicketsData }) {
  const [press, note] = useNotConnected();
  const tickets = [...data.tickets].sort((a, b) => a.priority.localeCompare(b.priority));
  return (
    <div className="phone-frame">
      <p className="preview-date">Signed in as {data.name} · {data.department} · {tickets.length} open tickets</p>
      {note}
      <ul className="task-list" aria-label="My tickets">
        {tickets.map((t) => (
          <li key={t.number} className={`task-card tone-${PRIORITY[t.priority][0]}`}>
            <div className="task-head">
              <strong>{t.location}</strong>
              <Pill tone={PRIORITY[t.priority][0]}>{PRIORITY[t.priority][1]}</Pill>
            </div>
            <span className="cell-sub">{t.number} · {t.category} · {STATUS[t.status]}</span>
            <span className="task-note">{t.summary}</span>
            <span className={`ticket-due${t.overdue ? " is-overdue" : ""}`}>
              {t.status === "ON_HOLD" ? `Clock paused: ${t.holdReason}` : `Resolve by ${t.resolveBy}${t.overdue ? " · overdue" : ""}`}
            </span>
            <div className="task-actions">
              {t.status === "IN_PROGRESS"
                ? <button type="button" onClick={() => press(`Resolve ${t.number}`)}>Resolve</button>
                : <button type="button" onClick={() => press(`Start ${t.number}`)}>{t.status === "ON_HOLD" ? "Resume" : "Start"}</button>}
              {t.status !== "ON_HOLD" && <button type="button" className="btn-secondary" onClick={() => press(`Hold ${t.number}`)}>Hold</button>}
              <button type="button" className="btn-secondary" onClick={() => press("Add photo")}>Add photo</button>
            </div>
          </li>
        ))}
      </ul>
    </div>
  );
}
