"use client";

import { createAuth0Client, type Auth0Client } from "@auth0/auth0-spa-js";

/* Guest and member sign-in on the website on Auth0 (2.0-I6a; ADR-006; 2.0 plan §3, 2.7a §4).
 *
 * - App "guest-web" (SPA): Authorization Code + PKCE, token for the API "guest-api". Members and guests sign in with
 *   a 6-digit code sent on WhatsApp (connection "sms", D-342) or with Google (D-167). No passwords anywhere.
 * - Tokens and the rotating refresh token live in memory only (never localStorage). Sessions last 30 days at Auth0
 *   (copied from Keycloak, Q-034).
 * - Auth0 returns only to the site root (infra/auth0 AUTH0_GUEST_WEB_URLS); the page to go back to travels in
 *   appState and AuthReturn (auth-return.tsx) moves there inside the page, so the in-memory tokens are kept.
 * - shortcut: without a custom login domain (Q-091) some browsers block the silent session check after a reload; the
 *   visitor then presses "Sign in" once and Auth0 signs them in without a new code (same as the staff ERP, I5). */

const DOMAIN = process.env.NEXT_PUBLIC_AUTH0_DOMAIN || "";
const CLIENT_ID = process.env.NEXT_PUBLIC_AUTH0_CLIENT_ID || "";
const AUDIENCE = "guest-api";
/** Claims the Auth0 guest-login Action adds (infra/auth0/tenant/actions/guest-login). */
const NS = "https://goldenhills/";

type AppState = { returnTo?: string };

let client: Auth0Client | null = null;
let ready: Promise<boolean> | null = null;
let returnTo: string | null = null;

const later = <T,>(ms: number, value: T) => new Promise<T>((resolve) => setTimeout(() => resolve(value), ms));
const root = () => `${window.location.origin}/`;

async function instance(): Promise<Auth0Client> {
  if (!DOMAIN || !CLIENT_ID) throw new Error("Sign-in is not configured (NEXT_PUBLIC_AUTH0_DOMAIN / NEXT_PUBLIC_AUTH0_CLIENT_ID).");
  if (!client) {
    client = await createAuth0Client({
      domain: DOMAIN,
      clientId: CLIENT_ID,
      authorizationParams: { audience: AUDIENCE, redirect_uri: root() },
      cacheLocation: "memory",
      useRefreshTokens: true,
      useRefreshTokensFallback: true,
    });
  }
  return client;
}

/** True when this page load is Auth0 coming back from its sign-in page. */
function isCallback(): boolean {
  const q = new URLSearchParams(window.location.search);
  return (q.has("code") || q.has("error")) && q.has("state");
}

/**
 * Once per page load: finishes a sign-in redirect, or silently checks for an Auth0 session. An unreachable or slow
 * Auth0 counts as signed out after 8 s, so pages never wait forever; signing in still works.
 */
export function initAuth(): Promise<boolean> {
  if (typeof window === "undefined") return Promise.resolve(false);
  if (!ready) {
    const check = (async () => {
      const c = await instance();
      if (isCallback()) {
        try {
          const result = await c.handleRedirectCallback<AppState>();
          returnTo = result.appState?.returnTo ?? "/membership?welcome=1";
        } catch {
          // An old or reused sign-in link (back button), or Auth0 refused: signed out; one click starts over.
          returnTo = "/";
        }
        window.history.replaceState(null, "", window.location.pathname);
        return c.isAuthenticated();
      }
      try {
        await c.checkSession();
      } catch {
        // no session
      }
      return c.isAuthenticated();
    })().catch(() => false);
    ready = isCallback() ? check : Promise.race([check, later(8000, false)]);
  }
  return ready;
}

/** Where to go after a finished sign-in redirect (read once by AuthReturn), or null. */
export function takeReturnPath(): string | null {
  const p = returnTo;
  returnTo = null;
  return p;
}

export type AuthProfile = { sub: string; email: string; name: string; emailVerified: boolean; phone: string; guestId: string | null };

export async function profile(): Promise<AuthProfile | null> {
  if (!client || !(await client.isAuthenticated())) return null;
  const u = (await client.getUser()) as Record<string, unknown> | undefined;
  if (!u) return null;
  const s = (k: string) => (typeof u[k] === "string" ? (u[k] as string) : "");
  const email = s(NS + "email") || s("email");
  const phone = s(NS + "phone") || s("phone_number");
  const name = [s(NS + "given_name") || s("given_name"), s(NS + "family_name") || s("family_name")].filter(Boolean).join(" ");
  return {
    sub: s("sub"),
    email,
    // A WhatsApp-code account has no name until it is a member; show the number then.
    name: name || email || phone,
    emailVerified: u[NS + "email_verified"] === true,
    phone,
    guestId: s(NS + "guest_id") || null,
  };
}

/** A fresh access token (refreshed when needed), or null when signed out. */
export async function accessToken(): Promise<string | null> {
  if (!(await initAuth()) || !client) return null;
  try {
    return (await client.getTokenSilently()) ?? null;
  } catch {
    return null;
  }
}

/** "+91 98765 43210" → "+919876543210"; a 10-digit Indian number gets +91. Anything else → undefined (no hint). */
export function e164(raw: string | undefined): string | undefined {
  if (!raw) return undefined;
  const d = raw.replace(/[\s()-]/g, "");
  if (/^\+[1-9]\d{7,14}$/.test(d)) return d;
  if (/^[6-9]\d{9}$/.test(d)) return `+91${d}`;
  return undefined;
}

/** Throws when Auth0 can't be reached, so the page shows its own message instead of a browser error page. */
async function ensureReachable() {
  const res = await fetch(`https://${DOMAIN}/.well-known/openid-configuration`, { cache: "no-store" });
  if (!res.ok) throw new Error("The sign-in service is unavailable.");
}

async function go(returnPath: string, params: Record<string, string | undefined>) {
  const c = await instance();
  await ensureReachable();
  await c.loginWithRedirect<AppState>({ appState: { returnTo: returnPath }, authorizationParams: params });
}

/** The Auth0 code page: a 6-digit code on WhatsApp to this mobile (filled in when given). Returns to returnPath. */
export async function signIn(mobile: string | undefined, returnPath: string) {
  await go(returnPath, { connection: "sms", login_hint: e164(mobile) });
}

/** Straight to Google (2.7a §4 "Continue with Google"). */
export async function signInWithGoogle(returnPath: string) {
  await go(returnPath, { connection: "google-oauth2" });
}

/** New account (D-388): the same Auth0 page in sign-up mode, with the mobile filled in. */
export async function register(mobile: string | undefined, returnPath: string) {
  await go(returnPath, { connection: "sms", screen_hint: "signup", login_hint: e164(mobile) });
}

/** Ends the Auth0 session too, then comes back to the site root. */
export async function signOutAuth() {
  if (!client || !(await client.isAuthenticated())) return;
  await client.logout({ logoutParams: { returnTo: root() } });
}
