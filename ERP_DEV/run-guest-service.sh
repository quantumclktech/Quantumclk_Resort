#!/usr/bin/env bash
# Linux/macOS twin of run-guest-service.ps1 (D-413): loads ERP_DEV/.env, then starts guest-service with the Maven wrapper.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
. "$here/load-env.sh"
load_erp_env "$here/.env"
cd "$here/services/guest-service"
exec ./mvnw spring-boot:run
