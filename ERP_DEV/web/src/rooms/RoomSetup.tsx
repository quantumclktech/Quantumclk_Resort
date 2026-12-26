// The guided first-time room setup (Ashish's request, D-463; 2.3-M2 plan §3.2): start, room types, zones and features,
// rooms, review. Nothing reaches the server before "Save rooms"; the draft stays in this browser until then.
import { useEffect, useState } from "react";
import { BedDouble, CheckCircle2, MapPin, Plus, Sparkles, Trash2, X } from "lucide-react";
import { ApiError } from "../api";
import {
  BatchInput, EMPTY_BATCH, Field, TypeInputs, errorText, newKey, preview, typeBody, typeErrors,
  type BatchForm, type Request, type TypeFields,
} from "./shared";

export const DRAFT_KEY = "erp.rooms.setupDraft.v1";

interface Named { key: string; name: string }
interface TypeRow extends TypeFields { key: string }
interface RoomBatch { key: string; typeKey: string; zoneKey: string; floor: string; featureKeys: string[]; numbers: string[] }
interface Draft {
  step: number; source: "template" | "scratch"; types: TypeRow[]; zones: Named[]; features: Named[]; batches: RoomBatch[];
  saveKey?: string; saveBody?: string;
}

let seq = 0;
const k = () => `k${Date.now().toString(36)}${(seq++).toString(36)}`;
const blankType = (over: Partial<TypeFields> = {}): TypeRow =>
  ({ key: k(), name: "", category: "", beds: "", base: "2", adults: "2", children: "0", max: "2", extraBed: false, planned: "", ...over });

/**
 * The Golden Hills room mix (D-152): five room types in four categories with the planned counts. Guest numbers are the
 * website's values (2 adults, extra bed); all of it is to be confirmed by the client (Q-063) and editable here.
 */
function template(): Draft {
  const t = (name: string, category: string, beds: string, planned: number) =>
    blankType({ name, category, beds, base: "2", adults: "2", children: "1", max: "3", extraBed: true, planned: String(planned) });
  return {
    step: 1, source: "template", batches: [], zones: [], features: [],
    types: [
      t("Premium Queen", "Premium", "1 queen bed", 14),
      t("Premium Twin", "Premium", "2 single beds", 5),
      t("Suite", "Suite", "", 1),
      t("Wooden Cottage", "Wooden Cottage", "", 12),
      t("Private Pool Cottage", "Private Pool Cottage", "", 4),
    ],
  };
}
const scratch = (): Draft => ({ step: 1, source: "scratch", types: [blankType()], zones: [], features: [], batches: [] });

function loadDraft(): Draft | null {
  try {
    const d = JSON.parse(localStorage.getItem(DRAFT_KEY) ?? "null") as Draft | null;
    return d && Array.isArray(d.types) ? d : null;
  } catch {
    return null;
  }
}

const STEPS = ["Room types", "Zones and features", "Rooms", "Review"];
const ZONE_IDEAS = ["Main building", "Cottage zone"];
const FEATURE_IDEAS = ["Garden view", "Private pool"];

export function RoomSetup({ request, onDone }: { request: Request; onDone: () => void }) {
  const [saved] = useState(loadDraft);
  const [draft, setDraft] = useState<Draft | null>(null);
  const [alert, setAlert] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState<{ rooms: number; types: number } | null>(null);

  useEffect(() => {
    if (draft) localStorage.setItem(DRAFT_KEY, JSON.stringify(draft));
  }, [draft]);

  const update = (d: Partial<Draft>) => setDraft((old) => (old ? { ...old, ...d } : old));
  const go = (step: number) => { setAlert(null); update({ step }); };

  if (done) {
    return (
      <section className="setup setup-done" aria-label="Room setup">
        <CheckCircle2 size={40} aria-hidden="true" />
        <h1>Rooms are set up</h1>
        <p>{done.rooms} rooms in {done.types} room {done.types === 1 ? "type" : "types"} are ready. You can add, edit or archive them on the Rooms page.</p>
        <button type="button" onClick={onDone}>Go to rooms</button>
      </section>
    );
  }

  if (!draft) {
    return (
      <section className="setup" aria-label="Room setup">
        <header className="page-head">
          <p className="page-kicker">Room setup</p>
          <h1>No rooms yet. Let's set them up.</h1>
          <p>Four short steps: the kinds of rooms you sell, where they are, their numbers, then a last look before saving.
            Nothing is saved until the end, and you can come back to it later.</p>
        </header>
        <div className="setup-starts">
          {saved && (
            <button type="button" className="setup-start" onClick={() => setDraft(saved)}>
              <strong>Resume setup</strong>
              <span>Continue where you left off: step {saved.step} of 4, {saved.types.length} room {saved.types.length === 1 ? "type" : "types"}.</span>
            </button>
          )}
          <button type="button" className="setup-start" onClick={() => setDraft(template())}>
            <Sparkles size={20} aria-hidden="true" />
            <strong>Start from the Golden Hills room mix</strong>
            <span>Premium Queen, Premium Twin, Suite, Wooden Cottage and Private Pool Cottage, filled in. Change anything.</span>
          </button>
          <button type="button" className="setup-start" onClick={() => setDraft(scratch())}>
            <Plus size={20} aria-hidden="true" />
            <strong>Start from scratch</strong>
            <span>An empty form: add your own room types.</span>
          </button>
        </div>
      </section>
    );
  }

  // ---------------------------------------------------------------- derived checks

  const typeNames = draft.types.map((t) => t.name);
  const typeErrs = draft.types.map((t, i) => typeErrors(t, typeNames.filter((_, j) => j !== i)));
  const typesOk = draft.types.length > 0 && typeErrs.every((e) => Object.keys(e).length === 0);
  const zonesOk = draft.zones.length > 0;
  const totalRooms = draft.batches.reduce((n, b) => n + b.numbers.length, 0);
  const canNext = draft.step === 1 ? typesOk : draft.step === 2 ? zonesOk : draft.step === 3 ? totalRooms > 0 : false;

  async function save() {
    if (!draft) return;
    const categories = [...new Set(draft.types.map((t) => t.category.trim()))];
    const typeRef = new Map(draft.types.map((t, i) => [t.key, `t${i + 1}`]));
    const zoneRef = new Map(draft.zones.map((z, i) => [z.key, `z${i + 1}`]));
    const featureRef = new Map(draft.features.map((f, i) => [f.key, `f${i + 1}`]));
    const body = {
      categories: categories.map((name, i) => ({ ref: `c${i + 1}`, name })),
      types: draft.types.map((t) => ({ ref: typeRef.get(t.key), categoryRef: `c${categories.indexOf(t.category.trim()) + 1}`, ...typeBody(t) })),
      zones: draft.zones.map((z) => ({ ref: zoneRef.get(z.key), name: z.name })),
      features: draft.features.map((f) => ({ ref: featureRef.get(f.key), name: f.name })),
      rooms: draft.batches.flatMap((b) => b.numbers.map((number) => ({
        number, typeRef: typeRef.get(b.typeKey), zoneRef: zoneRef.get(b.zoneKey), floor: b.floor.trim() || null,
        featureRefs: b.featureKeys.map((f) => featureRef.get(f)).filter(Boolean),
      }))),
    };
    const json = JSON.stringify(body);
    // The same key for the same body: a retry after a lost answer can't save twice. A changed body gets a new key.
    const key = draft.saveBody === json && draft.saveKey ? draft.saveKey : newKey();
    update({ saveKey: key, saveBody: json });
    setBusy(true); setAlert(null);
    try {
      const r = await request<{ rooms: number; types: number }>("/api/v1/rooms/setup", {
        method: "POST", headers: { "Idempotency-Key": key }, body: json });
      localStorage.removeItem(DRAFT_KEY);
      setDone({ rooms: r.rooms, types: r.types });
    } catch (e) {
      setAlert(refusal(e, body.rooms.map((r) => r.number)));
      setDraft((d) => (d ? { ...d, step: stepFor(e), saveKey: key, saveBody: json } : d));
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="setup" aria-label="Room setup">
      <ol className="setup-steps">
        {STEPS.map((s, i) => (
          <li key={s} aria-current={draft.step === i + 1 ? "step" : undefined} className={draft.step > i + 1 ? "done" : ""}>
            <span className="setup-step-no">{i + 1}</span>{s}
          </li>
        ))}
      </ol>
      {alert && <p role="alert" className="erp-notice">{alert}</p>}

      {draft.step === 1 && (
        <div className="setup-body">
          <header className="form-header">
            <h2><BedDouble size={20} aria-hidden="true" /> What kinds of rooms do you sell?</h2>
            <p>One row for each room type a guest can book. Guests and beds can be changed later.</p>
            {draft.source === "template" && (
              <p className="smart-note" role="note">Filled in from the Golden Hills room mix: to be confirmed by the client. Check each row.</p>
            )}
          </header>
          {draft.types.map((t, i) => (
            <fieldset key={t.key} className="setup-type" aria-label={`Room type ${i + 1}`}>
              <legend>Room type {i + 1}</legend>
              <TypeInputs value={t} errors={typeErrs[i]} categories={[...new Set(draft.types.map((x) => x.category.trim()).filter(Boolean))]}
                          onChange={(v) => update({ types: draft.types.map((x) => (x.key === t.key ? { ...x, ...v } : x)) })} />
              {draft.types.length > 1 && (
                <button type="button" className="btn-outline" aria-label={`Remove ${t.name || `room type ${i + 1}`}`}
                        onClick={() => update({ types: draft.types.filter((x) => x.key !== t.key),
                          batches: draft.batches.filter((b) => b.typeKey !== t.key) })}>
                  <Trash2 size={16} aria-hidden="true" /> Remove
                </button>
              )}
            </fieldset>
          ))}
          <button type="button" className="btn-secondary" onClick={() => update({ types: [...draft.types, blankType()] })}>
            <Plus size={16} aria-hidden="true" /> Add a room type
          </button>
        </div>
      )}

      {draft.step === 2 && (
        <div className="setup-body">
          <header className="form-header">
            <h2><MapPin size={20} aria-hidden="true" /> Where are the rooms, and what do they have?</h2>
            <p><strong>Zones</strong> are buildings or areas (at least one). <strong>Features</strong> are optional, like a view or a pool.</p>
          </header>
          <Chips title="Zones (buildings or areas)" noun="zone" items={draft.zones} ideas={ZONE_IDEAS}
                 inUse={new Set(draft.batches.map((b) => b.zoneKey))} onChange={(zones) => update({ zones })} />
          <Chips title="Features (optional)" noun="feature" items={draft.features} ideas={FEATURE_IDEAS}
                 inUse={new Set(draft.batches.flatMap((b) => b.featureKeys))} onChange={(features) => update({ features })} />
        </div>
      )}

      {draft.step === 3 && (
        <div className="setup-body">
          <header className="form-header">
            <h2><BedDouble size={20} aria-hidden="true" /> Room numbers</h2>
            <p>For each room type, add its rooms: a range, a count or a list. Red tiles need a change before they can be added.</p>
          </header>
          {draft.types.map((t) => (
            <TypeRooms key={t.key} type={t} draft={draft}
                       onAdd={(b) => update({ batches: [...draft.batches, b] })}
                       onRemove={(key) => update({ batches: draft.batches.filter((b) => b.key !== key) })} />
          ))}
        </div>
      )}

      {draft.step === 4 && <Review draft={draft} total={totalRooms} />}

      <div className="setup-nav">
        {draft.step > 1 && <button type="button" className="btn-outline" onClick={() => go(draft.step - 1)}>Back</button>}
        {draft.step < 4 && <button type="button" disabled={!canNext} onClick={() => go(draft.step + 1)}>Next</button>}
        {draft.step === 4 && (
          <button type="button" disabled={busy || totalRooms === 0} onClick={() => void save()}>{busy ? "Saving…" : "Save rooms"}</button>
        )}
        {!canNext && draft.step < 4 && (
          <small>{draft.step === 1 ? "Fix the highlighted fields to go on." : draft.step === 2 ? "Add at least one zone." : "Add at least one room."}</small>
        )}
      </div>
    </section>
  );
}

/** Which step a server refusal is about (fields like types[0].name, rooms[3].zoneRef; DUPLICATE_NUMBER). */
function stepFor(e: unknown): number {
  if (!(e instanceof ApiError) || !e.body) return 4;
  if (e.body.code === "DUPLICATE_NUMBER") return 3;
  const f = Object.keys(e.body.fields ?? {})[0] ?? "";
  if (f.startsWith("types") || f.startsWith("categories")) return 1;
  if (f.startsWith("zones") || f.startsWith("features")) return 2;
  if (f.startsWith("rooms")) return 3;
  return 4;
}

/** The refusal in words, with room numbers instead of rooms[3]. */
function refusal(e: unknown, numbers: string[]): string {
  if (!(e instanceof ApiError) || !e.body) return errorText(e);
  const fields = Object.keys(e.body.fields ?? {}).map((f) => {
    const m = /^rooms\[(\d+)\]/.exec(f);
    return m ? `room ${numbers[Number(m[1])]}` : f;
  });
  if (e.body.code === "SETUP_DONE") return "Rooms were already set up (perhaps from another screen). Reload the page to see them.";
  return fields.length ? `${e.body.message} ${fields.join(", ")}` : e.body.message;
}

function Chips({ title, noun, items, ideas, inUse, onChange }: {
  title: string; noun: string; items: Named[]; ideas: string[]; inUse: Set<string>; onChange: (v: Named[]) => void;
}) {
  const [text, setText] = useState("");
  const has = (n: string) => items.some((x) => x.name.trim().toLowerCase() === n.trim().toLowerCase());
  const add = (n: string) => {
    if (!n.trim() || has(n) || n.trim().length > 80) return;
    onChange([...items, { key: k(), name: n.trim() }]);
    setText("");
  };
  const label = noun.charAt(0).toUpperCase() + noun.slice(1);
  return (
    <div className="setup-chips" role="group" aria-label={title}>
      <h3>{title}</h3>
      <ul className="chips">
        {items.map((x) => (
          <li key={x.key} className="chip">
            {x.name}
            <button type="button" aria-label={`Remove ${x.name}`} disabled={inUse.has(x.key)}
                    title={inUse.has(x.key) ? "Used by rooms in step 3" : undefined}
                    onClick={() => onChange(items.filter((y) => y.key !== x.key))}><X size={14} aria-hidden="true" /></button>
          </li>
        ))}
        {items.length === 0 && <li className="is-empty">None yet.</li>}
      </ul>
      <form className="chip-add" onSubmit={(ev) => { ev.preventDefault(); add(text); }}>
        <label>New {noun}<input value={text} onChange={(ev) => setText(ev.target.value)} maxLength={80} /></label>
        <button type="submit" className="btn-secondary" disabled={!text.trim() || has(text)}>Add {noun}</button>
      </form>
      {has(text) && <small className="field-error">{label} already added.</small>}
      {ideas.some((i) => !has(i)) && (
        <p className="chip-ideas">Ideas: {ideas.filter((i) => !has(i)).map((i) => (
          <button key={i} type="button" className="btn-outline" onClick={() => add(i)}>+ {i}</button>
        ))}</p>
      )}
    </div>
  );
}

function TypeRooms({ type, draft, onAdd, onRemove }: {
  type: TypeRow; draft: Draft; onAdd: (b: RoomBatch) => void; onRemove: (key: string) => void;
}) {
  const [form, setForm] = useState<BatchForm>(EMPTY_BATCH);
  const [zone, setZone] = useState(draft.zones[0]?.key ?? "");
  const [floor, setFloor] = useState("");
  const [features, setFeatures] = useState<string[]>([]);
  const typeName = (key: string) => draft.types.find((t) => t.key === key)?.name || "another type";
  // Every number already in this setup, with the room type it belongs to.
  const elsewhere = new Map(draft.batches.flatMap((b) => b.numbers.map((n) => [n.toLowerCase(), typeName(b.typeKey)] as const)));
  const result = preview(form, elsewhere);
  const mine = draft.batches.filter((b) => b.typeKey === type.key);
  const count = mine.reduce((n, b) => n + b.numbers.length, 0);
  const planned = type.planned.trim() === "" ? null : Number(type.planned);
  const zoneName = (key: string) => draft.zones.find((z) => z.key === key)?.name ?? "";

  return (
    <section className="setup-type-rooms" aria-label={type.name || "Unnamed room type"}>
      <div className="table-header-bar">
        <h3>{type.name}</h3>
        <span className={`count-badge${planned !== null && count === planned ? " ok" : ""}`}>
          {planned !== null ? `${count} of ${planned} rooms` : `${count} ${count === 1 ? "room" : "rooms"}`}
        </span>
      </div>
      {mine.length > 0 && (
        <ul className="batches">
          {mine.map((b) => (
            <li key={b.key}>
              <span>{b.numbers.length === 1 ? b.numbers[0] : `${b.numbers[0]} … ${b.numbers[b.numbers.length - 1]}`} ({b.numbers.length})</span>
              <span className="row-sub">{zoneName(b.zoneKey)}{b.floor ? ` · floor ${b.floor}` : ""}</span>
              <button type="button" className="btn-outline" aria-label={`Remove rooms ${b.numbers[0]} to ${b.numbers[b.numbers.length - 1]}`}
                      onClick={() => onRemove(b.key)}><Trash2 size={14} aria-hidden="true" /></button>
            </li>
          ))}
        </ul>
      )}
      <BatchInput value={form} onChange={setForm} result={result} />
      <div className="form-row three-col">
        <Field label="Zone">
          <select value={zone} onChange={(ev) => setZone(ev.target.value)}>
            {draft.zones.map((z) => <option key={z.key} value={z.key}>{z.name}</option>)}
          </select>
        </Field>
        <Field label="Floor" hint="Optional, e.g. G or 1.">
          <input value={floor} onChange={(ev) => setFloor(ev.target.value)} maxLength={10} />
        </Field>
      </div>
      {draft.features.length > 0 && (
        <div className="feature-picks" role="group" aria-label="Features of these rooms">
          {draft.features.map((f) => (
            <label key={f.key} className="checkbox-label">
              <input type="checkbox" checked={features.includes(f.key)}
                     onChange={(ev) => setFeatures(ev.target.checked ? [...features, f.key] : features.filter((x) => x !== f.key))} />
              {f.name}
            </label>
          ))}
        </div>
      )}
      <button type="button" disabled={!result.ok || !zone}
              onClick={() => {
                onAdd({ key: k(), typeKey: type.key, zoneKey: zone, floor, featureKeys: features, numbers: result.numbers });
                setForm({ ...EMPTY_BATCH, mode: form.mode });
              }}>
        Add these rooms
      </button>
    </section>
  );
}

function Review({ draft, total }: { draft: Draft; total: number }) {
  const per = (pred: (b: RoomBatch) => boolean) => draft.batches.filter(pred).reduce((n, b) => n + b.numbers.length, 0);
  return (
    <div className="setup-body">
      <header className="form-header">
        <h2><CheckCircle2 size={20} aria-hidden="true" /> A last look</h2>
        <p>{total} rooms in {draft.types.length} room {draft.types.length === 1 ? "type" : "types"}, {draft.zones.length} {draft.zones.length === 1 ? "zone" : "zones"}.
          Everything is saved together; if something is wrong, nothing is saved and you are taken to the step to fix.</p>
      </header>
      <div className="table-container">
        <table>
          <thead><tr><th>Room type</th><th>Category</th><th>Guests</th><th>Rooms</th></tr></thead>
          <tbody>
            {draft.types.map((t) => {
              const n = per((b) => b.typeKey === t.key);
              return (
                <tr key={t.key}>
                  <td>{t.name}</td><td>{t.category}</td><td>{t.base} included, up to {t.max}</td>
                  <td>{n}{t.planned.trim() ? ` of ${t.planned}` : ""}{n === 0 ? " — saved without rooms" : ""}</td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      <div className="table-container">
        <table>
          <thead><tr><th>Zone</th><th>Rooms</th></tr></thead>
          <tbody>{draft.zones.map((z) => <tr key={z.key}><td>{z.name}</td><td>{per((b) => b.zoneKey === z.key)}</td></tr>)}</tbody>
        </table>
      </div>
    </div>
  );
}
