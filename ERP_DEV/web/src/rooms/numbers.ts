// Turning "101 to 114", "12 rooms from C1" or a pasted list into room numbers, and finding problems before anything
// is sent (2.3-M2 plan §3.2 step 3, §11). The server checks the same rules again on save.

/** Same rule as the server (V2 CHECK): letters, digits and dashes, up to 10, e.g. 101, C1, PV-2. */
export const NUMBER = /^[A-Za-z0-9][A-Za-z0-9-]{0,9}$/;
/** The server takes at most 200 rooms in one bulk add. */
export const MAX_ROOMS = 200;

export type Batch =
  | { mode: "range"; prefix: string; from: string; to: string }
  | { mode: "count"; start: string; count: number }
  | { mode: "list"; text: string };

const pad = (n: number, width: number) => String(n).padStart(width, "0");
const tooMany = `At most ${MAX_ROOMS} rooms at a time.`;

/** The numbers a batch stands for, or why it can't be read. Empty inputs give no numbers and no error. */
export function expand(b: Batch): { numbers: string[]; error?: string } {
  if (b.mode === "list") {
    const numbers = b.text.split(/[\s,;]+/).map((s) => s.trim()).filter(Boolean);
    return numbers.length > MAX_ROOMS ? { numbers: [], error: tooMany } : { numbers };
  }
  if (b.mode === "range") {
    const from = b.from.trim(), to = b.to.trim();
    // Letters in From or To are pointed out at once, before the other field is filled in.
    if ((from && !/^\d+$/.test(from)) || (to && !/^\d+$/.test(to))) return { numbers: [], error: "From and To are digits only; put letters in Prefix." };
    if (!from || !to) return { numbers: [] };
    const a = Number(from), z = Number(to);
    if (z < a) return { numbers: [], error: "The last number must not be smaller than the first." };
    if (z - a + 1 > MAX_ROOMS) return { numbers: [], error: tooMany };
    const width = from.startsWith("0") ? from.length : 0;
    return { numbers: Array.from({ length: z - a + 1 }, (_, i) => b.prefix.trim() + pad(a + i, width)) };
  }
  const start = b.start.trim();
  if (!start || !b.count) return { numbers: [] };
  const m = /^(.*?)(\d+)$/.exec(start);
  if (!m) return { numbers: [], error: "The first number must end in a number, e.g. 101 or C1." };
  if (!Number.isInteger(b.count) || b.count < 1) return { numbers: [], error: "How many must be 1 or more." };
  if (b.count > MAX_ROOMS) return { numbers: [], error: tooMany };
  const width = m[2].startsWith("0") ? m[2].length : 0;
  return { numbers: Array.from({ length: b.count }, (_, i) => m[1] + pad(Number(m[2]) + i, width)) };
}

/**
 * Problems by position in {@code numbers}: a bad number, one given twice, one already used by another room type in
 * this setup ({@code elsewhere}: lower-case number → where), or one already saved ({@code saved}, lower case).
 */
export function check(numbers: string[], elsewhere: ReadonlyMap<string, string> = new Map(), saved: ReadonlySet<string> = new Set()) {
  const problems = new Map<number, string>();
  const seen = new Set<string>();
  numbers.forEach((n, i) => {
    const key = n.toLowerCase();
    if (!NUMBER.test(n)) problems.set(i, "Use letters, digits and dashes only, up to 10.");
    else if (seen.has(key)) problems.set(i, "This number is given twice.");
    else if (elsewhere.has(key)) problems.set(i, `This number is already in this setup (${elsewhere.get(key)}).`);
    else if (saved.has(key)) problems.set(i, "A room with this number already exists.");
    seen.add(key);
  });
  return problems;
}
