// Job role names and who may give which role (2.2-R5 D-433; 2.2-R6a D-442, D-447). The server decides every change;
// this only labels and offers. The rules come from GET /api/v1/admin/role-rules; DEFAULT_RULES (the V10 seed) is used
// only while that call fails, so a screen still offers something sensible.

/** Friendly names for the job roles (REQ-IAM-008). Unknown roles fall through unchanged. */
export const ROLE_LABELS: Record<string, string> = {
  ADMIN: "Administrator",
  MANAGER: "Manager",
  SALES_ADMIN: "Sales Admin",
  MEMBERSHIP: "Membership",
  SALES_EXECUTIVE: "Sales Executive",
  HOUSEKEEPING_SUPERVISOR: "Housekeeping Supervisor",   // 2.3-M5, D-481
  HOUSEKEEPER: "Housekeeper",
};

/** The order pickers show roles in. */
export const ROLE_ORDER = ["SALES_EXECUTIVE", "SALES_ADMIN", "MEMBERSHIP", "HOUSEKEEPER", "HOUSEKEEPING_SUPERVISOR", "MANAGER", "ADMIN"] as const;

/** One row of the assignable-roles table (GET /api/v1/admin/role-rules). */
export interface RoleRule {
  giverPermission: string;
  targetRole: string;
  mode: "GIVE" | "REQUEST";
  /** Sensitive role (D-440): only through four-eyes. */
  sensitive: boolean;
}

/** The V10 seed (D-447) plus V13 (housekeeping roles, D-481), used when the rules can't be loaded. */
export const DEFAULT_RULES: RoleRule[] = [
  ...["ADMIN", "MANAGER", "SALES_ADMIN", "MEMBERSHIP", "SALES_EXECUTIVE", "HOUSEKEEPING_SUPERVISOR", "HOUSEKEEPER"].map((r) => (
    { giverPermission: "roles.assign", targetRole: r, mode: "GIVE" as const, sensitive: r === "ADMIN" })),
  { giverPermission: "employees.manage", targetRole: "SALES_EXECUTIVE", mode: "GIVE", sensitive: false },
  { giverPermission: "employees.manage_sales", targetRole: "SALES_EXECUTIVE", mode: "GIVE", sensitive: false },
  ...["SALES_ADMIN", "MEMBERSHIP", "SALES_EXECUTIVE"].map((r) => (
    { giverPermission: "roles.request", targetRole: r, mode: "REQUEST" as const, sensitive: false })),
];

export type Offer = "GIVE" | "FOUR_EYES" | "REQUEST" | null;

/**
 * How a caller holding {@code held} can get {@code role} to someone: give it, ask a second Admin (four-eyes), ask an
 * Admin (request), or not at all. Same rule as the server's RoleAssignmentPolicy: a sensitive role only via roles.assign,
 * and GIVE wins over REQUEST.
 */
export function offer(rules: RoleRule[], held: ReadonlySet<string>, role: string): Offer {
  const sensitive = rules.some((r) => r.targetRole === role && r.sensitive);
  let give = false;
  let request = false;
  for (const r of rules) {
    if (r.targetRole !== role || !held.has(r.giverPermission)) continue;
    if (sensitive && r.giverPermission !== "roles.assign") continue;
    if (r.mode === "GIVE") give = true; else request = true;
  }
  if (give) return sensitive ? "FOUR_EYES" : "GIVE";
  if (request && !sensitive) return "REQUEST";
  return null;
}

/** Mover rule (D-425, AssignmentService): which job roles a main department allows. Others have no job role yet. */
export const ROLES_FOR_MAIN: Record<string, string[]> = {
  ADMIN: ["ADMIN", "MANAGER"],
  SALES: ["SALES_EXECUTIVE", "SALES_ADMIN"],
  MEMBERSHIP: ["MEMBERSHIP"],
  HOUSEKEEPING: ["HOUSEKEEPING_SUPERVISOR", "HOUSEKEEPER"],   // 2.3-M5, D-481
};

/** The main department a new employee gets for their role (server default, D-433, D-442). */
export const MAIN_FOR_ROLE: Record<string, string> = {
  SALES_EXECUTIVE: "SALES", SALES_ADMIN: "SALES", MEMBERSHIP: "MEMBERSHIP", MANAGER: "ADMIN",
  HOUSEKEEPING_SUPERVISOR: "HOUSEKEEPING", HOUSEKEEPER: "HOUSEKEEPING",
};

/** The roles an Administrator (roles.assign) gives directly with the default rules, in picker order. */
export const GIVABLE_BY_ADMIN: string[] = ROLE_ORDER.filter((r) => offer(DEFAULT_RULES, new Set(["roles.assign"]), r) === "GIVE");
