// Pieces shared by the guided setup (RoomSetup) and the Rooms page: the "add rooms" batch input with its live preview,
// and the room-type field rules. The browser checks are for speed; the server checks everything again (plan §3.2).
import { useId, type ReactNode } from "react";
import { X } from "lucide-react";
import { ApiError } from "../api";
import { check, expand, type Batch } from "./numbers";

export type Request = <T>(path: string, init?: RequestInit) => Promise<T>;

export interface NamedView { id: string; code: string; name: string; sort: number; status: string; version: number }
export interface TypeView {
  id: string; code: string; name: string; categoryId: string; categoryName: string; bedConfig: string | null; baseOccupancy: number;
  maxAdults: number; maxChildren: number; maxOccupancy: number; extraBedAllowed: boolean; plannedRooms: number | null;
  activeRooms: number; sort: number; status: string; version: number;
}
export interface RoomView {
  id: string; number: string; roomTypeId: string; roomTypeCode: string; roomTypeName: string; zoneId: string; zoneName: string;
  floor: string | null; features: { id: string; code: string; name: string }[]; accessible: boolean; notes: string | null;
  status: string; version: number;
  /** 2.3-M3 (D-467): the three parts, the code made from them, and the changes this caller may make now. */
  occupancy: string; housekeeping: string; service: string; roomStatus: string; statusVersion: number;
  allowedChanges: { to: string; reasonRequired: boolean }[];
  /** 2.3-M4: the last day of the room's running block, or null. */
  blockedUntil?: string | null;
}

/** A new UUID for an Idempotency-Key (crypto.randomUUID where the browser has it). */
export function newKey(): string {
  if (typeof crypto !== "undefined" && "randomUUID" in crypto) return crypto.randomUUID();
  return "10000000-1000-4000-8000-100000000000".replace(/[018]/g, (c) =>
    (Number(c) ^ (Math.random() * 16) >> (Number(c) / 4)).toString(16));
}

/** The server's message, plus the numbers or fields it names (e.g. "C1"). */
export function errorText(e: unknown): string {
  if (e instanceof ApiError && e.body) {
    const fields = Object.keys(e.body.fields ?? {});
    return fields.length ? `${e.body.message} (${fields.join(", ")})` : e.body.message;
  }
  return (e as Error).message;
}

// ---------------------------------------------------------------- room-type fields

/** The type fields as typed (strings, so a field can be empty while typing). */
export interface TypeFields {
  name: string; category: string; beds: string; base: string; adults: string; children: string; max: string; extraBed: boolean;
  planned: string;
}

const int = (s: string) => (/^\d+$/.test(s.trim()) ? Number(s.trim()) : NaN);

/** Field → message, the same rules as the server (V2 CHECKs, Checks.occupancy). */
export function typeErrors(t: TypeFields, otherNames: string[] = []): Partial<Record<keyof TypeFields, string>> {
  const e: Partial<Record<keyof TypeFields, string>> = {};
  const name = t.name.trim();
  if (!name) e.name = "Give the room type a name.";
  else if (name.length > 80) e.name = "At most 80 characters.";
  else if (otherNames.some((n) => n.trim().toLowerCase() === name.toLowerCase())) e.name = "Two room types have this name.";
  if (!t.category.trim()) e.category = "Pick or type a category.";
  if (t.beds.length > 80) e.beds = "At most 80 characters.";
  const base = int(t.base), adults = int(t.adults), children = t.children.trim() === "" ? 0 : int(t.children), max = int(t.max);
  if (!(base >= 1 && base <= 20)) e.base = "Between 1 and 20.";
  if (!(adults >= 1 && adults <= 20)) e.adults = "Between 1 and 20.";
  if (!(children >= 0 && children <= 20)) e.children = "Between 0 and 20.";
  if (!(max >= 1 && max <= 40)) e.max = "Between 1 and 40.";
  else if (!e.base && max < base) e.max = "Max guests must be at least the guests included.";
  else if (!e.adults && max < adults) e.max = "Max guests must be at least the max adults.";
  if (t.planned.trim() !== "" && !(int(t.planned) >= 0 && int(t.planned) <= 999)) e.planned = "Between 0 and 999, or leave empty.";
  return e;
}

export function typeBody(t: TypeFields) {
  return {
    name: t.name.trim(), bedConfig: t.beds.trim() || null, baseOccupancy: int(t.base), maxAdults: int(t.adults),
    maxChildren: t.children.trim() === "" ? 0 : int(t.children), maxOccupancy: int(t.max), extraBedAllowed: t.extraBed,
    plannedRooms: t.planned.trim() === "" ? null : int(t.planned),
  };
}

/** A label with its input; the hint or the error sits under it, outside the label, so the field's name stays short. */
export function Field({ label, hint, error, children, className }: {
  label: string; hint?: string; error?: string; children: ReactNode; className?: string;
}) {
  return (
    <div className={`field${className ? " " + className : ""}`}>
      <label>{label}{children}</label>
      {error ? <small className="field-error">{error}</small> : hint ? <small>{hint}</small> : null}
    </div>
  );
}

/** The type form fields, laid out for a row of the wizard or a drawer. {@code categories} feeds the suggestions. */
export function TypeInputs({ value, onChange, errors, categories, categoryAsSelect = false }: {
  value: TypeFields; onChange: (v: TypeFields) => void; errors: Partial<Record<keyof TypeFields, string>>;
  categories: string[]; categoryAsSelect?: boolean;
}) {
  const list = useId();
  const set = (k: keyof TypeFields) => (ev: { target: { value: string } }) => onChange({ ...value, [k]: ev.target.value });
  const num = (k: keyof TypeFields, label: string, hint?: string) => (
    <Field label={label} hint={hint} error={errors[k]}>
      <input inputMode="numeric" value={value[k] as string} onChange={set(k)} aria-invalid={!!errors[k]} />
    </Field>
  );
  return (
    <>
      <div className="form-row two-col">
        <Field label="Name" error={errors.name}>
          <input value={value.name} onChange={set("name")} aria-invalid={!!errors.name} placeholder="e.g. Premium Queen" />
        </Field>
        <Field label="Category" hint="A group for the website and reports." error={errors.category}>
          {categoryAsSelect ? (
            <select value={value.category} onChange={set("category")} aria-invalid={!!errors.category}>
              <option value="">Choose…</option>
              {categories.map((c) => <option key={c} value={c}>{c}</option>)}
            </select>
          ) : (
            <input value={value.category} onChange={set("category")} list={list} aria-invalid={!!errors.category}
                   placeholder="e.g. Premium" />
          )}
        </Field>
        {!categoryAsSelect && <datalist id={list}>{categories.map((c) => <option key={c} value={c} />)}</datalist>}
      </div>
      <Field label="Beds" error={errors.beds}>
        <input value={value.beds} onChange={set("beds")} placeholder="e.g. 1 queen bed" aria-invalid={!!errors.beds} />
      </Field>
      <div className="form-row three-col">
        {num("base", "Guests included", "In the base price.")}
        {num("adults", "Max adults")}
        {num("children", "Max children")}
      </div>
      <div className="form-row three-col">
        {num("max", "Max guests", "Everyone, extra bed included.")}
        {num("planned", "Rooms planned", "Optional: for the \"12 of 14\" counter.")}
        <label className="checkbox-label">
          <input type="checkbox" checked={value.extraBed} onChange={(ev) => onChange({ ...value, extraBed: ev.target.checked })} />
          Extra bed
        </label>
      </div>
    </>
  );
}

// ---------------------------------------------------------------- the batch input with live preview

export const EMPTY_BATCH: { mode: Batch["mode"]; prefix: string; from: string; to: string; start: string; count: string; text: string } =
  { mode: "range", prefix: "", from: "", to: "", start: "", count: "", text: "" };
export type BatchForm = typeof EMPTY_BATCH;

export function batchOf(f: BatchForm): Batch {
  if (f.mode === "range") return { mode: "range", prefix: f.prefix, from: f.from, to: f.to };
  if (f.mode === "count") return { mode: "count", start: f.start, count: Number(f.count) || 0 };
  return { mode: "list", text: f.text };
}

/** What the batch gives: numbers, a reading error, and per-number problems. */
export function preview(f: BatchForm, elsewhere: ReadonlyMap<string, string>, saved?: ReadonlySet<string>) {
  const { numbers, error } = expand(batchOf(f));
  const problems = check(numbers, elsewhere, saved);
  return { numbers, error, problems, ok: numbers.length > 0 && !error && problems.size === 0 };
}

const MODES: { mode: Batch["mode"]; label: string; hint: string }[] = [
  { mode: "range", label: "A range", hint: "From 101 to 114; letters go in Prefix (C → C1, C2 …)." },
  { mode: "count", label: "A count", hint: "How many rooms, starting at a number like 101 or C1." },
  { mode: "list", label: "A list", hint: "Type or paste numbers, separated by commas or new lines." },
];

/** The three ways to give room numbers, and the tiles they make. Problem tiles are red with the reason as their title. */
export function BatchInput({ value, onChange, result }: {
  value: BatchForm; onChange: (v: BatchForm) => void; result: ReturnType<typeof preview>;
}) {
  const group = useId();
  const set = (k: keyof BatchForm) => (ev: { target: { value: string } }) => onChange({ ...value, [k]: ev.target.value });
  const mode = MODES.find((m) => m.mode === value.mode)!;
  return (
    <div className="batch">
      <div className="batch-modes" role="radiogroup" aria-label="How to give the numbers">
        {MODES.map((m) => (
          <label key={m.mode} className={value.mode === m.mode ? "active" : ""}>
            <input type="radio" name={group} checked={value.mode === m.mode} onChange={() => onChange({ ...value, mode: m.mode })} />
            {m.label}
          </label>
        ))}
      </div>
      <small>{mode.hint}</small>
      {value.mode === "range" && (
        <div className="form-row three-col">
          <label>From<input inputMode="numeric" value={value.from} onChange={set("from")} placeholder="101" /></label>
          <label>To<input inputMode="numeric" value={value.to} onChange={set("to")} placeholder="114" /></label>
          <label>Prefix<input value={value.prefix} onChange={set("prefix")} placeholder="optional, e.g. C" /></label>
        </div>
      )}
      {value.mode === "count" && (
        <div className="form-row two-col">
          <label>First number<input value={value.start} onChange={set("start")} placeholder="C1" /></label>
          <label>How many<input inputMode="numeric" value={value.count} onChange={set("count")} placeholder="12" /></label>
        </div>
      )}
      {value.mode === "list" && (
        <label>Numbers<textarea rows={2} value={value.text} onChange={set("text")} placeholder="101, 102, 205" /></label>
      )}
      {result.error && <small className="field-error">{result.error}</small>}
      {result.numbers.length > 0 && (
        <>
          <ul className="tiles" aria-label="Preview">
            {result.numbers.map((n, i) => (
              <li key={`${n}-${i}`} className={result.problems.has(i) ? "tile bad" : "tile"} title={result.problems.get(i)}>{n}</li>
            ))}
          </ul>
          {result.problems.size > 0 && (
            <small className="field-error">
              {result.problems.size === 1 ? "1 number needs a change" : `${result.problems.size} numbers need a change`}: {
                [...result.problems.entries()].slice(0, 3).map(([i, why]) => `${result.numbers[i]}: ${why}`).join(" ")}
            </small>
          )}
        </>
      )}
    </div>
  );
}

/** A side drawer with a title and a close button (rooms, room types, blocks). */
export function Drawer({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) {
  return (
    <div className="mem-overlay" onClick={onClose}>
      <aside className="mem-drawer" role="dialog" aria-modal="true" aria-label={title} onClick={(ev) => ev.stopPropagation()}>
        <div className="mem-drawer-head">
          <h2>{title}</h2>
          <button type="button" className="btn-outline" onClick={onClose} aria-label="Close"><X size={16} /></button>
        </div>
        {children}
      </aside>
    </div>
  );
}
