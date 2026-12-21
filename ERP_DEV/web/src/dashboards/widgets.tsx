// Shared dashboard widgets (2.2-P1, D-437). Built on the existing design-system classes (.dash-figure, .table-card,
// .status-pill) so the real dashboards can reuse them when each role's unit connects live data. No chart library:
// bars are plain CSS widths (no new dependency, plan §Design).
import { useState, type ReactNode } from "react";
import type { Tone } from "./types";

/** One figure with a label and an optional line under it. */
export function StatTile({ label, value, hint, tone }: { label: string; value: ReactNode; hint?: string; tone?: Tone }) {
  return (
    <div className={`dash-figure${tone ? ` tile-${tone}` : ""}`}>
      <span className="dash-figure-label">{label}</span>
      <span className="dash-figure-value">{value}</span>
      {hint && <span className="tile-hint">{hint}</span>}
    </div>
  );
}

export function StatRow({ children, label }: { children: ReactNode; label: string }) {
  return <section className="dash-figures" aria-label={label}>{children}</section>;
}

/** A coloured pill, e.g. a room or task status. */
export function Pill({ tone = "neutral", children }: { tone?: Tone; children: ReactNode }) {
  return (
    <span className={`status-pill tone-${tone}`}>
      <span className="status-dot" aria-hidden="true" />
      {children}
    </span>
  );
}

/** A titled card holding a table. Columns render each row; the table carries the title as its name. */
export function ListCard<R>({ title, icon, rows, columns, rowKey, empty = "Nothing here." }: {
  title: string;
  icon?: ReactNode;
  rows: readonly R[];
  columns: { header: string; cell: (r: R) => ReactNode; align?: "right" }[];
  rowKey: (r: R) => string;
  empty?: string;
}) {
  return (
    <div className="table-card">
      <div className="table-header-bar">
        <div className="table-title-group">
          {icon}
          <h2>{title}</h2>
          <span className="count-badge">{rows.length}</span>
        </div>
      </div>
      {rows.length === 0 ? (
        <p className="card-empty">{empty}</p>
      ) : (
        <div className="table-container">
          <table aria-label={title}>
            <thead>
              <tr>{columns.map((c) => <th key={c.header} style={c.align ? { textAlign: c.align } : undefined}>{c.header}</th>)}</tr>
            </thead>
            <tbody>
              {rows.map((r) => (
                <tr key={rowKey(r)}>
                  {columns.map((c) => <td key={c.header} style={c.align ? { textAlign: c.align } : undefined}>{c.cell(r)}</td>)}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}

/** A plain card with a title, for lists and charts. It is a named region, so the title also labels it. */
export function Card({ title, icon, children }: { title: string; icon?: ReactNode; children: ReactNode }) {
  return (
    <section className="table-card preview-card" aria-label={title}>
      <div className="table-header-bar">
        <div className="table-title-group">{icon}<h2>{title}</h2></div>
      </div>
      <div className="preview-card-body">{children}</div>
    </section>
  );
}

/** Items needing attention, each with a tone. */
export function AlertList({ label, items }: { label: string; items: readonly { tone: Tone; text: string; ref?: string }[] }) {
  return (
    <ul className="alert-list" aria-label={label}>
      {items.map((a) => (
        <li key={a.text} className={`alert-item tone-${a.tone}`}>
          <span className="status-dot" aria-hidden="true" />
          <span>{a.text}</span>
          {a.ref && <span className="alert-ref">{a.ref}</span>}
        </li>
      ))}
    </ul>
  );
}

/** Horizontal bars: each value against the largest (or a given max). */
export function BarList({ label, items, max, format = String }: {
  label: string;
  items: readonly { label: string; value: number; tone?: Tone }[];
  max?: number;
  format?: (v: number) => string;
}) {
  const top = max ?? Math.max(1, ...items.map((i) => i.value));
  return (
    <ul className="bar-list" aria-label={label}>
      {items.map((i) => (
        <li key={i.label}>
          <span className="bar-label">{i.label}</span>
          <span className="bar-track" aria-hidden="true">
            <span className={`bar-fill tone-${i.tone ?? "info"}`} style={{ width: `${Math.round((i.value / top) * 100)}%` }} />
          </span>
          <span className="bar-value">{format(i.value)}</span>
        </li>
      ))}
    </ul>
  );
}

/** Events in time order, e.g. a day's appointments. */
export function Timeline({ label, items }: { label: string; items: readonly { time: string; title: string; detail?: string; tone?: Tone }[] }) {
  return (
    <ol className="timeline" aria-label={label}>
      {items.map((i) => (
        <li key={i.time + i.title} className={`tone-${i.tone ?? "neutral"}`}>
          <span className="timeline-time">{i.time}</span>
          <span className="timeline-body"><strong>{i.title}</strong>{i.detail && <span>{i.detail}</span>}</span>
        </li>
      ))}
    </ol>
  );
}

/** Preview buttons are not connected: press(action) shows one status line saying so (plan §Banner). */
export function useNotConnected(): [(action: string) => void, ReactNode] {
  const [pressed, setPressed] = useState<string | null>(null);
  const note = pressed && <p role="status" className="preview-status">{pressed}: Not connected yet.</p>;
  return [setPressed, note];
}

/** Buttons for the role's everyday actions. In a preview none is connected, and pressing one says so. */
export function PreviewActions({ actions }: { actions: readonly string[] }) {
  const [press, note] = useNotConnected();
  return (
    <section className="preview-actions" aria-label="Quick actions">
      <div className="dash-actions">
        {actions.map((a) => (
          <button key={a} type="button" className="btn-secondary" onClick={() => press(a)}>{a}</button>
        ))}
      </div>
      {note}
    </section>
  );
}

/** Shown at the top of every preview page (plan §Banner). */
export function PreviewBanner({ unit }: { unit: string }) {
  return (
    <p role="note" className="preview-banner">
      <span className="erp-preview">Preview</span>
      Preview with sample data. This role and its screens arrive with {unit}; nothing here is connected.
    </p>
  );
}

/**
 * A line chart over days (plain SVG, no library) with a table as its alternative (project chart rules: labelled,
 * one palette, a table for screen readers and for reading exact values). The first series is drawn; every series
 * is in the table.
 */
export function TrendChart<R extends { day: string }>({ label, rows, series, max }: {
  label: string;
  rows: readonly R[];
  series: { header: string; value: (r: R) => number; format: (v: number) => string }[];
  max: number;
}) {
  const [asTable, setAsTable] = useState(false);
  const main = series[0];
  const w = 300, h = 100, step = rows.length > 1 ? w / (rows.length - 1) : 0;
  const points = rows.map((r, i) => `${(i * step).toFixed(1)},${(h - (main.value(r) / max) * h).toFixed(1)}`).join(" ");
  const first = rows[0], last = rows[rows.length - 1];
  return (
    <div className="trend">
      <button type="button" className="btn-secondary trend-toggle" onClick={() => setAsTable((t) => !t)}>
        {asTable ? "Show as chart" : "Show as table"}
      </button>
      {asTable ? (
        <div className="table-container">
          <table aria-label={label}>
            <thead><tr><th>Day</th>{series.map((s) => <th key={s.header} style={{ textAlign: "right" }}>{s.header}</th>)}</tr></thead>
            <tbody>
              {rows.map((r) => (
                <tr key={r.day}><td>{r.day}</td>{series.map((s) => <td key={s.header} style={{ textAlign: "right" }}>{s.format(s.value(r))}</td>)}</tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <figure className="trend-figure">
          <svg viewBox={`-4 -6 ${w + 8} ${h + 12}`} role="img" preserveAspectRatio="none"
            aria-label={`${main.header}: ${main.format(main.value(first))} on ${first.day} to ${main.format(main.value(last))} on ${last.day}`}>
            {[0, 0.5, 1].map((g) => <line key={g} className="trend-grid" x1={0} x2={w} y1={h * g} y2={h * g} />)}
            <polyline className="trend-line" points={points} />
          </svg>
          <figcaption className="trend-axis">
            <span>{first.day}</span><span>{main.header}, 0–{main.format(max)}</span><span>{last.day}</span>
          </figcaption>
        </figure>
      )}
    </div>
  );
}
