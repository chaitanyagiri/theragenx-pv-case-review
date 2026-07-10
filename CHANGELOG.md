# Changelog

Newest first. Every entry: what changed and why.

## 2026-07-10

- **Frontend scaffold.** Empty Vite + React + TypeScript project in /frontend,
  toolchain verified (installs, builds). Why: the brief allows a ready-but-empty
  frontend before the live session; the reviewer UI gets built on the call.
- **v2 rehearsal payload.** test-data/case_v2_sample.json — a realistic escalation
  follow-up (myalgia → serious rhabdomyolysis, dose corrected, drug withdrawn) that
  exercises every merge status, a whole new section, missing_fields, and all three
  confidence bands. Why: the real v2 arrives only at the live session; this is the
  rehearsal and demo payload.
- **README.** API guide with real captured outputs, merge-semantics table with every
  documented judgment call, five mermaid architecture diagrams (integration, UML
  sequence, UML class, data, devops), and the Operations runbook written against
  tested reality. Why: the front door for evaluators and the 2am doc for operators.
- **Makefile — Phase 1B complete.** .PHONY delegating targets over the ops scripts
  with a self-documenting default `help` goal. Why: `make` is the universal front
  door; logic stays in the scripts per KISS. Whole ops layer integration-tested:
  start → backup → mutate → dry-run (inert) → restore (rolls back, idempotent) →
  stop. Review: PASS; both MEDIUMs and five LOWs fixed pre-landing.
- **Backup + restore scripts.** Storage is in-memory, so a restart erases state —
  these scripts are the answer. Backup checks the API envelope on every call and
  writes atomically (temp + mv, never-clobber filenames); restore PUTs verbatim
  snapshots (idempotent), collects per-case failures, and dry-runs offline. Why:
  schedulable from cron with no surprises, honest exit codes for alerting.
- **run.sh control script.** One operator entry point over docker compose: start
  waits on real /health (not hope), every docker path guarded with a human message
  when the daemon or compose v2 is missing, test runs the suite with a JDK guard
  that verifies java actually executes. Why: nobody memorizes compose incantations
  at 2am.
- **Docker packaging.** Multi-stage build (JDK builds, JRE runs), pinned base tags,
  non-root runtime user, dependency layer cached ahead of source, compose healthcheck
  against /health with JVM-boot grace. Why: identical runnable artifact anywhere,
  and health signaling the ops scripts can trust. Image: 278MB, healthy in ~11s.
- **Queries + health — API surface complete.** POST /queries validates field_path
  format and existence (via a new fieldExists seam that keeps the case's internal
  shape private to its slice), GET /queries returns 200 [] for a query-less case,
  GET /health reports cases_loaded. Why: completes all 7 endpoints; the reviewer
  UI and ops healthchecks now have everything they need from the backend.
- **Cases HTTP surface.** Four endpoints (list, get, follow-up merge, verbatim PUT
  restore) on an atomic-compute in-memory store with version history and fail-loud
  bootstrap of case_v1.json. Why: the service now serves the full case lifecycle the
  ops scripts and frontend need; restore resets history so backup→restore is
  idempotent. Review fixes folded in: uniform compute discipline, restore failure-path
  tests, malformed-JSON 400s that name the offending field path.
- **Merge core.** Domain model (FieldStatus/FieldValue/MergedField/CaseRecord),
  validated CasePayload DTO, and the pure MergeService: baseline + follow-ups through
  one pipeline, value-only comparison, untouched carry-forward, verbatim
  missing_fields, server-assigned versions. 11 merge tests. Review fixes folded in:
  nested-container validation (null section was NPE→500), immutable stored maps,
  classification coverage. Why: this is the graded centerpiece — correctness and
  edge cases locked down before any HTTP surface exists.
- **`common/` layer.** Response envelope `{success, data|error, trace_id}` with
  namespaced error codes, global exception handler (explicit mappings for Spring
  dispatch errors — super-review caught them collapsing into 500s), trace-id filter
  with MDC-tagged logging, snake_case JSON globally. Why: every endpoint slice from
  here on inherits consistent errors, tracing, and wire format for free. Deferred as
  known items: filter precedence, null-trace-id sentinel, 406 mapping (see context.md).
- **Backend scaffold.** Spring Boot 3.5.16 (pinned — Initializr now defaults to 4.x),
  Java 17, Gradle, web + validation starters, port 8080 via `application.yml`,
  `case_v1.json` on the classpath. Why: proves the toolchain end to end (test + boot)
  before any feature code exists.
- **Process scaffolding.** Added `CLAUDE.md`, `docs/conventions.md`,
  `docs/architecture.md`, `context.md`, this changelog, the `/super-review` skill, and
  pre-approved tool permissions. Why: the exercise grades process and progression;
  conventions and architecture are written down before the first line of backend code
  so every later change can be reviewed against them.
