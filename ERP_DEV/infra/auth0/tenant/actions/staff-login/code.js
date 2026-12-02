/**
 * Post-login Action "staff-login" (2.0-I3; 2.0 plan §2, §2A, §4; D-190, D-191).
 * Runs on every Auth0 login. It only acts on the staff ERP app (erp-web):
 *   1. staff app + staff connection only;
 *   2. refuses accounts the ERP has disabled (app_metadata.erp_status, set by access-service in 2.0-I4;
 *      the Auth0 "blocked" flag is the main control, this is the safety net);
 *   3. refuses accounts without any ERP job role (no role = no access);
 *   4. puts the ERP job roles into the tokens as https://goldenhills/roles (services map them to ROLE_x;
 *      permissions arrive separately in the standard "permissions" claim, because erp-api has RBAC on);
 *   5. asks for the OTP per role: ADMIN every login; MANAGER and SALES_EXECUTIVE on a new device or after 7 days.
 *      Sales Executives use the authenticator app until the WhatsApp phone factor exists (2.0-I6, D-366).
 * Website (guest-web) and machine-to-machine logins pass through untouched.
 * Tests: infra/auth0/test/staff-login.test.mjs (npm test).
 */
const STAFF_APP = "erp-web";
const STAFF_CONNECTION = "staff-db";
const ROLES_CLAIM = "https://goldenhills/roles";
/** ERP job roles known to this tenant (2.2 adds more through tenant.yaml). */
const STAFF_ROLES = ["ADMIN", "MANAGER", "SALES_EXECUTIVE"];
/** OTP rule per role, strictest first. remember = may skip the OTP on a known device (7 days, guardianSettings). */
const MFA_RULES = [
  { role: "ADMIN", remember: false },
  { role: "MANAGER", remember: true },
  { role: "SALES_EXECUTIVE", remember: true },
];

exports.onExecutePostLogin = async (event, api) => {
  if (!event.client || event.client.name !== STAFF_APP) {
    return;
  }
  if (!event.connection || event.connection.name !== STAFF_CONNECTION) {
    api.access.deny("The staff ERP only accepts staff accounts.");
    return;
  }

  const metadata = (event.user && event.user.app_metadata) || {};
  if (metadata.erp_status === "DISABLED") {
    api.access.deny("This account has been disabled. Please contact your administrator.");
    return;
  }

  const assigned = (event.authorization && event.authorization.roles) || [];
  const roles = assigned.filter((r) => STAFF_ROLES.includes(r));
  if (roles.length === 0) {
    api.access.deny("This account has no ERP role yet. Please contact your administrator.");
    return;
  }

  api.accessToken.setCustomClaim(ROLES_CLAIM, roles);
  api.idToken.setCustomClaim(ROLES_CLAIM, roles);

  const rule = MFA_RULES.find((r) => roles.includes(r.role));
  if (rule) {
    api.multifactor.enable("any", { allowRememberBrowser: rule.remember });
  }
};
