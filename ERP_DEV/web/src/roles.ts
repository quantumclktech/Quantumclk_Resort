// Job role names and the roles the ERP may give (2.2-R5, D-433). The server decides every change; this only labels
// and offers. ADMIN and MANAGER come from the bootstrap or Auth0, never from the ERP, until 2.2-R6.

/** Friendly names for the job roles (REQ-IAM-008). Unknown roles fall through unchanged. */
export const ROLE_LABELS: Record<string, string> = {
  ADMIN: "Administrator",
  MANAGER: "Manager",
  SALES_ADMIN: "Sales Admin",
  MEMBERSHIP: "Membership",
  SALES_EXECUTIVE: "Sales Executive",
};

/** The roles an Administrator (roles.assign) can give from the ERP, in the order the pickers show them (JobRole.GIVEN_FROM_ERP). */
export const GIVEN_FROM_ERP = ["SALES_EXECUTIVE", "SALES_ADMIN", "MEMBERSHIP"] as const;

/** Mover rule (D-425, AssignmentService): which job roles a main department allows. Others have no job role yet. */
export const ROLES_FOR_MAIN: Record<string, string[]> = {
  ADMIN: ["ADMIN", "MANAGER"],
  SALES: ["SALES_EXECUTIVE", "SALES_ADMIN"],
  MEMBERSHIP: ["MEMBERSHIP"],
};

/** The main department a new employee gets for their role (server default, D-433). */
export const MAIN_FOR_ROLE: Record<string, string> = { SALES_EXECUTIVE: "SALES", SALES_ADMIN: "SALES", MEMBERSHIP: "MEMBERSHIP" };
