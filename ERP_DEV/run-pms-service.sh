#!/usr/bin/env bash
# Linux/macOS twin of run-pms-service.ps1 (D-413): loads ERP_DEV/.env, then starts pms-service (:8096) with the Maven wrapper.
set -euo pipefail
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
. "$here/load-env.sh"
load_erp_env "$here/.env"
cd "$here/services/pms-service"
# Shared libraries first (D-419, ADR-008): spring-boot:run needs them in the local Maven repository.
(cd .. && ./mvnw -q -pl erp-security,erp-security-test,erp-events install -DskipTests)
exec ./mvnw spring-boot:run
