// Resort dates as YYYY-MM-DD strings: read as written, no time-zone shift.
const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

/** "2026-12-29" → "29 Dec". */
export function day(iso: string): string {
  const [, m, d] = iso.split("-").map(Number);
  return `${d} ${MONTHS[m - 1]}`;
}

export const dates = (b: { from: string; to: string }) => (b.from === b.to ? day(b.from) : `${day(b.from)} – ${day(b.to)}`);

/** The date of a moment, in this browser. */
export function dateOf(t: Date): string {
  return `${t.getFullYear()}-${String(t.getMonth() + 1).padStart(2, "0")}-${String(t.getDate()).padStart(2, "0")}`;
}

/** Today in this browser (the server checks against the resort date). */
export const today = () => dateOf(new Date());

/** Whole days since 1970: date arithmetic without daylight-saving surprises. */
export const dayNumber = (iso: string) => Date.parse(`${iso}T00:00:00Z`) / 86_400_000;

export const addDays = (iso: string, n: number) => new Date((dayNumber(iso) + n) * 86_400_000).toISOString().slice(0, 10);
