# web — Staff ERP (React + TypeScript + Vite)

- **Responsibility:** employee sign-in (ERP sign-in page → **Auth0** hosted login since 2.0-I5, code flow + PKCE via `@auth0/auth0-spa-js`, OTP per role; refusal reason shown on the sign-in page; risky actions → OTP sign-in on 401 `STEP_UP_REQUIRED`), session handling (tokens in memory, refresh before expiry, one retry after a 401, sign-in again on a second 401, 403 → "no access"), dashboard built from `GET /api/v1/me`, sign-out (ends the Auth0 session). Menus are visibility only; the backend enforces access.
- **Port (dev):** 5173 (fixed; an allowed origin of the Auth0 erp-web app in dev, with http://localhost:8088 through Caddy). Start with `npx vite --host 127.0.0.1` so Caddy can reach it.
- **Stack:** React 19.3.1, TypeScript 7.0.2, Vite 8.3.8, Vitest 5.1.0 + Testing Library + jsdom, oxlint, @auth0/auth0-spa-js 2.30.0 (D-362; keycloak-js removed in 2.0-I5).
- **Design:** `docs/02-architecture/identity/AUTHENTICATION.md` §5–6.

## Status (increment 1)
| Slice | Done |
|---|---|
| S4 shell | ✅ sign-in page (no password field in the ERP), sign-in redirect (Keycloak then, Auth0 since 2.0-I5), `/me` dashboard + module menu, "ERP record not set up" message, sign-out |
| S5 Employees screen | ✅ list with readable account status, Add employee (Idempotency-Key per submission, server field errors inline), Retry for stuck invites; add/retry hidden without `employees.manage` |
| S6 account actions | ✅ Deactivate/Activate and role change ask for a reason (stored in the audit); Resend invite; role selector only with `roles.assign`; Audit log page (`#audit`, ADMIN) |
| 2.2-R4 permissions | ✅ `src/permissions.tsx`: `PermissionsProvider` (fed from `/me`), `usePermission(code)`, `<Can permission=…>` for the console's checks; a `#module` link the account lacks shows "You don't have access to …" with a way home (an unknown hash just opens home); an account with no modules sees "Your account has no ERP screens yet. Ask an administrator."; a 403 shows "You don't have permission to do this." `App.test.tsx` reads the permission catalogue and checks every module has a label, icon and line (vite allows that folder in test mode only). UX only: the backend checks every request |
| 2.2-P1 role previews | ✅ `src/dashboards/`: previews of the eight planned roles' home screens with made-up sample data (D-437): Reception, Reservations Manager, Housekeeping Supervisor, Housekeeper, Accounts, Maintenance, Spa / Facilities, Owner. Sidebar "Role previews" (`#previews`, `#previews/<slug>`) only with `roles.assign` and `VITE_ROLE_PREVIEWS`. Each screen reads a `DashboardSource<T>` (`sample` now; the role's unit adds an API source with the same view model in `types.ts`). Shared widgets in `widgets.tsx` (StatTile, ListCard, Card, AlertList, BarList, Timeline, TrendChart with a table view); no chart library, no API call; buttons say "Not connected yet". Not roles: AUTHENTICATION §3 |
| 2.2-R5 roles | ✅ `src/roles.ts`: role names (ADMIN "Administrator", SALES_ADMIN "Sales Admin", MEMBERSHIP "Membership"), the three roles the ERP gives and the mover rule table. Employees: role picker on Add employee and a *Change role* drawer with `roles.assign`; with only `employees.manage_sales` the row buttons show on Sales Executive rows only, no Departments. A 403 with its own code (e.g. `SALES_EXECUTIVES_ONLY`) shows the server's message. AUTHENTICATION §8 |
| 2.2-R6a access governance | ✅ `src/roles.ts`: the assignable-roles rules from `GET /api/v1/admin/role-rules` (V10 defaults while it fails) and `offer()` (give / four-eyes / request, same rule as the server). Employees tabs: **Role requests** (`roles.request` or `roles.assign`: approve / reject others' requests, cancel your own; never approve your own), **Permissions** (`roles.assign`: catalogue with sensitive flag and holders). Names in the roster open the **staff page** `#employees/staff/<id>` (role, its permissions with `roles.assign`, open request, access history with `audit.read`). Change role: roles needing approval say so and send a request; an Administrator can be lowered to Manager; Add employee offers Manager. `src/Access.tsx` |
| 2.2-R6b temporary access | ✅ `src/Grants.tsx`: on the staff page a **Temporary access** section (everyone with `employees.read` sees active grants with the time left and the history); with `grants.manage` **Give temporary access** (picker: only permissions in use, held by you, not from the role, none already open; sensitive ones marked "needs a second Administrator"; hours or days, at most 7 days; reason) and **Revoke** (asks a reason). The Requests tab adds **Temporary access requests** (another Administrator approves or rejects; the requester cancels). Permissions shows "+ N temporary". `useHeldPermissions()` in `src/permissions.tsx` |

## Commands
```bash
cd ERP_DEV/web
npm ci
npm run lint     # ✅ 0 problems
npm test         # ✅ 138 tests (2026-12-24)
npm run build    # ✅ tsc -b + vite build
npm run dev      # http://localhost:5173/erp/ (needs the infra stack, access-service and api-gateway running)
```
Settings (not secrets; copy `.env.example` to `.env.local` only to change them): `VITE_API_URL` (**leave empty**: same origin), `VITE_AUTH0_DOMAIN`, `VITE_AUTH0_CLIENT_ID` (erp-web's Client ID), `VITE_ROLE_PREVIEWS` (empty: previews on in dev, off in a build; `true` / `false` to force).

`index.html` sets a Content-Security-Policy that allows the app itself, the gateway and the Auth0 tenant (`%VITE_AUTH0_DOMAIN%`, filled in by Vite) plus `worker-src blob:` for the SDK (D-376); `src/csp.test.ts` guards it.
