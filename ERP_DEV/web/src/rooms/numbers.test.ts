// 2.3-M2 plan §4 test 4 (web part, §11): a range, a count or a list becomes room numbers; problems are found before saving.
import { describe, expect, it } from "vitest";
import { MAX_ROOMS, check, expand } from "./numbers";

describe("expand", () => {
  it("a range gives every number from the first to the last", () => {
    expect(expand({ mode: "range", prefix: "", from: "101", to: "104" }).numbers).toEqual(["101", "102", "103", "104"]);
  });

  it("a range keeps a prefix and leading zeros", () => {
    expect(expand({ mode: "range", prefix: "C-", from: "1", to: "3" }).numbers).toEqual(["C-1", "C-2", "C-3"]);
    expect(expand({ mode: "range", prefix: "PV", from: "01", to: "03" }).numbers).toEqual(["PV01", "PV02", "PV03"]);
  });

  it("a backwards or unreadable range says what is wrong", () => {
    expect(expand({ mode: "range", prefix: "", from: "110", to: "101" }).error).toMatch(/last number/i);
    expect(expand({ mode: "range", prefix: "", from: "A", to: "3" }).error).toMatch(/digits/i);
    expect(expand({ mode: "range", prefix: "", from: "", to: "" }).numbers).toEqual([]);
  });

  it("a count starts at the first number and keeps its letters", () => {
    expect(expand({ mode: "count", start: "C1", count: 12 }).numbers).toEqual(
      ["C1", "C2", "C3", "C4", "C5", "C6", "C7", "C8", "C9", "C10", "C11", "C12"]);
    expect(expand({ mode: "count", start: "201", count: 3 }).numbers).toEqual(["201", "202", "203"]);
    expect(expand({ mode: "count", start: "C", count: 3 }).error).toMatch(/end in a number/i);
  });

  it("a list accepts commas, spaces and new lines", () => {
    expect(expand({ mode: "list", text: "101, 102\n205  C1,," }).numbers).toEqual(["101", "102", "205", "C1"]);
  });

  it(`stops at ${MAX_ROOMS} rooms at a time`, () => {
    expect(expand({ mode: "range", prefix: "", from: "1", to: "201" }).error).toMatch(/200/);
    expect(expand({ mode: "count", start: "1", count: 201 }).error).toMatch(/200/);
  });
});

describe("check", () => {
  it("marks bad numbers, repeats, numbers used elsewhere and saved ones, ignoring case", () => {
    const problems = check(["C1", "c1", "bad number!", "101", "205"], new Map([["101", "Premium Queen"]]), new Set(["205"]));
    expect(problems.get(1)).toMatch(/twice/i);
    expect(problems.get(2)).toMatch(/letters, digits/i);
    expect(problems.get(3)).toMatch(/Premium Queen/);
    expect(problems.get(4)).toMatch(/already exists/i);
    expect(problems.has(0)).toBe(false);
  });
});
