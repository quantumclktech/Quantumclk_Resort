// Housekeeper preview (2.2-P1): "My tasks (phone)" from the 2.4 plan §4.3: priority order (URGENT, HIGH, NORMAL,
// §4.1), Start / Finish, checklist, minibar entry, found item, report issue. The real screen arrives with 2.3-M5.
import { TASK_TYPE, ZONE } from "./labels";
import type { HkPriority, MyTasksData, Tone } from "./types";
import { Pill, useNotConnected } from "./widgets";

const PRIORITY: Record<HkPriority, [Tone, string, number]> = {
  URGENT: ["bad", "Urgent", 0], HIGH: ["warn", "High", 1], NORMAL: ["neutral", "Normal", 2],
};

export function HousekeeperPreview({ data }: { data: MyTasksData }) {
  const [press, note] = useNotConnected();
  const tasks = [...data.tasks].sort((a, b) => PRIORITY[a.priority][2] - PRIORITY[b.priority][2]);
  return (
    <div className="phone-frame">
      <p className="preview-date">Signed in as {data.name} · {tasks.length} tasks today</p>
      {note}
      <ul className="task-list" aria-label="My tasks">
        {tasks.map((t) => (
          <li key={t.id} className={`task-card tone-${PRIORITY[t.priority][0]}`}>
            <div className="task-head">
              <strong>Room {t.room}</strong>
              <Pill tone={PRIORITY[t.priority][0]}>{PRIORITY[t.priority][1]}</Pill>
            </div>
            <span className="cell-sub">{TASK_TYPE[t.type]} · {ZONE[t.zone]}</span>
            {t.note && <span className="task-note">{t.note}</span>}
            {t.checklist && (
              <span className="task-progress" aria-label={`Checklist ${t.checklist.done} of ${t.checklist.total}`}>
                <span className="bar-track"><span className="bar-fill tone-info" style={{ width: `${Math.round((t.checklist.done / t.checklist.total) * 100)}%` }} /></span>
                Checklist {t.checklist.done}/{t.checklist.total}
              </span>
            )}
            <div className="task-actions">
              {t.status === "ASSIGNED"
                ? <button type="button" onClick={() => press(`Start room ${t.room}`)}>Start</button>
                : <button type="button" onClick={() => press(`Finish room ${t.room}`)}>Finish</button>}
              {t.status === "IN_PROGRESS" && <>
                <button type="button" className="btn-secondary" onClick={() => press("Minibar")}>Minibar</button>
                <button type="button" className="btn-secondary" onClick={() => press("Found item")}>Found item</button>
              </>}
              <button type="button" className="btn-secondary" onClick={() => press("Report issue")}>Report issue</button>
            </div>
          </li>
        ))}
      </ul>
    </div>
  );
}
