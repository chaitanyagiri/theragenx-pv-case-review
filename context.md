# Context

Living state of the build. Read before every task. Newest entries first within sections.

## Now

`common/` layer landed (envelope, error codes, exception handler, trace-id filter).
Next slice: `cases` model + MergeService.

## Done

- 2026-07-10 — `common/` slice: ApiResponse envelope, namespaced ErrorCodes,
  GlobalExceptionHandler (incl. explicit handlers for Spring dispatch errors after
  super-review H1), TraceIdFilter + MDC log pattern, snake_case Jackson. 5 tests green;
  404/405 behavior verified live via curl.
- 2026-07-10 — Spring Boot 3.5.16 scaffold in `/backend`, Java 17, port 8080,
  `case_v1.json` moved to classpath resources. `./gradlew test` green, bootRun verified.
- 2026-07-10 — Spec analysed, plan approved, scaffolding written. Git repo initialised.

## Next

1. `cases` slice: model + MergeService (pure) + unit tests → repository → bootstrap → endpoints.
2. `queries` + `health` slices.
3. README with curl examples. Then Phase 1B ops.

Open review items (all MEDIUM, deliberately deferred — user chose to land the slice):
- M1: TraceIdFilter has no pinned precedence → `@Order(HIGHEST_PRECEDENCE)`.
- M2: null trace_id silently omitted by `non_null` inclusion → warn/sentinel instead.
- M3: `%X{trace_id}` in application.yml duplicates TraceConstants — add x-ref comment.
- M4: `HttpMediaTypeNotAcceptableException` (406) still hits the 500 catch-all → add
  handler + `request.not_acceptable` code (same bug class as H1, low likelihood).

## Problems & solutions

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
