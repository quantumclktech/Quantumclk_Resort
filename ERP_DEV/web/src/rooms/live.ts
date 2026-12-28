// The live feed of GET /api/v1/rooms/stream (2.3-M5 plan §3.2, D-479): server-sent events read with fetch, because the
// browser's EventSource can't send the Authorization header and a token in the URL would end up in logs.
import { useCallback, useEffect, useRef, useState } from "react";
import { ApiError, ForbiddenError } from "../api";
import { t } from "../i18n";
import { errorText, type Request } from "./shared";

export interface StreamEvent { name: string; data: unknown }

/** How often the screen loads by itself while there is no stream. */
export const POLL_MS = 15_000;
/** The server pings every 25 s; after a minute of silence the connection is dead even if the browser hasn't noticed. */
const SILENCE_MS = 60_000;
/** A stream that lived this long ended normally (its token expired): open the next one at once. */
const HEALTHY_MS = 60_000;

/** Takes the stream's text in any pieces and calls back once per complete event. */
export function sseParser(onEvent: (e: StreamEvent) => void): (chunk: string) => void {
  let rest = "";
  return (chunk) => {
    rest = (rest + chunk).replace(/\r\n/g, "\n");
    for (let end = rest.indexOf("\n\n"); end >= 0; end = rest.indexOf("\n\n")) {
      const lines = rest.slice(0, end).split("\n");
      rest = rest.slice(end + 2);
      const value = (field: string) => lines.filter((l) => l.startsWith(`${field}:`)).map((l) => l.slice(field.length + 1).replace(/^ /, "")).join("\n");
      const name = value("event");
      if (!name) continue;   // a comment
      let data: unknown;
      try {
        data = JSON.parse(value("data"));
      } catch {
        continue;   // not ours
      }
      onEvent({ name, data });
    }
  };
}

async function read(request: Request, signal: AbortSignal, onEvent: (e: StreamEvent) => void): Promise<void> {
  const response = await request<Response>("/api/v1/rooms/stream", { headers: { Accept: "text/event-stream" }, signal });
  const reader = response.body!.getReader();
  signal.addEventListener("abort", () => void reader.cancel().catch(() => {}), { once: true });   // ends the loop below at once
  const decoder = new TextDecoder();
  const feed = sseParser(onEvent);
  for (;;) {
    const { done, value } = await reader.read();
    if (done) return;
    feed(decoder.decode(value, { stream: true }));
  }
}

/**
 * Keeps a screen up to date: calls `onEvent` for each room event, and `load` whenever the whole list must be read again
 * (each time the stream opens, so nothing sent in between is missed; when the server says "reload"; and every 15 s while
 * there is no stream). Returns true while the stream is open.
 */
export function useLive(request: Request, load: () => void, onEvent: (e: StreamEvent) => void): boolean {
  const [live, setLive] = useState(false);
  const calls = useRef({ load, onEvent });
  useEffect(() => { calls.current = { load, onEvent }; });

  useEffect(() => {
    let stopped = false;
    let current: AbortController | undefined;
    let poll: ReturnType<typeof setInterval> | undefined;
    let retry: ReturnType<typeof setTimeout> | undefined;
    const polling = (on: boolean) => {
      clearInterval(poll);
      if (on) poll = setInterval(() => calls.current.load(), POLL_MS);
    };

    async function connect() {
      const mine = current = new AbortController();
      let openedAt = 0;
      let silence: ReturnType<typeof setTimeout> | undefined;
      const heard = () => { clearTimeout(silence); silence = setTimeout(() => mine.abort(), SILENCE_MS); };
      heard();
      try {
        await read(request, mine.signal, (e) => {
          if (stopped) return;
          heard();
          if (e.name === "ready") {
            openedAt = Date.now();
            polling(false);
            setLive(true);
            calls.current.load();
          } else if (e.name === "reload") calls.current.load();
          else if (e.name !== "ping") calls.current.onEvent(e);
        });
      } catch {
        // refused, dropped or silent: the poll below keeps the screen up to date
      }
      clearTimeout(silence);
      if (stopped) return;
      if (openedAt) {
        setLive(false);
        polling(true);
      }
      // One that died young waits as long as a poll: a 6th open board closes the oldest, and the two must not fight.
      retry = setTimeout(() => void connect(), openedAt && Date.now() - openedAt >= HEALTHY_MS ? 1_000 : POLL_MS);
    }

    polling(true);
    void connect();
    return () => {
      stopped = true;
      current?.abort();
      clearInterval(poll);
      clearTimeout(retry);
    };
  }, [request]);

  return live;
}

/**
 * The answer of GET `path`, kept up to date. `apply` returns what is shown after a room event, or null when only the
 * server can tell (a new or moved room): then everything is loaded again. Pass an `apply` that never changes.
 */
export function useLiveData<T>(request: Request, path: string, apply: (shown: T, e: StreamEvent) => T | null) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const shown = useRef<T | null>(null);
  const newest = useRef(0);
  /** Events that arrived while a load is on its way: its answer may be older than they are, so they go on top. */
  const late = useRef<StreamEvent[] | null>(null);
  const again = useRef<ReturnType<typeof setTimeout>>(undefined);
  const onEvent = useRef<(e: StreamEvent) => void>(() => {});

  const load = useCallback(() => {
    const mine = ++newest.current;
    late.current = [];
    clearTimeout(again.current);
    request<T>(path).then((answer) => {
      if (mine !== newest.current) return;   // a later load answers for this one
      const missed = late.current ?? [];
      late.current = null;
      shown.current = answer;
      setData(answer);
      setError(null);
      missed.forEach((e) => onEvent.current(e));
    }, (e) => {
      if (mine !== newest.current) return;
      late.current = null;
      setError(e instanceof ApiError || e instanceof ForbiddenError ? errorText(e) : t("common.noConnection"));
      again.current = setTimeout(load, POLL_MS);   // also while the stream is open, when nothing else would load again
    });
  }, [request, path]);

  useEffect(() => {
    onEvent.current = (e) => {
      late.current?.push(e);
      if (shown.current === null) return;
      const next = apply(shown.current, e);
      if (next !== null) {
        shown.current = next;
        setData(next);
      } else if (!late.current) load();
    };
  }, [apply, load]);

  useEffect(() => {
    load();
    return () => { newest.current++; clearTimeout(again.current); };   // an answer still on its way is ignored
  }, [load]);
  const live = useLive(request, load, useCallback((e: StreamEvent) => onEvent.current(e), []));
  return { data, error, live, load };
}
