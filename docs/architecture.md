# Architecture

## System shape

```
React reviewer UI (/frontend, live)          ops scripts (/ops)
        │  GET/POST JSON                      │ curl + jq
        ▼                                     ▼
Spring Boot service :8080 (/backend) ── in-memory ConcurrentHashMap store
        ▲
        └── bootstraps case_v1.json → case PV-2026-0451 (v1) through the merge pipeline
```

## Endpoints

| # | Method & path | Purpose | Errors |
|---|---|---|---|
| 1 | `GET /health` | Liveness + `cases_loaded`; used by Docker HEALTHCHECK and `run.sh start` | — |
| 2 | `GET /cases` | Case summaries `{case_id, version, case_classification}` — exists for `backup.sh` | — |
| 3 | `GET /cases/{caseId}` | Current version, always with diff annotations | 404 `case.not_found` |
| 4 | `POST /cases/{caseId}/follow-ups` | Merge follow-up onto stored case → annotated merged case stored as v+1 | 400 `validation.*`, 404 `case.not_found` |
| 5 | `PUT /cases/{caseId}` | Idempotent upsert of a full case snapshot, stored **verbatim** (no merge) — exists for `restore.sh` | 400 `validation.*` |
| 6 | `POST /queries` | Create reviewer query `{case_id, field_path, question}` | 400 `validation.*` (incl. unresolvable field_path), 404 `case.not_found` |
| 7 | `GET /queries?caseId={id}` | List queries for a case (empty list = 200) | 400 missing param, 404 `case.not_found` |

Endpoints 2 and 5 are unprompted additions driven by ops backup/restore; documented as
such in the README.

## Response envelope (everything, including /health)

```json
{ "success": true,  "data": { … },                                "trace_id": "…" }
{ "success": false, "error": { "code": "case.not_found",
                               "message": "Case PV-X not found" }, "trace_id": "…" }
```

Error code namespaces: `validation.*` (400) · `case.not_found` (404) · `query.*` ·
`request.*` (Spring dispatch errors: unknown path 404, bad method 405, bad content
type 415 — mapped explicitly so they never fall into the 500 catch-all) ·
`system.unexpected` (500, stacktrace logged never returned). Codes are constants in
`common/envelope/ErrorCodes`.

## Case shape inside `data` (identical for GET /cases/{id} and follow-up POST response)

```json
{
  "case_id": "PV-2026-0451",
  "version": 2,
  "case_classification": "non-significant",
  "extracted_at": "…", "source_document": "…",
  "missing_fields": ["patient.weight_kg"],
  "sections": {
    "patient": {
      "age": { "value": "63", "confidence": 0.94, "source": "p.2 §1",
               "status": "overridden", "previous_value": "62" }
    }
  }
}
```

`status` ∈ `unchanged | overridden | new | untouched` (enum `FieldStatus`). Every field
always has a status; `previous_value` is non-null only for `overridden`.

## Merge algorithm (MergeService — pure, dependency-free)

```
merge(current: CaseRecord?, incoming: CasePayload) -> CaseRecord
  if current == null:                        # baseline seed (bootstrap or PUT of new id)
    version = 1
    every incoming field -> {value, confidence, source, status: UNCHANGED, previous_value: null}
  else:
    version = current.version + 1
    for (section, field) in union(current, incoming):
      cur = current[section][field]; inc = incoming[section][field]
      if inc == null:              -> {…cur, status: UNTOUCHED}           # never drop a known field
      else if cur == null:         -> {…inc, status: NEW}
      else if cur.value == inc.value:
                                   -> {…inc, status: UNCHANGED}           # confidence/source refresh
      else:                        -> {…inc, status: OVERRIDDEN, previous_value: cur.value}
  missing_fields       = incoming.missing_fields ?? []                    # verbatim, never computed
  case_classification  = incoming.case_classification ?? current's        # tolerant carry-forward
  extracted_at, source_document from incoming
```

Rules of note:
- Comparison is on `value` only — confidence/source drift with same value is `unchanged`.
- Version is server-assigned; the payload's `version` field is informational. Exception:
  `PUT /cases/{id}` stores the snapshot verbatim including its version (it's a restore,
  not a new extraction).
- Bootstrap runs `case_v1.json` through this same function (`current == null`), so there
  is exactly one code path that constructs a stored case.

## Storage

`CaseRepository`: `ConcurrentHashMap<String, Deque<CaseRecord>>` — newest version first,
history retained. All mutation via atomic `compute`. `QueryRepository`:
`ConcurrentHashMap<String, List<ReviewQuery>>` keyed by case_id, `AtomicLong` id sequence.

## Package structure (vertical slices + common)

```
com.theragenx.pvcase
├── common/
│   ├── envelope/   ApiResponse<T>, ErrorCodes
│   ├── error/      GlobalExceptionHandler, NotFoundException, DomainValidationException
│   └── trace/      TraceIdFilter (MDC key = constant, cleared in finally)
├── cases/          CaseController · CaseService · MergeService (pure) · CaseRepository
│   │               CaseBootstrap (loads case_v1.json)
│   ├── model/      CaseRecord, MergedField, FieldValue, FieldStatus
│   │               (section names are opaque data keys — deliberately NO constants:
│   │                the merge never branches on them, so it stays generic for
│   │                unseen payloads)
│   └── dto/        CasePayload, CaseSnapshot, SnapshotField (inbound, validated);
│                   CaseSummary, CaseListResponse (outbound). Full cases are served
│                   as CaseRecord directly — it IS the documented wire shape, and a
│                   mirror DTO would be pure duplication (KISS).
├── queries/        QueryController · QueryService · QueryRepository
│   ├── model/      ReviewQuery
│   └── dto/        QueryRequest, QueryResponse
└── health/         HealthController
```

Slices never import each other; `queries` validates case/field existence through
`CaseService`'s public surface (the sanctioned seam).
