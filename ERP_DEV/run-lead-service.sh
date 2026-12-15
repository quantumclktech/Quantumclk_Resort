#!/usr/bin/env bash
# Linux/macOS twin of run-lead-service.ps1 (D-413): loads ERP_DEV/.env, then starts lead-service with the Maven wrapper.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
. "$here/load-env.sh"
load_erp_env "$here/.env"
# Development checkout only: also load the sample leads (db/dev-seed). The production repo has no dev-seed folder,
# so there only the schema migrations run (D-142).
dev_seed="$here/services/lead-service/src/main/resources/db/dev-seed"
if [ -z "${LEAD_FLYWAY_LOCATIONS:-}" ] && [ -d "$dev_seed" ]; then
  export LEAD_FLYWAY_LOCATIONS="classpath:db/migration,classpath:db/dev-seed"
fi
cd "$here/services/lead-service"
# Shared security library first (2.2-R2, D-419): spring-boot:run needs it in the local Maven repository.
(cd .. && ./mvnw -q -pl erp-security,erp-security-test install -DskipTests)
exec ./mvnw spring-boot:run
