# PV Case Review Service

A pharmacovigilance case-processing backend: AI-extracted adverse-event reports
(ICSRs) are stored as versioned cases; follow-up reports are **merged** onto the
stored version with per-field diff annotations, so a human reviewer can see exactly
what changed before signing off. Reviewers can raise **queries** pinned to specific
fields. A React reviewer UI (Phase 2, `/frontend`) consumes this API.

| Directory | Contents |
|---|---|
| `/backend` | Java 17 · Spring Boot 3.5 · Gradle — the service |
| `/ops` | `run.sh` (operate) · `backup.sh` / `restore.sh` (data lifecycle) |
| `/frontend` | React reviewer UI (built during the live session) |
| root | `Dockerfile`, `docker-compose.yml`, `Makefile`, `docs/` |

## Quickstart

**Docker (recommended):**

```bash
make start        # builds if needed, waits until /health answers
curl -s localhost:8080/health | jq .
make stop
```

**Without Docker** (needs JDK 17):

```bash
cd backend && ./gradlew bootRun     # port 8080
./gradlew test                      # 41 tests
```

On startup the service seeds case `PV-2026-0451` from `case_v1.json` (bundled on the
classpath) through the same merge pipeline used for follow-ups. Startup **fails loud**
if the file is missing or malformed — an empty service never reports healthy.

## Architecture

### System integration

Who talks to whom. Everything converses over one REST API; ops scripts are plain
clients of the same contract the UI uses.

```mermaid
flowchart LR
    subgraph Clients
        UI["React reviewer UI (/frontend)"]
        BKP["ops/backup.sh"]
        RST["ops/restore.sh"]
        CRON["cron"]
    end
    subgraph Service["Spring Boot service :8080"]
        API["REST API<br/>/cases · /queries · /health"]
        STORE[("in-memory store<br/>ConcurrentHashMap")]
        API --- STORE
    end
    SEED["case_v1.json<br/>(classpath)"] -- "bootstrap at startup<br/>(fail-loud)" --> STORE
    UI -- "GET case · POST follow-up<br/>POST/GET queries" --> API
    CRON --> BKP
    BKP -- "GET /health, /cases, /cases/{id}" --> API
    BKP --> FILES[("backups/*.json")]
    FILES --> RST
    RST -- "PUT /cases/{id} (idempotent)" --> API
```

### Request flow (UML sequence) — the core operation

A follow-up POST, end to end. One pure function (`MergeService.merge`) constructs
every stored version; the repository's `compute` gives per-key mutual exclusion so
concurrent follow-ups can't lose updates.

```mermaid
sequenceDiagram
    autonumber
    participant Client as Client (UI / curl)
    participant Filter as TraceIdFilter
    participant Ctrl as CaseController
    participant Svc as CaseService
    participant Repo as CaseRepository
    participant Merge as MergeService (pure)
    Client->>Filter: POST /cases/{id}/follow-ups
    Filter->>Filter: new trace_id → MDC + X-Trace-Id header
    Filter->>Ctrl: forward (bean validation → 400 on bad body)
    Ctrl->>Svc: applyFollowUp(id, payload)
    Svc->>Repo: appendVersion(id, updater)
    Note over Repo: ConcurrentHashMap.compute — per-key lock
    Repo->>Merge: merge(current, payload)
    Merge-->>Repo: CaseRecord v+1 (every field annotated)
    Repo-->>Svc: stored as new current version
    Svc-->>Ctrl: merged CaseRecord
    Ctrl-->>Client: 200 {success, data, trace_id}
    Note over Client: unknown case → 404 case.not_found<br/>invalid payload → 400 validation.*
```

### Domain model (UML class)

Vertical slices (`cases`, `queries`, `health`) sharing only `common/`; cross-slice
access goes through `CaseService` — the sanctioned seam.

```mermaid
classDiagram
    direction LR
    class CaseController {
        +listCases()
        +getCase(caseId)
        +applyFollowUp(caseId, payload)
        +restore(caseId, snapshot)
    }
    class CaseService {
        +getCase(caseId)
        +applyFollowUp(caseId, payload)
        +restore(caseId, snapshot)
        +fieldExists(caseId, section, field)
    }
    class MergeService {
        <<pure, stateless>>
        +merge(current, incoming) CaseRecord
    }
    class CaseRepository {
        -store : ConcurrentHashMap of version history
        +appendVersion(caseId, updater)
        +replace(caseId, snapshot)
        +findCurrent(caseId)
    }
    class CaseBootstrap {
        +run() seeds case_v1.json
    }
    class CaseRecord {
        +caseId, version, classification
        +missingFields
        +sections : section to field map
    }
    class MergedField {
        +value, confidence, source
        +status : FieldStatus
        +previousValue
    }
    class FieldStatus {
        <<enumeration>>
        UNCHANGED
        OVERRIDDEN
        NEW
        UNTOUCHED
    }
    class QueryController {
        +create(request)
        +list(caseId)
    }
    class QueryService {
        +create(request) ReviewQuery
        +listForCase(caseId)
    }
    class QueryRepository {
        +append(query)
        +findByCase(caseId)
    }
    class HealthController {
        +health() status + cases_loaded
    }
    CaseController --> CaseService
    CaseBootstrap --> CaseService : seed()
    CaseService --> MergeService
    CaseService --> CaseRepository
    CaseRepository o-- CaseRecord : versions, newest first
    CaseRecord *-- MergedField
    MergedField --> FieldStatus
    QueryController --> QueryService
    QueryService --> QueryRepository
    QueryService --> CaseService : sanctioned seam
    HealthController --> CaseService : sanctioned seam
```

### Data architecture

How state is shaped and how it survives a restart (storage is deliberately
in-memory; backup/restore is the durability story).

```mermaid
flowchart TD
    subgraph CaseStore["CaseRepository — ConcurrentHashMap, atomic compute only"]
        ID["key: PV-2026-0451"] --> HIST["version history (deque, newest first)<br/>v2 ← v1"]
    end
    HIST --> REC["CaseRecord (immutable)<br/>case_id · version · classification<br/>extracted_at · source_document · missing_fields"]
    REC --> SECT["sections (opaque keys)<br/>patient · suspect_drug · adverse_event · reporter"]
    SECT --> FLD["field<br/>value · confidence · source<br/>status · previous_value"]
    subgraph QueryStore["QueryRepository — ConcurrentHashMap by case_id"]
        QID["key: PV-2026-0451"] --> QQ["ReviewQuery queue<br/>Q-0001 · field_path · question · open"]
    end
    subgraph Durability["Durability (state is process-local)"]
        B["backup.sh: GET all cases → atomic timestamped JSON"]
        R["restore.sh: PUT snapshots back, verbatim + idempotent"]
        B --> F[("backups/*.json")] --> R
    end
    CaseStore -. "GET /cases, /cases/{id}" .-> B
    R -. "PUT /cases/{id}" .-> CaseStore
```

### DevOps pipeline

From source to a monitored container — and why rebuilds are fast.

```mermaid
flowchart LR
    SRC["backend/ source"] --> BUILD
    subgraph BUILD["Docker multi-stage build"]
        L1["layer: gradle wrapper + build files<br/>+ dependency download (cached)"] --> L2["layer: COPY src + bootJar<br/>(only this reruns on code change)"]
    end
    BUILD --> IMG[("image ~278 MB<br/>JRE 17 jammy · non-root user app")]
    IMG --> UP["docker compose up"]
    UP --> CTR["container :8080"]
    HC["healthcheck GET /health<br/>every 10s · 30s boot grace"] --> CTR
    RUN["make / ops/run.sh<br/>build · start · stop · test · logs · clean"] --> BUILD
    RUN -- "start: poll /health until 200" --> CTR
    RUN -- "guard: docker daemon +<br/>compose v2 preflight" --> UP
```

## API

Every response — success, error, even `/health` — uses one envelope, so clients
branch on `success` exactly once:

```json
{ "success": true,  "data": { ... },                                  "trace_id": "..." }
{ "success": false, "error": { "code": "case.not_found", "message": "..." }, "trace_id": "..." }
```

`trace_id` is generated per request (also returned as the `X-Trace-Id` header) and
stamped on every server log line — grep one id to reconstruct one request.

| Method | Path | Purpose |
|---|---|---|
| GET | `/health` | Liveness + `cases_loaded` (used by Docker healthcheck & `run.sh`) |
| GET | `/cases/{caseId}` | Current version of a case, always with diff annotations |
| POST | `/cases/{caseId}/follow-ups` | Merge a follow-up; merged result becomes current |
| POST | `/queries` | Raise a reviewer query against a field |
| GET | `/queries?caseId={id}` | List queries for a case (no queries → `200` + `[]`) |
| GET | `/cases` | Case summaries — *added for `backup.sh`* |
| PUT | `/cases/{caseId}` | Verbatim idempotent snapshot upsert — *added for `restore.sh`* |

The last two are unprompted additions: the brief's ops requirements ("fetch all known
cases", "POST each case back") need a list endpoint and an idempotent write that
doesn't re-run the merge. Restore through the follow-up endpoint would pollute version
history; `PUT` reinstates a snapshot exactly.

### curl examples

**1. Get a case** (baseline: every field carries `status`; at v1 everything is `unchanged`):

```bash
curl -s localhost:8080/cases/PV-2026-0451 | jq .
```

```json
"adverse_event": {
  "event_term":  { "value": "Myalgia",    "confidence": 0.94, "source": "p.4 §1", "status": "unchanged" },
  "onset_date":  { "value": "2026-03-12", "confidence": 0.72, "source": "p.4 §2", "status": "unchanged" },
  ...
}
```

**2. POST a follow-up** — the core operation. Same shape as `case_v1.json`, plus
`missing_fields` (the AI's self-declared "couldn't extract" list):

```bash
curl -s -X POST localhost:8080/cases/PV-2026-0451/follow-ups \
  -H 'Content-Type: application/json' -d '{
    "case_id": "PV-2026-0451",
    "case_classification": "significant",
    "missing_fields": ["patient.weight_kg"],
    "sections": {
      "patient":       { "age":          { "value": "63", "confidence": 0.94, "source": "p.2 §1" } },
      "adverse_event": { "action_taken": { "value": "Drug withdrawn", "confidence": 0.90, "source": "p.4 §3" } }
    }
  }' | jq .
```

Response (real output, excerpted) — note the three different statuses:

```json
{
  "success": true,
  "data": {
    "version": 2,
    "case_classification": "significant",
    "missing_fields": ["patient.weight_kg"],
    "sections": {
      "patient": {
        "age": { "value": "63", "confidence": 0.94, "source": "p.2 §1",
                 "status": "overridden", "previous_value": "62" },
        "sex": { "value": "Male", "confidence": 0.99, "source": "p.2 §1",
                 "status": "untouched" }
      },
      "adverse_event": {
        "action_taken": { "value": "Drug withdrawn", "confidence": 0.9,
                          "source": "p.4 §3", "status": "new" }
      }
    }
  },
  "trace_id": "b94892a1-6fc0-47d4-92f1-7d9e091af238"
}
```

**3. Raise a query** (`field_path` is validated against the actual case — format *and*
existence):

```bash
curl -s -X POST localhost:8080/queries \
  -H 'Content-Type: application/json' -d '{
    "case_id": "PV-2026-0451",
    "field_path": "adverse_event.onset_date",
    "question": "Confidence is 0.72 — please confirm onset date against p.4 §2."
  }' | jq .
# → 201 { "data": { "query_id": "Q-0001", "status": "open", "created_at": "..." } }
```

**4. List queries for a case:**

```bash
curl -s 'localhost:8080/queries?caseId=PV-2026-0451' | jq .
# → 200 { "data": { "case_id": "PV-2026-0451", "queries": [ ... ] } }
```

### Error codes

Validation → `400`, unknown resource → `404`, our fault → `500` (stacktrace logged,
never returned). Codes are namespaced constants — scripts and the runbook triage by
code, not by parsing prose:

| Code | Status | Meaning |
|---|---|---|
| `validation.invalid_payload` | 400 | Body fails validation / malformed JSON (message names the exact field path) |
| `validation.field_path` | 400 | Query `field_path` malformed or not on the case |
| `validation.missing_param` | 400 | Required query parameter absent |
| `validation.type_mismatch` | 400 | Parameter failed type conversion |
| `case.not_found` | 404 | Unknown case id |
| `request.not_found` / `request.method_not_allowed` / `request.unsupported_media_type` | 404/405/415 | Routing-level client errors (mapped explicitly so they never surface as 500s) |
| `system.unexpected` | 500 | Genuine server fault — grep the `trace_id` in the logs |

## Merge semantics (the meaningful part)

For each field in the union of stored ∪ follow-up, comparing on **`value` only**:

| Condition | `status` | Effect |
|---|---|---|
| Same value (confidence/source may differ) | `unchanged` | Follow-up's confidence/source refresh the field |
| Different value | `overridden` | New value wins; `previous_value` keeps the old one |
| Only in follow-up | `new` | Added (works for whole new sections too) |
| Only in stored version | `untouched` | **Carried forward, never dropped** |

Documented judgment calls:

- **A field absent from a follow-up is retained (`untouched`), not deleted.** This is
  regulated safety data — a field must never silently vanish because one extraction
  pass missed it. The status is an explicit enum value rather than `null` because
  `status == null` is a magic branch every consumer must know about; an explicit
  status makes the merge outcome total.
- **Comparison is value-only.** A confidence drift on the same value is not a
  conflict a reviewer needs to resolve.
- **Versions are server-assigned** (baseline = 1, each follow-up = current + 1); the
  payload's `version` field is informational. Exception: `PUT` stores a snapshot's
  version verbatim — a restore reinstates history, it doesn't extend it.
- **`missing_fields` passes through verbatim** — it is the AI's self-declared list,
  never computed from the diff — and persists on the stored version so `GET` after a
  merge still surfaces it.
- **One pipeline.** The bootstrap seed and every follow-up run through the same pure
  `MergeService.merge(current, incoming)` — a single code path constructs every
  stored version. Baseline fields read `unchanged` (nothing to diff against).
- **Tolerant reader.** Unknown JSON keys are ignored (the live v2 payload is unseen);
  missing *required* structure fails with a 400 naming the exact path. Sections and
  field names are opaque data keys — the merge never branches on them, so entirely
  new sections work without code changes.

Deeper docs: [`docs/architecture.md`](docs/architecture.md) (endpoint contracts, merge
pseudocode), [`docs/conventions.md`](docs/conventions.md) (the rulebook, each rule with
its why), [`context.md`](context.md) (decision log D1–D12, problems & root causes),
[`CHANGELOG.md`](CHANGELOG.md).

## Testing

```bash
make test          # or: cd backend && ./gradlew test
```

41 tests. The merge edge cases live in `MergeServiceTest` (pure JUnit, no Spring):
overridden/new/untouched/unchanged-with-drift, whole-new-section, baseline semantics,
missing_fields passthrough, version assignment, classification carry-forward,
immutability. `CaseRepositoryTest` proves lost-update safety with 64 concurrent
writers. Controller tests cover every endpoint's happy path and each 400/404 shape
over MockMvc.

---

## Operations

The runbook. Everything below has been executed against this service — no aspirational
commands. `make` (bare) lists all targets.

### Build & deploy

```bash
make build         # docker compose build (multi-stage; ~27s warm, ~12min cold first build)
make start         # up -d + waits until /health returns 200 (fails after ~60 attempts → check logs)
make stop          # compose down
make clean         # containers + local images + volumes + backend/build
```

Image: `eclipse-temurin:17-jre-jammy` base, ~278 MB, runs as non-root user `app`.
The first build is dominated by the Gradle dependency download; it is cached as its
own Docker layer, so subsequent code-only rebuilds take seconds.

If Docker isn't running, every command fails immediately with
`Docker daemon is not running. Start Docker Desktop and retry.` — not a stacktrace.

### Verify the service is healthy

```bash
curl -s localhost:8080/health | jq .
# {"success":true,"data":{"status":"UP","cases_loaded":1},"trace_id":"..."}
```

Three signals in one call: HTTP 200 = process serving; `status: UP` = app healthy;
`cases_loaded ≥ 1` = the bootstrap actually ran. Docker's own view:
`docker ps` shows `(healthy)` / `(unhealthy)` from the compose healthcheck (10s
interval, 30s startup grace — probes during JVM boot don't count against it).

### Back up & restore data

**Storage is in-memory by design — a restart erases all state.** Backups are the
answer.

```bash
make backup                                   # → prints backups/cases_<UTC>.json
./ops/restore.sh --dry-run backups/cases_<UTC>.json   # inspect: zero writes, works offline
make restore FILE=backups/cases_<UTC>.json    # PUT each case back
```

Properties you can rely on at 2am:

- Backup is **atomic** (temp file + `mv`): a crash mid-backup can never leave a
  truncated file that looks valid. Filenames never clobber (collision suffix).
- Backup validates the API envelope (`success: true`) on every call — an
  HTTP-200-but-failing service can't poison a backup.
- Restore is **idempotent**: `PUT` is a verbatim snapshot upsert, so re-running the
  same restore is safe, always.
- Both are **cron-safe**: no prompts, timestamped logs on stderr, machine-readable
  stdout (backup prints only the file path), non-zero exit on any failure. Example
  crontab: `0 * * * * /path/to/repo/ops/backup.sh >> /var/log/pvcase-backup.log 2>&1`
- Restore attempts *every* case, collects failures, reports the failed ids, exits 1.
- `PVCASE_URL` overrides the target (default `http://localhost:8080`).

### Debug a failed startup

1. `./ops/run.sh logs` (or `docker compose logs backend`). The most likely culprit:
   **bootstrap failure** — if `case_v1.json` is missing or malformed the app aborts
   startup by design, with `CaseBootstrap` in the stack trace. Fix the resource,
   rebuild, restart.
2. **Port already taken?** `lsof -i :8080` — a stray `bootRun` from local dev is the
   usual squatter. Kill it, `make start` again.
3. **Container runs but shows `(unhealthy)`?** The healthcheck allows 30s of JVM
   boot. Inspect the failing probe:
   `docker inspect --format '{{json .State.Health}}' theragenx-backend-1 | jq .`
4. **Build fails?** `make clean && make build`. If the dependency layer itself fails,
   check network access to Maven Central.

### Requests failing — what to check first

1. `curl -s localhost:8080/health | jq .` — is the service even up? If connection
   refused → startup section above.
2. **Read the error `code`, not the message.** `validation.*` and `request.*` mean
   the *caller* is wrong (bad payload, bad path, wrong method) — fix the request;
   the message names the offending field. `case.not_found` → the case id doesn't
   exist (was the service restarted without a restore? `cases_loaded` in /health
   tells you). `system.unexpected` → our fault, go to step 3.
3. **Grep the trace_id.** Every response carries one; every log line carries it:
   `docker compose logs backend | grep <trace_id>` → the exact request's stacktrace.
4. Nothing helps → `make stop && make start` restores a known-good baseline (case
   PV-2026-0451 at v1 via bootstrap), then `make restore FILE=<latest backup>`.

### Known limitations (deliberate scope)

No auth, no database, no log shipping — per the exercise brief. State is
process-local; run exactly one instance and back up before restarts/redeploys.
