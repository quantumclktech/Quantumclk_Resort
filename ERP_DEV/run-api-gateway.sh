#!/usr/bin/env bash
# Linux/macOS twin of run-api-gateway.ps1 (D-413): loads ERP_DEV/.env, then starts api-gateway with the Maven wrapper.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
. "$here/load-env.sh"
load_erp_env "$here/.env"
cd "$here/services/api-gateway"
# Shared security library first (2.2-R2, D-419): spring-boot:run needs it in the local Maven repository.
(cd .. && ./mvnw -q -pl erp-security,erp-security-test install -DskipTests)
exec ./mvnw spring-boot:run
