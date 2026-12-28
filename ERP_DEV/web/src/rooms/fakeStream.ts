// For tests only (needs fake timers): the server side of GET /api/v1/rooms/stream.
import { act } from "@testing-library/react";
import { vi } from "vitest";

/** A stream the test writes to and ends, as the server would. */
export function fakeStream() {
  let out!: ReadableStreamDefaultController<Uint8Array>;
  const response = new Response(new ReadableStream<Uint8Array>({ start: (c) => { out = c; } }), { headers: { "Content-Type": "text/event-stream" } });
  return {
    response,
    send: (name: string, data: unknown) => act(async () => {
      out.enqueue(new TextEncoder().encode(`event:${name}\ndata:${JSON.stringify(data)}\n\n`));
      await vi.advanceTimersByTimeAsync(1);
    }),
    end: () => act(async () => { out.close(); await vi.advanceTimersByTimeAsync(1); }),
  };
}
