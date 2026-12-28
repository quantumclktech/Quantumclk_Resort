// The blocks calendar (2.3-M5 plan §3.6; left over from M4, D-475): 14 days from today, a row per room with a block in
// them, a bar per block. Each bar is a button that says its room, kind, dates, reason and state in words.
import { useState } from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { t } from "../i18n";
import { KIND, REASON, STATE, type BlockView } from "./Blocks";
import { addDays, dateOf, dates, day, dayNumber, today } from "./dates";

const DAYS = 14;
const STEP = 7;

/** A block released early keeps its planned dates on the server; it ended on the day it was released. */
function lastDay(b: BlockView): string {
  const ended = b.state === "RELEASED" && b.endedAt ? dateOf(new Date(b.endedAt)) : b.to;
  return ended < b.to ? ended : b.to;
}

export function BlocksCalendar({ blocks, onOpen }: { blocks: BlockView[]; onOpen: (b: BlockView) => void }) {
  const [start, setStart] = useState(today);
  const end = addDays(start, DAYS - 1);
  const days = Array.from({ length: DAYS }, (_, i) => addDays(start, i));
  const rows = new Map<string, BlockView[]>();
  for (const b of blocks) {
    if (b.state === "CANCELLED" || b.from > end || lastDay(b) < start) continue;
    rows.set(b.number, [...(rows.get(b.number) ?? []), b]);
  }
  const numbers = [...rows.keys()].sort((a, b) => a.localeCompare(b, "en", { numeric: true }));

  return (
    <div className="cal">
      <div className="cal-nav">
        <button type="button" className="btn-outline" aria-label={t("calendar.earlier")} onClick={() => setStart(addDays(start, -STEP))}><ChevronLeft size={16} aria-hidden="true" /></button>
        <button type="button" className="btn-outline" onClick={() => setStart(today())}>{t("calendar.today")}</button>
        <button type="button" className="btn-outline" aria-label={t("calendar.later")} onClick={() => setStart(addDays(start, STEP))}><ChevronRight size={16} aria-hidden="true" /></button>
        <strong aria-live="polite">{day(start)} – {day(end)}</strong>
      </div>
      {numbers.length === 0 ? <p className="is-empty">{t("calendar.none")}</p> : (
        <div className="cal-scroll">
          <div className="cal-row cal-head" aria-hidden="true">
            <span />
            <div className="cal-days">{days.map((d) => <span key={d} className={d === today() ? "is-today" : undefined}>{day(d)}</span>)}</div>
          </div>
          <ul aria-label={t("calendar.label", { from: day(start), to: day(end) })}>
            {numbers.map((n) => (
              <li key={n} className="cal-row">
                <strong>{n}</strong>
                <div className="cal-days cal-bars">
                  {rows.get(n)!.map((b) => {
                    const first = Math.max(0, dayNumber(b.from) - dayNumber(start));
                    const last = Math.min(DAYS - 1, dayNumber(lastDay(b)) - dayNumber(start));
                    const text = `${KIND[b.kind] ?? b.kind}, ${dates({ from: b.from, to: lastDay(b) })}, ${REASON[b.reasonCode] ?? b.reasonCode}, ${STATE[b.state] ?? b.state}`;
                    return (
                      <button key={b.id} type="button" className={`cal-bar tone-${b.kind === "OOO" ? "bad" : "warn"}`} title={text}
                              aria-label={`${n}: ${text}`} style={{ gridColumn: `${first + 1} / span ${last - first + 1}` }} onClick={() => onOpen(b)}>
                        {KIND[b.kind] ?? b.kind}
                      </button>
                    );
                  })}
                </div>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
