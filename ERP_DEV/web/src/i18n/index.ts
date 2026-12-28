// The words of the room board and the housekeeping screens, all in en.json (2.3-M5, D-478), so 2.3-M5b only adds
// kn.json and hi.json (D-235, Q-156). Add new text for those screens there, not in the components.
import en from "./en.json";

export type Key = keyof typeof en;

/** The text for a key, with {name} parts filled in. */
export function t(key: Key, vars: Record<string, string | number> = {}): string {
  return en[key].replace(/\{(\w+)\}/g, (all, name: string) => (name in vars ? String(vars[name]) : all));
}

/** For codes from the server ("status." + "VD"): their text, or the code itself when this version doesn't know it. */
export function word(group: "status" | "state" | "action", code: string): string {
  const key = `${group}.${code}`;
  return key in en ? en[key as Key] : code;
}
