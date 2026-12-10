/**
 * Post-login Action "guest-login" (2.0-I6a; 2.0 plan §2, §5; 2.7a §4; D-164, D-167, D-378, D-380).
 * Runs on every Auth0 login. It only acts on the website app (guest-web):
 *   1. website sign-in only with a WhatsApp code (connection "sms") or Google ("google-oauth2"); anything else refused;
 *   2. Google → member linking (one person = one account, D-164): a Google sign-in whose email Google has VERIFIED
 *      and that equals the email guest-service stored on exactly one member (app_metadata.member_email) is linked to
 *      that member, and the member becomes the signed-in user. Unverified or ambiguous → no link, a separate guest;
 *   3. claims for guest-service and access-service in the access and ID tokens (an Auth0 access token has no
 *      profile otherwise): https://goldenhills/guest_id (our guest_account id, set by guest-service, D-378),
 *      …/email, …/email_verified, …/phone, …/given_name, …/family_name, and …/sid (the Auth0 session, so guest-service
 *      counts each sign-in once, D-128; Auth0 access tokens carry no sid of their own).
 * Linking uses the machine app "guest-linking" (read:users, update:users only, D-380); its secret is an Action secret.
 * Staff (erp-web) and machine logins pass through untouched. Tests: infra/auth0/test/guest-login.test.mjs.
 */
const GUEST_APP = "guest-web";
const CONNECTIONS = ["sms", "google-oauth2"];
const NS = "https://goldenhills/";

async function managementToken(event, api) {
  const cached = api.cache && api.cache.get("mgmt-token");
  if (cached && cached.value) return cached.value;
  const s = event.secrets;
  const res = await fetch(`https://${s.AUTH0_DOMAIN}/oauth/token`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ grant_type: "client_credentials", client_id: s.LINK_CLIENT_ID, client_secret: s.LINK_CLIENT_SECRET,
      audience: `https://${s.AUTH0_DOMAIN}/api/v2/` }),
  });
  if (!res.ok) throw new Error(`guest-login: no Management API token (${res.status})`);
  const t = await res.json();
  if (api.cache) api.cache.set("mgmt-token", t.access_token, { ttl: Math.max(60, (t.expires_in - 300)) * 1000 });
  return t.access_token;
}

/** The single member whose stored email equals this one, or null (none, or more than one: never guess). */
async function findMember(event, token, email) {
  const q = encodeURIComponent(`app_metadata.member_email:"${email.replace(/["\\]/g, "")}" AND identities.connection:"sms"`);
  const res = await fetch(`https://${event.secrets.AUTH0_DOMAIN}/api/v2/users?q=${q}&search_engine=v3&fields=user_id,app_metadata,identities,phone_number`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!res.ok) throw new Error(`guest-login: member search failed (${res.status})`);
  const found = (await res.json()).filter((u) => u.user_id !== event.user.user_id);
  return found.length === 1 ? found[0] : null;
}

async function link(event, token, primaryId) {
  const google = event.user.identities.find((i) => i.provider === "google-oauth2");
  const res = await fetch(`https://${event.secrets.AUTH0_DOMAIN}/api/v2/users/${encodeURIComponent(primaryId)}/identities`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ provider: "google-oauth2", user_id: google.user_id }),
  });
  if (!res.ok) throw new Error(`guest-login: linking failed (${res.status})`);
}

function setClaims(api, user, metadata, session) {
  const claims = {
    sid: session && session.id,
    guest_id: metadata.guest_id,
    email: (user.email || metadata.member_email || "").toLowerCase() || undefined,
    email_verified: user.email ? user.email_verified === true : undefined,
    phone: user.phone_number,
    given_name: user.given_name,
    family_name: user.family_name,
  };
  for (const [k, v] of Object.entries(claims)) {
    if (v === undefined || v === null || v === "") continue;
    api.accessToken.setCustomClaim(NS + k, v);
    api.idToken.setCustomClaim(NS + k, v);
  }
}

exports.onExecutePostLogin = async (event, api) => {
  if (!event.client || event.client.name !== GUEST_APP) return;
  if (!event.connection || !CONNECTIONS.includes(event.connection.name)) {
    api.access.deny("Please sign in with a WhatsApp code or with Google.");
    return;
  }

  let user = event.user;
  let metadata = user.app_metadata || {};
  const onlyGoogle = event.connection.name === "google-oauth2" && (user.identities || []).length === 1;
  if (onlyGoogle && !metadata.guest_id && user.email && user.email_verified === true) {
    try {
      const token = await managementToken(event, api);
      const member = await findMember(event, token, user.email.toLowerCase());
      if (member) {
        await link(event, token, member.user_id);
        api.authentication.setPrimaryUser(member.user_id);
        metadata = member.app_metadata || {};
        user = { ...user, phone_number: member.phone_number };
        console.log(`guest-login: Google linked to member ${member.user_id}`);
      }
    } catch (e) {
      // Linking is a convenience: the guest still signs in (as a separate Google guest) and staff can merge later.
      console.log(String(e.message || e));
    }
  }
  setClaims(api, user, metadata, event.session);
};
