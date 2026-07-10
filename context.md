# Context

Living state of the build. Read before every task. Newest entries first within sections.

## Now

README done (api guide, merge semantics, 5 mermaid architecture diagrams, ops
runbook). Submission prep: test-data sample, GitHub publish, frontend scaffold.
Previously: PHASE 1B CODE COMPLETE (Docker, run.sh, backup/restore, Makefile — all integration-
tested end to end: make start → backup → mutate → dry-run inert → restore rolls
back → stop, port free). Next: README (Phase 1A sections + Operations runbook) +
test-data/case_v2_sample.json, then GitHub publish.

## Done

- 2026-07-10 — Makefile: .PHONY delegating layer, self-documenting `make help`
  (default goal), runtime FILE guard on restore (parse-time ifndef trap avoided).
  Phase 1B integration-verified end to end; ops super-review PASS, both MEDIUMs
  (URL-encoding, trap quoting) + 5 LOWs fixed before landing.
- 2026-07-10 — `ops/backup.sh` + `ops/restore.sh`: envelope-checked (success flag,
  not just HTTP) backup of all cases via GET /cases → atomic timestamped file
  (collision-proof suffix); restore via PUT (idempotent by API design, D6) with
  --dry-run that works offline, per-case failure collection, URL-encoded ids and
  unsafe-id rejection. Cron-safe: stderr logs, stdout = path only, exit codes 0/1/2.
- 2026-07-10 — `ops/run.sh`: build/start/stop/test/logs/clean with --help, docker +
  compose-v2 guards, bounded health wait (suggests `logs` on timeout), JDK guard
  that survives the macOS /usr/bin/java stub. shellcheck clean.
- 2026-07-10 — Phase 1B Docker layer: multi-stage Dockerfile (temurin 17 jammy pinned,
  278MB image, dep-layer caching proven 27s vs 11m cold, non-root `app`, curl for
  healthchecks), compose with healthcheck (healthy in 11s), .dockerignore.
- 2026-07-10 — `queries` + `health` slices: POST /queries (201, field_path format +
  existence validation via new CaseService.fieldExists seam — internal case shape no
  longer leaks across slices), GET /queries?caseId= (empty list = 200), GET /health
  with cases_loaded. Review MEDIUMs fixed in-slice: fieldExists seam, malformed-path
  variant tests (trailing dot guards the split -1 limit), per-case isolation test.
- 2026-07-10 — `cases` HTTP surface: CaseRepository (atomic compute, version history,
  lost-update test), CaseBootstrap (fail-loud seed via merge pipeline), CaseService
  (sanctioned seam), CaseController (GET list/one, POST follow-ups, PUT verbatim
  restore). Review MEDIUMs fixed in-slice: replace() via compute, 4 restore-path
  tests, doc drift (CaseRecord served directly — no mirror DTO), InvalidFormat 400s
  now name the exact JSON path. Verified live: bootstrap, merge over HTTP, 400s,
  GET→PUT round-trip.
- 2026-07-10 — `cases` core: FieldStatus/FieldValue/MergedField/CaseRecord model,
  Jakarta-validated CasePayload, pure MergeService (baseline + follow-up through one
  pipeline). Review MEDIUMs fixed in-slice: null-section validation (was NPE→500),
  unmodifiable stored maps, classification tests. 16 tests green.
- 2026-07-10 — `common/` slice: ApiResponse envelope, namespaced ErrorCodes,
  GlobalExceptionHandler (incl. explicit handlers for Spring dispatch errors after
  super-review H1), TraceIdFilter + MDC log pattern, snake_case Jackson. 5 tests green;
  404/405 behavior verified live via curl.
- 2026-07-10 — Spring Boot 3.5.16 scaffold in `/backend`, Java 17, port 8080,
  `case_v1.json` moved to classpath resources. `./gradlew test` green, bootRun verified.
- 2026-07-10 — Spec analysed, plan approved, scaffolding written. Git repo initialised.

## Next

1. DONE: test-data/case_v2_sample.json (all 4 statuses + new section verified live)
2. — hand-written follow-up exercising every merge
   status; live-session rehearsal payload.
3. GitHub repo + push (need repo name + real collaborator handle from Gaurav).
4. DONE: Frontend scaffold. Remaining: live-session dry run (day-of).

Open review items (all MEDIUM, deliberately deferred — user chose to land the slice):
- M1: TraceIdFilter has no pinned precedence → `@Order(HIGHEST_PRECEDENCE)`.
- M2: null trace_id silently omitted by `non_null` inclusion → warn/sentinel instead.
- M3: `%X{trace_id}` in application.yml duplicates TraceConstants — add x-ref comment.
- M4: `HttpMediaTypeNotAcceptableException` (406) still hits the 500 catch-all → add
  handler + `request.not_acceptable` code (same bug class as H1, low likelihood).

## Problems & solutions

- 2026-07-10 — **Container-element `@NotNull` gaps**: `Map<String, Map<...>>` with only
  innermost constraints lets `{"sections": {"patient": null}}` through validation →
  NPE → 500. Root cause: `getOrDefault` returns a PRESENT null, doesn't substitute.
  Fix: `@NotNull` on every container level you dereference. Lesson: validate each
  nesting level, and never trust getOrDefault around null-valued keys.
- 2026-07-10 — **Greedy `@ExceptionHandler(Exception.class)` swallowed Spring's own
  dispatch exceptions** (super-review H1): unknown route / wrong method / bad content
  type became 500 `system.unexpected` + ERROR stacktraces instead of 404/405/415.
  Root cause: `@ControllerAdvice` resolves before Spring's default resolver, and the
  catch-all matches everything. Fix: explicit handlers for the dispatch exceptions
  (`request.*` codes); catch-all now only sees genuine surprises. Lesson: any advice
  with an `Exception.class` handler MUST enumerate framework dispatch exceptions.
- 2026-07-10 — **Duplicate bean from `@TestConfiguration`**: nested `@RestController`
  inside a `@Configuration` is auto-registered; adding a `@Bean` method for it too →
  "Ambiguous mapping" context failure. Fix: nested class only, no `@Bean` method.
- 2026-07-10 — **Spring Initializr now defaults to Boot 4.1.0** (different starter
  names: `starter-webmvc`). Root cause: no `bootVersion` param. Fix: always pass
  `-d bootVersion=3.5.16`. Regenerated; verify `build.gradle` says 3.5.x before trusting
  a generated project.
- 2026-07-10 — **No JDK on this machine** (`/usr/bin/java` is the macOS stub). Fix:
  `brew install openjdk@17` (keg-only, no sudo). Gradle needs
  `export JAVA_HOME=/opt/homebrew/opt/openjdk@17` per shell — remember this on every
  `./gradlew` invocation here.

## Decisions

- **D1 — Field absent from follow-up → `untouched` explicit status, value preserved.**
  Never drop a known field (regulated-data instinct). Explicit enum over null because
  `status == null` is a magic branch every consumer must know; an explicit status makes
  the merge outcome total. If asked live: "null is ambiguous between 'not computed' and
  'not present in follow-up'."
- **D2 — Compare on `value` only.** Confidence/source drift with same value is
  `unchanged`; follow-up's confidence/source replace stored (newest extraction wins).
- **D3 — Baseline v1 fields get `unchanged`** (not null, not a fifth `baseline` value).
  Keeps the enum at four values; reads correctly in the UI at v1.
- **D4 — One merge pipeline.** Bootstrap seeds `case_v1.json` through the same
  `merge(null, payload)` function as follow-ups — one code path constructs cases.
- **D5 — Versions server-assigned** (baseline 1, follow-up = current+1); payload
  `version` informational. Exception: PUT restore stores snapshot verbatim incl. version.
- **D6 — `GET /cases` and `PUT /cases/{id}` added beyond the brief** for ops
  backup/restore. PUT is verbatim upsert, no merge — a restore reinstates a snapshot.
- **D7 — Tolerant reader:** unknown JSON keys ignored (live v2 payload is unseen);
  missing required structure → 400 naming the path. Forward-compat, not a fallback.
- **D8 — snake_case JSON** end to end — matches `case_v1.json` and the brief's examples.
- **D9 — Envelope everywhere incl. /health:** `{success, data, trace_id}`; namespaced
  error codes. Frontend branches on `success` once.
- **D10 — `missing_fields` surfaced verbatim** (AI's self-declared list, never computed
  from the diff), persisted on the stored version, replaced by each follow-up, `[]` at v1.
- **D11 — trace_id filter kept despite "no production logging setup" non-goal.**
  Correlation ≠ log shipping; ~30 lines; powers the runbook triage story.
- **D12 — Brief not committed** (public repo, private interview material) — gitignored;
  `case_v1.json` IS committed (backend needs it to boot).

## Open questions

- Live session: exact shape of `case_v2_followup_payload.json` unknown — merge must stay
  fully generic; test with our own hand-written v2 sample under `test-data/`.
- Collaborator GitHub handle from the email is a placeholder (`[@gargi-github-handle]`) —
  ask Gaurav for the real handle before inviting.
