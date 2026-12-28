// 2.3-M5 plan §4 test 7 (stream reader, D-479): server-sent events read with fetch, no library.
import { describe, expect, it } from "vitest";
import { sseParser, type StreamEvent } from "./live";

function parse(...chunks: string[]): StreamEvent[] {
  const got: StreamEvent[] = [];
  const feed = sseParser((e) => got.push(e));
  chunks.forEach(feed);
  return got;
}

describe("the server-sent event parser", () => {
  it("reads one event per blank line, with its name and JSON data", () => {
    expect(parse('event:ready\ndata:{"view":"board"}\n\nevent:room\ndata:{"id":"r1"}\n\n')).toEqual([
      { name: "ready", data: { view: "board" } }, { name: "room", data: { id: "r1" } }]);
  });

  it("puts an event together again when the network cuts it anywhere, also inside a CRLF", () => {
    const text = 'event: room\r\ndata: {"id":"r1","number":"C1"}\r\n\r\n';
    for (let cut = 1; cut < text.length; cut++) {
      expect(parse(text.slice(0, cut), text.slice(cut)), `cut at ${cut}`).toEqual([{ name: "room", data: { id: "r1", number: "C1" } }]);
    }
  });

  it("holds an unfinished event back, and skips comments and data that isn't JSON", () => {
    expect(parse('event:room\ndata:{"id":"r1"}\n')).toEqual([]);
    expect(parse(":keep-alive\n\n", "event:room\ndata:{oops\n\n", "event:ping\ndata:{}\n\n")).toEqual([{ name: "ping", data: {} }]);
  });
});
