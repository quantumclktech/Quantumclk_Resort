"use client";

import { useEffect, useState } from "react";
import { e164, initAuth, signIn, signInWithGoogle } from "./guest-auth";

/* Sign-in for /profile and the membership page (unit 3.30; D-123, D-142; Auth0 since 2.0-I6a, D-389).
 *
 * The mobile number only. "Sign in" opens the secure Golden Hills page (Auth0), which sends a 6-digit code on
 * WhatsApp to that number; "Continue with Google" goes straight to Google. No password anywhere (D-342). Back on
 * /membership the member sees their real card (guest-session.ts).
 *
 * The welcome email links to /membership?login_hint=<mobile> (2.7a §4): when the visitor is not signed in, the code
 * page opens at once with the number filled in. */

const RETURN = "/membership?welcome=1";

export default function ProfileSignIn({ compact = false }: { compact?: boolean }) {
  const [mobile, setMobile] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const hint = new URLSearchParams(window.location.search).get("login_hint") ?? "";
    if (!hint || window.location.pathname !== "/membership") return;
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setMobile(hint);
    void initAuth().then((signedIn) => {
      if (signedIn) return;
      setBusy(true);
      signIn(hint, RETURN).catch(() => {
        setError("We could not reach the sign-in service. Please try again in a moment.");
        setBusy(false);
      });
    });
  }, []);

  async function start(action: () => Promise<void>) {
    setBusy(true);
    try {
      await action();
    } catch {
      setError("We could not reach the sign-in service. Please try again in a moment.");
      setBusy(false);
    }
  }

  function submit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    if (!e164(mobile)) return setError("Enter your mobile number with the country code, e.g. +91 98765 43210.");
    void start(() => signIn(mobile.trim(), RETURN));
  }

  return (
    <div className={`psign${compact ? " is-compact" : ""}`}>
      <form className="psign-form" onSubmit={submit} noValidate>
        <label>
          <span>Mobile number (WhatsApp)</span>
          <input
            type="tel"
            inputMode="tel"
            autoComplete="tel"
            value={mobile}
            onChange={(e) => setMobile(e.target.value)}
            placeholder="+91 98765 43210"
            required
          />
        </label>
        <p className="psign-note">Next, on the secure Golden Hills page, enter the 6-digit code we send to your WhatsApp.</p>
        {error && <p className="psign-error" role="alert">{error}</p>}
        <button type="submit" className="psign-btn" disabled={busy}>{busy ? "Opening…" : "Sign in"}</button>
        <button type="button" className="psign-btn psign-alt" disabled={busy} onClick={() => { setError(null); void start(() => signInWithGoogle(RETURN)); }}>
          Continue with Google
        </button>
      </form>
    </div>
  );
}
