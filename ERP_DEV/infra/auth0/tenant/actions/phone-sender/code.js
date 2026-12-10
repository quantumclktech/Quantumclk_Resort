/**
 * Custom phone provider Action "phone-sender" (2.0-I6a; 2.0 plan §2, 2.7a §4; D-342, D-381, D-382; ADR-006 Q-199).
 * Auth0 calls it whenever it must send a phone message: the 6-digit sign-in code for guests and members (passwordless
 * phone connection "sms") and, later, the staff phone OTP factor. Two modes, chosen by the secret PHONE_MODE:
 *   - "whatsapp": sends the code with the WhatsApp Cloud API as an Authentication-category template (code in the body
 *     and in the copy-code button). Only codes are sent; other notices (blocked account, breached password) have no
 *     approved template, so they are logged and skipped.
 *   - "mock" (dev only, D-382): no message; the code is written to the Auth0 Action log, so a developer can sign in
 *     without a WhatsApp sender. Refused unless the tenant is the one named in DEV_TENANT_ID.
 * Secrets (Auth0 Action secrets, filled from ERP_DEV/.env by scripts/run.mjs; never in the repo):
 *   PHONE_MODE, DEV_TENANT_ID, WHATSAPP_PHONE_NUMBER_ID, WHATSAPP_ACCESS_TOKEN, WHATSAPP_OTP_TEMPLATE,
 *   WHATSAPP_OTP_TEMPLATE_LANG, WHATSAPP_API_VERSION.
 * Tests: infra/auth0/test/phone-sender.test.mjs (npm test).
 */
const CODE_TYPES = ["otp_verify", "otp_enroll", "change_phone"];

/** "+919876543212" → "+91 98******12": enough to tell numbers apart in a log, not enough to read one. */
function masked(phone) {
  const p = String(phone || "");
  return p.length < 8 ? "***" : `${p.slice(0, 3)} ${p.slice(3, 5)}${"*".repeat(p.length - 7)}${p.slice(-2)}`;
}

exports.onExecuteCustomPhoneProvider = async (event) => {
  const n = event.notification || {};
  const s = event.secrets || {};
  const mode = s.PHONE_MODE;

  if (mode === "mock") {
    if (!s.DEV_TENANT_ID || !event.tenant || event.tenant.id !== s.DEV_TENANT_ID) {
      throw new Error("phone-sender: mock mode is allowed only on the dev tenant");
    }
    console.log(`DEV ONLY (mock sender) ${n.message_type} for ${masked(n.recipient)}: code ${n.code ?? "(none)"}`);
    return;
  }

  if (mode !== "whatsapp") {
    throw new Error(`phone-sender: unknown PHONE_MODE "${mode}"`);
  }
  if (!CODE_TYPES.includes(n.message_type)) {
    console.log(`phone-sender: no WhatsApp template for ${n.message_type}; not sent to ${masked(n.recipient)}`);
    return;
  }
  if (!n.code) {
    throw new Error(`phone-sender: ${n.message_type} without a code`);
  }
  for (const k of ["WHATSAPP_PHONE_NUMBER_ID", "WHATSAPP_ACCESS_TOKEN", "WHATSAPP_OTP_TEMPLATE"]) {
    if (!s[k] || s[k] === "unset") throw new Error(`phone-sender: secret ${k} is missing`);
  }

  const version = s.WHATSAPP_API_VERSION && s.WHATSAPP_API_VERSION !== "unset" ? s.WHATSAPP_API_VERSION : "v23.0";
  const res = await fetch(`https://graph.facebook.com/${version}/${s.WHATSAPP_PHONE_NUMBER_ID}/messages`, {
    method: "POST",
    headers: { Authorization: `Bearer ${s.WHATSAPP_ACCESS_TOKEN}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      messaging_product: "whatsapp",
      to: String(n.recipient).replace(/^\+/, ""),
      type: "template",
      template: {
        name: s.WHATSAPP_OTP_TEMPLATE,
        language: { code: s.WHATSAPP_OTP_TEMPLATE_LANG && s.WHATSAPP_OTP_TEMPLATE_LANG !== "unset" ? s.WHATSAPP_OTP_TEMPLATE_LANG : "en_US" },
        components: [
          { type: "body", parameters: [{ type: "text", text: n.code }] },
          { type: "button", sub_type: "url", index: "0", parameters: [{ type: "text", text: n.code }] },
        ],
      },
    }),
  });
  if (!res.ok) {
    // Meta's error text names the problem (template, number, token); it holds no secret.
    const detail = (await res.text().catch(() => "")).slice(0, 300);
    throw new Error(`phone-sender: WhatsApp refused the message (${res.status}) ${detail}`);
  }
  console.log(`phone-sender: ${n.message_type} sent on WhatsApp to ${masked(n.recipient)}`);
};

exports.masked = masked;
