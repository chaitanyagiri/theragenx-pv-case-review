#!/usr/bin/env bash
# backup.sh — snapshot every case from the PV case service into one JSON file.
#
# Usage: ./ops/backup.sh
#   PVCASE_URL   Service base URL (default: http://localhost:8080)
#
# Output contract (cron-safe): logs go to stderr with timestamps; the ONLY
# stdout output is the absolute path of the backup file written. Exit codes:
# 0 success, 1 runtime failure (service down, fetch failed), 2 missing tools.
#
# The backup file is written under <repo-root>/backups/ (resolved from this
# script's location, never the caller's cwd) via temp file + mv (atomic), so
# a crash mid-write can never leave a half-written file that looks valid.
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd -- "${SCRIPT_DIR}/.." && pwd)"
BACKUP_DIR="${REPO_ROOT}/backups"

PVCASE_URL="${PVCASE_URL:-http://localhost:8080}"
CURL_MAX_TIME_SECONDS=10

# Temp paths are globals so the EXIT trap (single-quoted: expands at fire time,
# safe for any characters in the repo path) can always clean them up.
cases_stream=""
tmp_file=""
trap 'rm -f -- "${cases_stream:-}" "${tmp_file:-}"' EXIT

# Timestamped logging to stderr; stdout stays clean for the backup file path.
log() {
  printf '%s [backup.sh] %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*" >&2
}

die() {
  log "ERROR: $*"
  exit 1
}

usage() {
  cat <<'EOF'
Usage: ./ops/backup.sh [-h|--help]

Fetches every case from the PV case service and writes a single JSON backup:
  { "backed_up_at": "<UTC ISO>", "source": "<url>", "cases": [ ... ] }
to <repo-root>/backups/cases_<UTC yyyymmddTHHMMSSZ>.json (atomic write).

Environment:
  PVCASE_URL   Service base URL (default: http://localhost:8080)

Output: logs on stderr; the only stdout output is the backup file path.
Exit codes: 0 ok, 1 runtime failure, 2 required tool missing.
EOF
}

require_tools() {
  local tool
  for tool in curl jq; do
    if ! command -v "${tool}" >/dev/null 2>&1; then
      log "ERROR: required tool '${tool}' is not installed or not on PATH."
      exit 2
    fi
  done
}

require_healthy() {
  local health_body
  if ! health_body="$(curl -s --max-time "${CURL_MAX_TIME_SECONDS}" "${PVCASE_URL}/health")"; then
    die "service not reachable at ${PVCASE_URL} (GET /health failed)."
  fi
  if ! jq -e '.success == true' >/dev/null 2>&1 <<<"${health_body}"; then
    die "service at ${PVCASE_URL} is not healthy (GET /health did not return success:true)."
  fi
}

main() {
  case "${1:-}" in
    -h|--help) usage; exit 0 ;;
    "") ;;
    *) usage >&2; die "unknown argument '${1}'" ;;
  esac

  require_tools
  require_healthy
  log "Service healthy at ${PVCASE_URL}; starting backup."

  local list_body
  if ! list_body="$(curl -sS --max-time "${CURL_MAX_TIME_SECONDS}" "${PVCASE_URL}/cases")"; then
    die "GET /cases failed."
  fi
  jq -e '.success == true and (.data.cases | type == "array")' >/dev/null 2>&1 <<<"${list_body}" \
    || die "GET /cases returned an unexpected response: ${list_body}"

  local case_ids
  case_ids="$(jq -r '.data.cases[].case_id' <<<"${list_body}")"
  local case_count
  case_count="$(jq -r '.data.cases | length' <<<"${list_body}")"
  if [[ "${case_count}" -eq 0 ]]; then
    log "WARNING: service reports zero cases — writing a valid backup with an empty cases array."
  else
    log "Backing up ${case_count} case(s)."
  fi

  mkdir -p -- "${BACKUP_DIR}"

  # Temp files live in BACKUP_DIR so the final mv is same-filesystem (atomic).
  cases_stream="$(mktemp "${BACKUP_DIR}/.cases_stream.XXXXXX")"
  tmp_file="$(mktemp "${BACKUP_DIR}/.cases_backup.XXXXXX")"

  local case_id encoded_id case_body
  while IFS= read -r case_id; do
    [[ -n "${case_id}" ]] || continue
    log "Fetching case ${case_id}..."
    # URL-encode the path segment so an odd id mis-addresses nothing.
    encoded_id="$(jq -rn --arg id "${case_id}" '$id | @uri')"
    if ! case_body="$(curl -sS --max-time "${CURL_MAX_TIME_SECONDS}" "${PVCASE_URL}/cases/${encoded_id}")"; then
      die "GET /cases/${case_id} failed."
    fi
    jq -e '.success == true and (.data | type == "object")' >/dev/null 2>&1 <<<"${case_body}" \
      || die "GET /cases/${case_id} returned an unexpected response: ${case_body}"
    jq -c '.data' <<<"${case_body}" >>"${cases_stream}"
  done <<<"${case_ids}"

  local backed_up_at file_stamp backup_file suffix
  backed_up_at="$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
  file_stamp="$(date -u '+%Y%m%dT%H%M%SZ')"
  backup_file="${BACKUP_DIR}/cases_${file_stamp}.json"
  # Never clobber an existing snapshot (cron + manual run in the same second).
  suffix=1
  while [[ -e "${backup_file}" ]]; do
    backup_file="${BACKUP_DIR}/cases_${file_stamp}_${suffix}.json"
    suffix=$((suffix + 1))
  done

  jq -n --arg backed_up_at "${backed_up_at}" --arg source "${PVCASE_URL}" \
    '{backed_up_at: $backed_up_at, source: $source, cases: [inputs]}' \
    <"${cases_stream}" >"${tmp_file}" \
    || die "failed to assemble backup JSON."

  mv -- "${tmp_file}" "${backup_file}"
  log "Backup complete: ${case_count} case(s) written to ${backup_file}"
  printf '%s\n' "${backup_file}"
}

main "$@"
