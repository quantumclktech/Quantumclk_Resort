#!/usr/bin/env bash
# Linux/macOS twin of run-access-service.ps1 (D-413): loads ERP_DEV/.env, then starts access-service with the Maven wrapper.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
. "$here/load-env.sh"
load_erp_env "$here/.env"
cd "$here/services/access-service"
exec ./mvnw spring-boot:run
