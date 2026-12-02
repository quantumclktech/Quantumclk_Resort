// Auth0 sign-in for employees (2.0-I5, ADR-006): Authorization Code + PKCE, tokens and the rotating refresh token kept in
// memory only (AUTHENTICATION.md §5). Audience erp-api; the services also check that the token came from this app (D-369).
import { createAuth0Client, type Auth0Client } from "@auth0/auth0-spa-js";
import { config } from "./config";

export interface Session {
  /** Returns a valid access token (refreshed when needed), or throws if the session ended. */
  token(): Promise<string>;
  /** Forces a new token, e.g. after the API said 401. */
  refresh(): Promise<string>;
  login(): Promise<void>;
  logout(): Promise<void>;
  /** Signs in again with the OTP for a risky action (401 STEP_UP_REQUIRED, D-191). */
  stepUp(): Promise<void>;
}

/** Asks Auth0 for multi-factor authentication on this sign-in. */
const MFA = "http://schemas.openid.net/pape/policies/2007/06/multi-factor";
// BASE_URL is "/erp/": the ERP lives under /erp/ on the shared origin (D-124); must be an allowed callback in infra/auth0.
const home = () => window.location.origin + import.meta.env.BASE_URL;

/** The email the invite link returns with (?login_hint=…), to pre-fill the sign-in page (2.0 plan §2A step 5). */
export function loginHint(search: string): string | undefined {
  return new URLSearchParams(search).get("login_hint") ?? undefined;
}

/** Why Auth0 sent the user back without signing them in (e.g. the staff-login rule refused), or undefined. */
export function signInError(search: string): string | undefined {
  const q = new URLSearchParams(search);
  if (!q.has("error")) return undefined;
  return q.get("error_description") || "Sign-in was refused. Please try again or contact your administrator.";
}

let client: Auth0Client;

/** Completes a sign-in redirect, or tries a silent session check on page load. */
export async function initAuth(): Promise<boolean> {
  client = await createAuth0Client({
    domain: config.auth0Domain,
    clientId: config.auth0ClientId,
    authorizationParams: { audience: config.audience, redirect_uri: home() },
    cacheLocation: "memory",
    useRefreshTokens: true,
    // shortcut: without a custom login domain (I7) the silent check runs in a third-party iframe that browsers may
    // block, so after a page reload staff may need to press "Sign in" once (Auth0 then signs them in without a password).
    useRefreshTokensFallback: true,
  });
  const query = new URLSearchParams(window.location.search);
  if (query.has("code") && query.has("state")) {
    try {
      await client.handleRedirectCallback();
      return true;
    } catch {
      // An old or reused sign-in link (e.g. the browser's back button): show the sign-in page; one click starts over.
      return false;
    } finally {
      window.history.replaceState({}, document.title, import.meta.env.BASE_URL);
    }
  }
  try {
    await client.checkSession();
  } catch {
    // no session yet: show the sign-in page
  }
  return client.isAuthenticated();
}

/** A token or an error: "no token" means the session ended, which the API client turns into "sign in again". */
async function required(token: Promise<string | undefined>): Promise<string> {
  const t = await token;
  if (!t) throw new Error("No access token: the session has ended.");
  return t;
}

export const session: Session = {
  token: () => required(client.getTokenSilently()),
  refresh: () => required(client.getTokenSilently({ cacheMode: "off" })),
  login: () => client.loginWithRedirect({ authorizationParams: { login_hint: loginHint(window.location.search) } }),
  // Ends the Auth0 session too, then comes back to the ERP sign-in page.
  logout: () => client.logout({ logoutParams: { returnTo: home() } }),
  stepUp: () => client.loginWithRedirect({ authorizationParams: { acr_values: MFA, max_age: 300 } }),
};
