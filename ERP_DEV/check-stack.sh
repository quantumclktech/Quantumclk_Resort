#!/usr/bin/env bash
# Linux/macOS twin of check-stack.ps1 (D-124 layout, D-413). Read-only check of the local dev stack: changes nothing;
# prints OK/DOWN per part. Usage, from anywhere: "ERP_DEV/check-stack.sh"
all_ok=1
report() { # name ok(0/1) hint
  if [ "$2" -eq 1 ]; then printf '\033[32mOK    %s\033[0m\n' "$1"
  else printf '\033[31mDOWN  %s  -> %s\033[0m\n' "$1" "$3"; all_ok=0; fi
}
port() { timeout 3 bash -c "exec 3<>/dev/tcp/127.0.0.1/$1" 2>/dev/null && echo 1 || echo 0; }
http() { curl -s -o /dev/null -w '%{http_code}' --max-time 5 "$1" 2>/dev/null || true; }
is() { [ "$1" = "$2" ] && echo 1 || echo 0; }

docker info >/dev/null 2>&1 && d=1 || d=0
report "Docker" $d "sudo systemctl start docker (and be in the docker group), then: docker compose --env-file ERP_DEV/.env -f ERP_DEV/infra/docker-compose.yml up -d --wait"
report "Postgres :5433" "$(port 5433)" "docker compose up (see DAY-ONE §5)"
report "access-service :8091" "$(port 8091)" "ERP_DEV/run-access-service.sh"
report "api-gateway :8082" "$(port 8082)" "ERP_DEV/run-api-gateway.sh"
report "guest-service :8092" "$(port 8092)" "ERP_DEV/run-guest-service.sh"
report "lead-service :8093" "$(port 8093)" "ERP_DEV/run-lead-service.sh"
report "pms-service :8096" "$(port 8096)" "ERP_DEV/run-pms-service.sh"
report "landing page :3000" "$(port 3000)" "./run-landing-page.sh"
report "staff ERP :5173" "$(port 5173)" "cd ERP_DEV/web && npm run dev"

# The one public origin (Caddy on 127.0.0.1:8088).
report "proxy /            -> landing" "$(is "$(http http://127.0.0.1:8088/)" 200)" "Caddy (docker compose) and the landing page"
report "proxy /erp/        -> staff ERP" "$(is "$(http http://127.0.0.1:8088/erp/)" 200)" "Caddy and Vite :5173"
report "proxy /api/...     -> gateway" "$(is "$(http http://127.0.0.1:8088/api/v1/portal/me)" 401)" "Caddy, gateway and guest-service (401 = reachable, no token)"

if [ $all_ok -eq 1 ]; then printf '\n\033[32mAll parts up.\033[0m\n'
else printf '\n\033[33mFix the DOWN parts above before testing.\033[0m\n'; fi
