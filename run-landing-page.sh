#!/usr/bin/env bash
# Linux/macOS twin of run-landing-page.ps1 (D-413): starts the public website dev server on :3000.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/landing-page"
exec npm run dev
