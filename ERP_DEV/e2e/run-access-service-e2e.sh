#!/usr/bin/env bash
# Linux/macOS twin of run-access-service-e2e.ps1 (2.0-I9a, D-408, D-413): same as ../run-access-service.sh, but invite
# emails go to the local Mailpit (http://localhost:8025) and the account status sync runs every 15 s instead of 5 min,
# so the tests see INVITED -> ACTIVE quickly. ERP_DEV/.env is read, never changed. Stop the normal access-service
# (port 8091) first, and start it normally again right after the E2E run.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
. "$here/../load-env.sh"
load_erp_env "$here/../.env"
export SMTP_HOST=localhost SMTP_PORT=1025 SMTP_AUTH=false SMTP_STARTTLS=false SMTP_USER= SMTP_PASSWORD=
export ACCOUNT_SYNC_INTERVAL=PT15S ERP_SYNC_INITIALDELAY=PT10S
# The tests use the local ERP (the .env values may point at a remote host): links and CORS must match it.
export ERP_WEB_URL=http://localhost:5173/erp/ ERP_WEB_ORIGIN=http://localhost:5173 LANDING_PUBLIC_URL=http://localhost:3000
cd "$here/../services/access-service"
# Shared security library first (2.2-R2, D-419): spring-boot:run needs it in the local Maven repository.
(cd .. && ./mvnw -q -pl erp-security,erp-security-test install -DskipTests)
exec ./mvnw spring-boot:run
