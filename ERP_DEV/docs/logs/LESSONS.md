# Lessons (append-only)

Mistakes made while building, what caused them, and the rule that prevents them. Read this and the relevant plan
section **before** making a decision. Owner: whoever builds the unit (Claude or a developer).

## 2026-12-02 (Phase 2, Wave 1, sub-phase 2.0 Auth0)

| # | What went wrong | Cause | Rule from now on |
|---|---|---|---|
| L-1 | The staff ERP sign-in page offered "Continue with Google" | Auth0 enables its default Google connection for every new app; the plan (D-167: Google for website guests only) was not checked against the live tenant; the Deploy CLI accepted `enabled_clients: []` without applying it | Read the plan's decisions for the area first. Treat vendor defaults as suspect. `npm run deploy` in infra/auth0 now enforces app↔connection from tenant.yaml and **fails** if erp-web uses anything but staff-db (D-375) |
| L-2 | The staff invite email went to Mailpit instead of Gmail | A dev default was copied from lead-service instead of reading 2.0 plan §2A step 2 ("Gmail SMTP for now") | Follow the plan text literally for each integration (mail, SMS, payments); ask when unsure (D-374) |
| L-3 | Blank page after Auth0 sign-in | The page's Content Security Policy still allowed only Keycloak, blocking the token exchange and the SDK's worker; unit tests mocked the SDK | Auth changes are done only after a **real browser** sign-in with the console open. CSP test added (`web/src/csp.test.ts`, D-376) |
| L-4 | "Failed to fetch" after sign-in; invite "back to ERP" link dead | `web/.env` VITE_API_URL and `ERP_DEV/.env` ERP_WEB_URL still pointed at the retired ngrok tunnel | Before saying "it works", check the `.env` values the change depends on (URLs, hosts) |
| L-5 | First token lifetimes were guesses | The plan says "map the current behaviour"; the Keycloak realm files were not read first | Copy existing behaviour from the source (realm JSON, config) when the plan says so |
| L-6 | Wrong base branch nearly used | `develop` was old pre-fresh-start history (2026-11-30) | Check a branch's history (`git merge-base`) before building on it |
| L-7 | A test passed locally and failed in CI | An async email from one test arrived during another test's "no email" window | Assertions on async side effects name the exact recipient/object |
| L-8 | Deactivation would have failed in production | The HTTP connector used (`HttpURLConnection`) cannot send PATCH; only a WireMock test caught it | Every external API client gets a WireMock (or live) test of each call it makes |
| L-10 | Told Ashish the ERP "asks for the Poppins font" | Guessed from a browser console line instead of checking the code; it came from a Chrome extension (the app uses self-hosted Inter/General Sans, D-141) | Check the code (grep) before explaining a console message |
| L-9 | Service returned 500 `ClassNotFoundException` | The service started while `target/` was being rewritten (and drive D: kept dropping) | After drive trouble or a test build, `mvnw clean` before starting a service for a live test |
