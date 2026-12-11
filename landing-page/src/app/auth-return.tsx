"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { initAuth, takeReturnPath } from "./guest-auth";

/* Auth0 returns to the site root only (infra/auth0 AUTH0_GUEST_WEB_URLS). When this page load is that return, finish
 * the sign-in and move, inside the page, to where the visitor started (guest-auth.ts appState), so the in-memory
 * tokens are kept. Renders nothing. */

/** Only a path on this site ("/membership?welcome=1"), never another origin or a javascript: URL. */
export function safePath(p: string | null): string | null {
  return p && p.startsWith("/") && !p.startsWith("//") && !p.startsWith("/\\") ? p : null;
}

export default function AuthReturn() {
  const router = useRouter();
  useEffect(() => {
    const q = new URLSearchParams(window.location.search);
    if (!q.has("state") || !(q.has("code") || q.has("error"))) return;
    void initAuth().then(() => {
      const to = safePath(takeReturnPath());
      if (to && to !== "/") router.replace(to);
    });
  }, [router]);
  return null;
}
