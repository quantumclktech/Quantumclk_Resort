# Sourced by the run-*.sh scripts (Linux/macOS twins of run-*.ps1, D-413). Loads ERP_DEV/.env into the environment
# the same way the .ps1 scripts do: trim each line, skip blanks and "#" lines, split on the first "=", trim key and
# value. Also drops Windows CR line ends (the .env may have been edited on Windows). Never prints a value.
load_erp_env() {
  local file="$1" line key value
  [ -f "$file" ] || return 0
  while IFS= read -r line || [ -n "$line" ]; do
    line="${line%$'\r'}"
    line="$(printf '%s' "$line" | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//')"
    [ -z "$line" ] && continue
    case "$line" in \#*) continue ;; *=*) ;; *) continue ;; esac
    key="$(printf '%s' "${line%%=*}" | sed -e 's/[[:space:]]*$//')"
    value="$(printf '%s' "${line#*=}" | sed -e 's/^[[:space:]]*//')"
    export "$key=$value"
  done < "$file"
}
