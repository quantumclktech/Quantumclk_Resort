/**
 * Post-login Action "staff-login" (2.0-I3; 2.0 plan §2, §2A, §4; D-190, D-191).
 * Runs on every Auth0 login. It only acts on the staff ERP app (erp-web):
 *   1. staff app + staff connection only;
 *   2. refuses accounts the ERP has disabled (app_metadata.erp_status, set by access-service in 2.0-I4;
 *      the Auth0 "blocked" flag is the main control, this is the safety net);
 *   3. refuses accounts without any ERP job role (no role = no access);
 *   4. puts the ERP job roles into the tokens as https://goldenhills/roles (services map them to ROLE_x;
 *      permissions arrive separately in the standard "permissions" claim, because erp-api has RBAC on);
 *   5. asks for the OTP per role: ADMIN every login; MANAGER, SALES_ADMIN, MEMBERSHIP, SALES_EXECUTIVE,
 *      HOUSEKEEPING_SUPERVISOR and HOUSEKEEPER on a new device or after 7 days (D-191, D-435, D-481).
 *      Sales Executives use the authenticator app until the WhatsApp phone factor exists (2.0-I6, D-366).
 *      A step-up sign-in (the ERP asks with acr_values multi-factor, D-191) always asks for the OTP, remembered or not;
 *   5b. puts where the employee works into both tokens (2.2-R3, D-422): https://goldenhills/property_id (code) and
 *      https://goldenhills/departments (codes, primary first), copied from app_metadata.erp_scope, which access-service
 *      keeps in step with access_db. No or malformed erp_scope = no scope claims, and the login still works during the
 *      rollout (D-424); services treat that as "no scope". Set on refresh too, so a refreshed token keeps them;
 *   5c. puts the employee's full name into the access token as https://goldenhills/name (Q-221, D-483): room history,
 *      "Cleaned by" and "changed by" show it. access-service keeps the name in Auth0 in step with the ERP. An account
 *      without a real name (Auth0 then fills in the email) gets no claim; services show the account id instead;
 *   6. puts https://goldenhills/mfa_time (epoch seconds) into the access token when this sign-in includes an OTP, so
 *      access-service can check "OTP in the last 5 minutes" for risky actions. Auth0 keeps amr/auth_time out of
 *      access tokens (found by the 2.0-I9a browser test, Q-211); a refresh never gets the claim.
 * Website (guest-web) and machine-to-machine logins pass through untouched.
 * Tests: infra/auth0/test/staff-login.test.mjs (npm test).
 */
const STAFF_APP = "erp-web";
const STAFF_CONNECTION = "staff-db";
const ROLES_CLAIM = "https://goldenhills/roles";
const MFA_TIME_CLAIM = "https://goldenhills/mfa_time";
const PROPERTY_CLAIM = "https://goldenhills/property_id";
const DEPARTMENTS_CLAIM = "https://goldenhills/departments";
const NAME_CLAIM = "https://goldenhills/name";
const NAME_MAX = 100;   // the services' label columns
/** Same shapes as access_db V8 (property.code, department.code). */
const PROPERTY_CODE = /^[A-Z][A-Z0-9_]{1,19}$/;
const DEPARTMENT_CODE = /^[A-Z][A-Z0-9_]{1,29}$/;
/** What the ERP sends for a step-up sign-in (web/src/auth.ts stepUp). */
const MFA_ACR = "http://schemas.openid.net/pape/policies/2007/06/multi-factor";
/** ERP job roles known to this tenant (2.2 adds more through tenant.yaml). */
const STAFF_ROLES = ["ADMIN", "MANAGER", "SALES_ADMIN", "MEMBERSHIP", "SALES_EXECUTIVE", "HOUSEKEEPING_SUPERVISOR", "HOUSEKEEPER"];
/** OTP rule per role, strictest first. remember = may skip the OTP on a known device (7 days, guardianSettings). */
const MFA_RULES = [
  { role: "ADMIN", remember: false },
  { role: "MANAGER", remember: true },
  { role: "SALES_ADMIN", remember: true },   // 2.2-R5, D-435
  { role: "MEMBERSHIP", remember: true },
  { role: "SALES_EXECUTIVE", remember: true },
  { role: "HOUSEKEEPING_SUPERVISOR", remember: true },   // 2.3-M5, D-481
  { role: "HOUSEKEEPER", remember: true },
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

  const scope = metadata.erp_scope;
  if (scope && typeof scope.property === "string" && PROPERTY_CODE.test(scope.property) && Array.isArray(scope.departments)) {
    const departments = [...new Set(scope.departments.filter((d) => typeof d === "string" && DEPARTMENT_CODE.test(d)))];
    for (const token of [api.accessToken, api.idToken]) {
      token.setCustomClaim(PROPERTY_CLAIM, scope.property);
      token.setCustomClaim(DEPARTMENTS_CLAIM, departments);
    }
  }

  const name = typeof event.user.name === "string" ? event.user.name.trim() : "";
  if (name && !name.includes("@")) {
    api.accessToken.setCustomClaim(NAME_CLAIM, name.slice(0, NAME_MAX).trim());
  }

  const rule = MFA_RULES.find((r) => roles.includes(r.role));
  const transaction = event.transaction || {};
  const stepUp = (transaction.acr_values || []).includes(MFA_ACR);
  if (rule) {
    api.multifactor.enable("any", { allowRememberBrowser: rule.remember && !stepUp });
  }

  // When did this sign-in pass an OTP? Never claimed on a refresh: no one typed a code then.
  if (transaction.protocol === "oauth2-refresh-token") return;
  let mfaTime = null;
  if (rule && (!rule.remember || stepUp)) {
    // The OTP is forced right after this Action; Auth0 issues no token unless it is passed. So "now" is its time.
    mfaTime = Math.floor(Date.now() / 1000);
  } else {
    // A remembered browser may skip the OTP: only an OTP already done in this session counts, with its own time.
    const done = ((event.authentication && event.authentication.methods) || []).filter((m) => m.name === "mfa" && m.timestamp);
    if (done.length) mfaTime = Math.max(...done.map((m) => Math.floor(Date.parse(m.timestamp) / 1000)));
  }
  if (mfaTime) api.accessToken.setCustomClaim(MFA_TIME_CLAIM, mfaTime);
};
