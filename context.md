# Context

Living state of the build. Read before every task. Newest entries first within sections.

## Now

Backend scaffold verified (tests green, boots on :8080). Next slice: `common/` layer.

## Done

- 2026-07-10 — Spring Boot 3.5.16 scaffold in `/backend`, Java 17, port 8080,
  `case_v1.json` moved to classpath resources. `./gradlew test` green, bootRun verified.
- 2026-07-10 — Spec analysed, plan approved, scaffolding written. Git repo initialised.

## Next

1. `common/` slice: envelope, error codes, exception handler, TraceIdFilter.
2. `cases` slice: model + MergeService (pure) + unit tests → repository → bootstrap → endpoints.
3. `queries` + `health` slices.
4. README with curl examples. Then Phase 1B ops.

## Problems & solutions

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
