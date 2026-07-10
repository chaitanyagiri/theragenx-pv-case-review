#!/usr/bin/env bash
# restore.sh — reinstate cases from a backup file produced by backup.sh.
#
# Usage: ./ops/restore.sh [--dry-run] <backup-file>
#   PVCASE_URL   Service base URL (default: http://localhost:8080)
#
# Each case in the backup is PUT to /cases/{id}. PUT is a verbatim idempotent
# upsert by API design (no merge, version stored as-is), so re-running this
# script with the same file is safe: the end state is identical.
#
# Failures are collected, not fatal: every case is attempted, failed ids are
# reported at the end. Exit codes: 0 all restored, 1 any failure / bad backup
# file, 2 usage error or missing tools. Logs go to stderr with timestamps.
set -euo pipefail

PVCASE_URL="${PVCASE_URL:-http://localhost:8080}"
CURL_MAX_TIME_SECONDS=10

# Timestamped logging to stderr; stdout stays clean.
log() {
  printf '%s [restore.sh] %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*" >&2
}

die() {
  log "ERROR: $*"
  exit 1
}

usage() {
  cat <<'EOF'
Usage: ./ops/restore.sh [--dry-run] <backup-file>

Restores every case in <backup-file> (as written by ops/backup.sh) via
PUT /cases/{id} — a verbatim idempotent upsert, so re-running is safe.

Options:
  --dry-run    Print what would be restored; make zero write requests.
  -h, --help   Show this help.

Environment:
  PVCASE_URL   Service base URL (default: http://localhost:8080)

Exit codes: 0 all cases restored, 1 any case failed or backup file invalid,
2 usage error or required tool missing.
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

# In dry-run mode an unreachable service is only a warning: inspecting a
# backup plan must work offline. In real mode it is fatal.
check_health() {
  local dry_run="$1" health_body
  if health_body="$(curl -s --max-time "${CURL_MAX_TIME_SECONDS}" "${PVCASE_URL}/health")" \
    && jq -e '.success == true' >/dev/null 2>&1 <<<"${health_body}"; then
    log "Service healthy at ${PVCASE_URL}."
    return 0
  fi
  if [[ "${dry_run}" == "true" ]]; then
    log "WARNING: service not reachable/healthy at ${PVCASE_URL} — continuing (dry-run makes no requests)."
  else
    die "service not reachable/healthy at ${PVCASE_URL} (GET /health)."
  fi
}

main() {
  local dry_run="false" backup_file=""
  while [[ $# -gt 0 ]]; do
    case "$1" in
      -h|--help) usage; exit 0 ;;
      --dry-run) dry_run="true"; shift ;;
      -*)
        usage >&2
        log "ERROR: unknown option '$1'"
        exit 2
        ;;
      *)
        if [[ -n "${backup_file}" ]]; then
          usage >&2
          log "ERROR: unexpected extra argument '$1'"
          exit 2
        fi
        backup_file="$1"; shift ;;
    esac
  done

  if [[ -z "${backup_file}" ]]; then
    usage >&2
    log "ERROR: missing required <backup-file> argument."
    exit 2
  fi

  require_tools

  [[ -f "${backup_file}" ]] || die "backup file not found: ${backup_file}"
  [[ -r "${backup_file}" ]] || die "backup file not readable: ${backup_file}"
  jq -e . "${backup_file}" >/dev/null 2>&1 || die "backup file is not valid JSON: ${backup_file}"
  jq -e '.cases | type == "array"' "${backup_file}" >/dev/null 2>&1 \
    || die "backup file has no .cases array — not a backup.sh file: ${backup_file}"

  check_health "${dry_run}"

  local total
  total="$(jq -r '.cases | length' "${backup_file}")"
  log "Restoring ${total} case(s) from ${backup_file} to ${PVCASE_URL}$( [[ "${dry_run}" == "true" ]] && printf ' (dry-run)' )."

  local failed_ids=() restored=0
  local case_json case_id encoded_id version section_count response http_code body
  while IFS= read -r case_json; do
    case_id="$(jq -r '.case_id // empty' <<<"${case_json}")"
    if [[ -z "${case_id}" ]]; then
      log "ERROR: skipping a case entry with no case_id: $(jq -c '.' <<<"${case_json}" | head -c 120)"
      failed_ids+=("<missing case_id>")
      continue
    fi
    # Backup files are more tamperable than the live API: refuse ids that would
    # change the URL's meaning rather than risk silently mis-addressing a case.
    if [[ "${case_id}" =~ [/[:space:]?\#%] ]]; then
      log "ERROR: case_id contains unsafe characters, refusing: '${case_id}'"
      failed_ids+=("${case_id}")
      continue
    fi
    encoded_id="$(jq -rn --arg id "${case_id}" '$id | @uri')"

    if [[ "${dry_run}" == "true" ]]; then
      version="$(jq -r '.version // "?"' <<<"${case_json}")"
      section_count="$(jq -r '.sections // {} | length' <<<"${case_json}")"
      log "would PUT /cases/${case_id} (version ${version}, ${section_count} sections)"
      continue
    fi

    # Trailing marker keeps the body/status split safe even if body is empty.
    if ! response="$(curl -sS --max-time "${CURL_MAX_TIME_SECONDS}" \
        -X PUT -H 'Content-Type: application/json' \
        --data-binary "${case_json}" \
        -w $'\n%{http_code}' \
        "${PVCASE_URL}/cases/${encoded_id}")"; then
      log "ERROR: PUT /cases/${case_id} failed (request error)."
      failed_ids+=("${case_id}")
      continue
    fi
    http_code="${response##*$'\n'}"
    body="${response%$'\n'*}"
    if [[ "${http_code}" == "200" ]] && jq -e '.success == true' >/dev/null 2>&1 <<<"${body}"; then
      restored=$((restored + 1))
      log "Restored case ${case_id}."
    else
      log "ERROR: PUT /cases/${case_id} failed (HTTP ${http_code}): $(head -c 200 <<<"${body}")"
      failed_ids+=("${case_id}")
    fi
  done < <(jq -c '.cases[]' "${backup_file}")

  if [[ "${dry_run}" == "true" ]]; then
    if [[ "${#failed_ids[@]}" -gt 0 ]]; then
      log "Dry-run finished with ${#failed_ids[@]} invalid case entries: ${failed_ids[*]}"
      exit 1
    fi
    log "Dry-run complete: ${total} case(s) would be restored. No write requests were made."
    return 0
  fi

  if [[ "${#failed_ids[@]}" -gt 0 ]]; then
    log "Restore finished with failures: ${restored}/${total} restored. Failed case ids: ${failed_ids[*]}"
    exit 1
  fi
  log "Restore complete: ${restored}/${total} case(s) restored."
}

main "$@"
