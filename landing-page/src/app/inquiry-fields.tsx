"use client";

/* Two fields every public inquiry form sends to the ERP (lead-service, 2.6a-L0):
 *
 * - Consent: the API refuses an inquiry without it (DPDP). The wording is a PLACEHOLDER until the client
 *   gives the final text (open question Q-142); the ERP stores notice version "inquiry-v0-placeholder".
 *   Change the two together.
 * - Honeypot "website": invisible to people (moved off-screen, hidden from screen readers, skipped by Tab,
 *   no autofill), but naive bots fill every field. Anything typed there makes the API drop the inquiry
 *   while still answering "sent", so the bot learns nothing. */

export const CONSENT_TEXT =
  "I agree that Golden Hills Resort may contact me about this inquiry and keep my details for that purpose.";

export function InquiryConsent({ checked, onChange, id = "inquiry-consent" }: {
  checked: boolean;
  onChange: (checked: boolean) => void;
  id?: string;
}) {
  return (
    <label className="inquiry-consent" htmlFor={id}>
      <input id={id} type="checkbox" required checked={checked} onChange={(e) => onChange(e.target.checked)} />
      <span>{CONSENT_TEXT}</span>
    </label>
  );
}

export function Honeypot({ value, onChange }: { value: string; onChange: (value: string) => void }) {
  return (
    <div aria-hidden="true" style={{ position: "absolute", left: "-10000px", width: 1, height: 1, overflow: "hidden" }}>
      <label>
        Website
        <input type="text" name="website" tabIndex={-1} autoComplete="off" value={value} onChange={(e) => onChange(e.target.value)} />
      </label>
    </div>
  );
}
