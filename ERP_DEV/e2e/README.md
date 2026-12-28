# Browser end-to-end tests (staff sign-in)

A real browser (your installed Google Chrome) clicks through staff sign-in against the **Auth0 dev tenant**: password, authenticator code, invite email, Reset OTP and deactivation (2.0-I9a, D-402). It runs **on your machine only** and is not part of the default CI, because it needs the internet, the dev tenant and secrets (2.0 plan §11 #8). The list of all sign-in security checks is in [SECURITY-TESTS.md](../docs/02-architecture/identity/SECURITY-TESTS.md).

## What one run does (`tests/staff.spec.ts`, about 1 minute)
1. The **E2E Admin** signs in with password and authenticator code and lands on Employees.
2. The Admin adds a Sales Executive named `E2E Exec …`. The invite email arrives in Mailpit; the test checks that it names the role and holds a link, with no password or code in it.
3. The link sets the password, and a second visit no longer offers the form. The first sign-in enrols an authenticator (the test reads the setup key from "Trouble Scanning?" and confirms the recovery-code page), then opens Memberships. The status changes from Invited to Active.
4. The Admin presses **Reset OTP**, so the next sign-in asks for a new authenticator.
5. The Admin presses **Deactivate**. The person's still-open browser gets 401 on its next API call, and a fresh sign-in is refused.
6. Clean-up: every other `E2E Exec` left from earlier runs is deactivated. Accounts are not deleted, because the audit is append-only (D-403).

## Four-eyes (`tests/four-eyes.spec.ts`, 2.2-R6a, D-445)
1. The E2E Admin adds a **Manager** `E2E Mgr …`, who sets a password from the invite, enrols an authenticator and signs in; there is no Audit log in their menu.
2. The E2E Admin asks for that Manager to become **Administrator**. This is a four-eyes request (D-224), and the E2E Admin is offered no Approve button on it (requester ≠ approver, D-444).
3. The **second E2E Admin** signs in and approves it. The Manager's next click asks them to sign in again, and they come back with the Administrator menu (Audit log, Permissions tab).
4. Clean-up: the test Managers of this and earlier runs are deactivated.

These tests are skipped when `E2E_ADMIN2_PASSWORD` / `E2E_ADMIN2_TOTP_SECRET` are not set.

## Temporary access (`tests/grants.spec.ts`, 2.2-R6b, D-453…D-456)
1. The E2E Admin adds a **Sales Executive** `E2E Exec …`, who signs in; there is no Audit log in their menu.
2. The E2E Admin opens their staff page and gives **View the audit log** for 1 hour. The Sales Executive's next click is refused once (permission-change marker), the app signs in again, and the Audit log is in the menu and opens.
3. The E2E Admin revokes it; the next click takes the Audit log away.
4. The E2E Admin gives **Manage employees** (sensitive): it waits, and the **second E2E Admin** approves it under *Temporary access requests*.
5. Clean-up (also after a failure): the Sales Executive is deactivated, which ends their grants.

Skipped without the second E2E Admin. Steps 2–4 are skipped, with the reason "Q-217", while the ADMIN role on the tenant lacks `grants.manage` (the slice 1 roles deploy is refused by the Auth0 plan).

## Rooms (`tests/rooms.spec.ts`, 2.3-M2 D-463…D-465; status 2.3-M3 D-467…D-471; blocks 2.3-M4 D-472…D-476)
1. The E2E Admin opens **Rooms**. On an empty `pms_db` they run the guided setup from scratch (one room type `E2E Cottage …`, one zone, two rooms by list); when rooms already exist they use **Add rooms**. The two new rooms are in the list.
2. The E2E Admin archives one with a reason; it leaves the list.
3. The other new room shows **Vacant dirty**; the Admin uses its status menu: Start cleaning → Mark clean → Pass inspection, and it shows **Ready**. **Edit** shows those changes in the status history.

4. The Admin clicks **Block** on that room, chooses **Out of service** (today to today) and saves: it shows "Out of service until …". On the **Blocks** tab the block is Running; **Release** (with a reason) brings the room back as **Vacant dirty**.

Clean-up releases any block the run left running, then archives the other room (nothing is ever deleted; the numbers have a random part so reruns don't collide).

Needs pms-service running (`ERP_DEV/run-pms-service.sh` or `.ps1`). Skipped, with the reason "Q-217", while the ADMIN role on the tenant lacks `rooms.read` / `rooms.configure` the four status permissions and `rooms.block` (the roles deploy is refused by the Auth0 plan). Note: on an empty `pms_db` the first run fills it with the test room type; set `PMS_DEV_SEED=true` before the first start of pms-service if you'd rather have the 36 dev rooms there.

## Room board and housekeeping (`tests/housekeeping.spec.ts`, 2.3-M5, D-478…D-482)
1. The E2E Admin adds one room and keeps the **Board** open: the room is **Vacant dirty**, and the board says **Live**.
2. In a second page, sized like a phone, the same person opens **Housekeeping → My rooms** and presses **Start**, then **Finish**. The first page shows "Being cleaned", then **Vacant clean**, without a reload.
3. **Inspection → Pass**: the board shows **Ready**.

Clean-up archives the room. Needs pms-service, with inspection switched on (the default). Skipped, with the reason "Q-217", while the ADMIN role lacks the room and housekeeping permissions.

## One-time setup
1. Run the dev stack as in [DAY-ONE](../docs/00-onboarding/DAY-ONE.md): compose stack (with Mailpit), the 4 services, and the ERP on http://localhost:5173.
2. Install the package: `cd ERP_DEV/e2e; npm ci`. No browser download is needed, because it uses the installed Google Chrome.
3. Create the **E2E Admin** (dev tenant only; the script refuses any other tenant, D-407): `npm run create-admin`.
   - Expected output: `Auth0 user created …`, `ERP employee row created (ADMIN, INVITED)`, `Setup email sent to Mailpit …`.
   - Then open http://localhost:8025, follow the link, and set a password of 12 or more characters.
   - Sign in at the ERP as **Sales Admin** (use a private window). On the QR page, click **Trouble Scanning?**, copy the setup key, and add it to your authenticator app.
4. Add to `ERP_DEV/.env` (never commit it):
   ```
   E2E_ADMIN_PASSWORD=<the password>
   E2E_ADMIN_TOTP_SECRET=<the setup key>
   ```
   Optional: `E2E_ADMIN_EMAIL` (default `e2e.admin@goldenhills.local`) and `E2E_ADMIN_MOBILE` (default `+919000000001`).
5. For the four-eyes test, create the **second E2E Admin** the same way: run `npm run create-admin2` (`e2e.admin2@goldenhills.local`, main department ADMIN), follow its email in Mailpit, and add to `ERP_DEV/.env`:
   ```
   E2E_ADMIN2_PASSWORD=<the password>
   E2E_ADMIN2_TOTP_SECRET=<the setup key>
   ```
   Optional: `E2E_ADMIN2_EMAIL`, `E2E_ADMIN2_MOBILE` (default `+919000000002`). The script also gives a new E2E Admin its main department ADMIN (2.2-R3); the account sync copies it to Auth0.

## Each run
1. Stop the normal access-service (port 8091). Start it in E2E mode, which sends invite emails to Mailpit and syncs statuses every 15 s; `.env` is not changed (D-408):
   ```powershell
   Get-NetTCPConnection -LocalPort 8091 -State Listen | ForEach-Object { Stop-Process -Id $_.OwningProcess -Force }
   powershell -ExecutionPolicy Bypass -File ERP_DEV\e2e\run-access-service-e2e.ps1
   ```
   Linux/macOS: stop the process listening on 8091 (`ss -ltnp 'sport = :8091'` shows its pid), then `ERP_DEV/e2e/run-access-service-e2e.sh`.
2. In another terminal: `cd ERP_DEV/e2e; npm run e2e`. Expected: `19 passed` (`9 passed`, `10 skipped` without the second E2E Admin; `11 passed`, `8 skipped` while Q-217 keeps `grants.manage` and the room and housekeeping permissions off the ADMIN role). pms-service must be running for the rooms and housekeeping tests. To watch it, set `$env:E2E_HEADED="1"` first.
3. Afterwards, restart access-service normally (`ERP_DEV\run-access-service.ps1`, Linux/macOS `ERP_DEV/run-access-service.sh`) if you want real invite emails again.

`npm test` runs the unit tests for the code helper (`lib/totp.mjs`, RFC 6238 vectors).

## Good to know
- **Secrets:**
  - Traces and videos are off, because they would record the typed password.
  - On a failure, `test-results/` (git-ignored) holds a screenshot and the page structure. For a test employee, that can include a recovery code.
  - `.auth/used-slots.json` (git-ignored) records which 30-second code slots were used, so a quick second run waits for a fresh code; Auth0 refuses a code used twice. It holds a hash of the key and a number, never a code.
- **Rate limit:** the dev tenant's Management API allows only a few calls a second. A refused call shows "The identity system is unavailable; nothing was changed. Try again." (502), and access-service logs the reason (`Identity system call failed …`). The clean-up step retries for that reason.
- **Known:** Reset OTP (step 4) failed in 2 of 18 full runs on 2026-12-11, cause not found (the second time, the log showed no refused Auth0 call). The last 9 runs all passed. If it fails again, keep `test-results/` and log it in the DEVLOG.
- **Known (2026-12-24, Q-217, Q-218):** the dev tenant's Management API now answers 403 `feature_not_enabled` ("Subscription missing entitlement") when deleting authentication methods (Reset OTP) and when revoking sessions or refresh tokens (Deactivate, role change, approving a role request). Until the Auth0 plan is settled, Reset OTP, Deactivate and the four-eyes approval fail at that call.
- **Since 2.2-R6a-F1 (2026-12-25, D-448, D-450):** Deactivate completes even when Auth0 refuses to end the sessions (the account is blocked; the audit says `sessionsEnded: false`). A role change or approval whose logout is refused now changes nothing in Auth0 (502), so the four-eyes approval step still fails until Q-218 is settled.
