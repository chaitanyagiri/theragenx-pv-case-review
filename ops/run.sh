#!/usr/bin/env bash
# run.sh — one entry point for building, running, and testing the PV case service.
#
# Usage: ./ops/run.sh {build|start|stop|test|logs|clean}
# Works from any cwd: all paths are resolved from this script's own location.
set -euo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd -- "${SCRIPT_DIR}/.." && pwd)"
BACKEND_DIR="${REPO_ROOT}/backend"

HEALTH_URL="http://localhost:8080/health"
HEALTH_MAX_ATTEMPTS=60
HEALTH_INTERVAL_SECONDS=1
HOMEBREW_JDK17="/opt/homebrew/opt/openjdk@17"

# Timestamped logging to stderr; stdout stays clean for data.
log() {
  printf '%s [run.sh] %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*" >&2
}

die() {
  log "ERROR: $*"
  exit 1
}

usage() {
  cat <<'EOF'
Usage: ./ops/run.sh <command>

Commands:
  build   Build the Docker image(s) via docker compose build
  start   Start the stack detached and wait until /health returns 200
  stop    Stop and remove the containers (docker compose down)
  test    Run the backend test suite on the host (cd backend && ./gradlew test)
  logs    Tail the last 200 backend log lines and follow (Ctrl-C to exit)
  clean   Remove containers, local images, volumes, orphans, and backend build output

Options:
  -h, --help   Show this help
EOF
}

require_docker() {
  if ! command -v docker >/dev/null 2>&1; then
    die "docker is not installed or not on PATH. Install Docker Desktop: https://docs.docker.com/get-docker/"
  fi
  if ! docker info >/dev/null 2>&1; then
    die "Docker daemon is not running. Start Docker Desktop and retry."
  fi
  if ! docker compose version >/dev/null 2>&1; then
    die "Docker Compose v2 ('docker compose') is required but unavailable. Update Docker Desktop."
  fi
}

# docker compose picks up docker-compose.yml at the repo root; run everything from there.
compose() {
  (cd -- "${REPO_ROOT}" && docker compose "$@")
}

cmd_build() {
  require_docker
  log "Building images (docker compose build)..."
  compose build
  log "Build complete."
}

cmd_start() {
  require_docker
  command -v curl >/dev/null 2>&1 || die "curl is required for the health check but was not found on PATH."
  log "Starting stack (docker compose up -d)..."
  compose up -d
  log "Waiting for ${HEALTH_URL} (${HEALTH_MAX_ATTEMPTS} attempts, ~1-3s each)..."
  local attempt status
  for (( attempt = 1; attempt <= HEALTH_MAX_ATTEMPTS; attempt++ )); do
    status="$(curl -s -o /dev/null -w '%{http_code}' --max-time 2 "${HEALTH_URL}" || true)"
    if [[ "${status}" == "200" ]]; then
      log "Service is healthy after ${attempt} attempt(s). API ready at http://localhost:8080"
      return 0
    fi
    sleep "${HEALTH_INTERVAL_SECONDS}"
  done
  die "Service did not become healthy after ${HEALTH_MAX_ATTEMPTS} attempts. Inspect with: ./ops/run.sh logs"
}

cmd_stop() {
  require_docker
  log "Stopping stack (docker compose down)..."
  compose down
  log "Stack stopped."
}

cmd_test() {
  [[ -d "${BACKEND_DIR}" ]] || die "Backend directory not found at ${BACKEND_DIR}"
  # JDK guard: gradle needs a real JDK. On macOS, /usr/bin/java can be a stub that
  # exists but fails, so verify java actually runs rather than merely resolving on PATH.
  if [[ -z "${JAVA_HOME:-}" ]] && ! java -version >/dev/null 2>&1; then
    if [[ -d "${HOMEBREW_JDK17}" ]]; then
      export JAVA_HOME="${HOMEBREW_JDK17}"
      log "No working java on PATH; using JAVA_HOME=${HOMEBREW_JDK17}"
    else
      die "No working JDK found: 'java -version' fails and ${HOMEBREW_JDK17} does not exist. Install one with: brew install openjdk@17"
    fi
  fi
  log "Running backend tests (./gradlew test)..."
  (cd -- "${BACKEND_DIR}" && ./gradlew test)
  log "Backend tests passed."
}

cmd_logs() {
  require_docker
  log "Tailing backend logs (Ctrl-C to exit)..."
  compose logs --tail=200 -f backend
}

cmd_clean() {
  require_docker
  log "Removing containers, local images, volumes, and orphans..."
  compose down --rmi local --volumes --remove-orphans
  if [[ -d "${BACKEND_DIR}/build" ]]; then
    log "Removing backend build output (${BACKEND_DIR}/build)..."
    rm -rf -- "${BACKEND_DIR}/build"
  else
    log "No backend build output to remove."
  fi
  log "Clean complete."
}

main() {
  local command="${1:-}"
  case "${command}" in
    build) cmd_build ;;
    start) cmd_start ;;
    stop)  cmd_stop ;;
    test)  cmd_test ;;
    logs)  cmd_logs ;;
    clean) cmd_clean ;;
    -h|--help|"") usage ;;
    *)
      log "ERROR: unknown command '${command}'"
      usage >&2
      exit 1
      ;;
  esac
}

main "$@"
