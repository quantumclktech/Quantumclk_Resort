import { describe, expect, it } from "vitest";
import { DEFAULT_RULES, ROLE_LABELS, ROLE_ORDER, ROLES_FOR_MAIN, offer } from "./roles";

// 2.3-M5 (D-481): the housekeeping roles are labelled, offered by roles.assign only, and live in Housekeeping.
describe("housekeeping roles", () => {
  it("have friendly names and a place in the pickers", () => {
    expect(ROLE_LABELS.HOUSEKEEPING_SUPERVISOR).toBe("Housekeeping Supervisor");
    expect(ROLE_LABELS.HOUSEKEEPER).toBe("Housekeeper");
    expect(ROLE_ORDER).toContain("HOUSEKEEPER");
    expect(ROLE_ORDER).toContain("HOUSEKEEPING_SUPERVISOR");
  });

  it("are given by an Admin with roles.assign and by nobody else", () => {
    for (const role of ["HOUSEKEEPER", "HOUSEKEEPING_SUPERVISOR"]) {
      expect(offer(DEFAULT_RULES, new Set(["roles.assign"]), role)).toBe("GIVE");
      expect(offer(DEFAULT_RULES, new Set(["employees.manage", "employees.manage_sales", "roles.request"]), role)).toBeNull();
    }
  });

  it("belong to the Housekeeping main department", () => {
    expect(ROLES_FOR_MAIN.HOUSEKEEPING).toEqual(["HOUSEKEEPING_SUPERVISOR", "HOUSEKEEPER"]);
  });
});
