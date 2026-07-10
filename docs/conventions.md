# Conventions — the rulebook

Every rule carries a one-line **Why**. `/super-review` audits against this file.

## Process

- **Plan in chat before code; wait for approval.**
  Why: process is graded; the session log must show scoping, not one-shot generation.
- **One vertical slice per iteration, small.**
  Why: reviewable increments; a slice that doesn't fit in one review is too big.
- **Conventional Commits, scope = module (`feat(cases): …`, `ops(run): …`, `docs: …`), every 10–15 min.**
  Why: evaluators replay the history; progression is a deliverable.
- **`context.md` + `CHANGELOG.md` updated in the SAME commit as the change.**
  Why: docs that lag code are docs that lie.

## Design

- **KISS first; DRY only after the 3rd occurrence.**
  Why: the brief explicitly says don't over-engineer; premature abstraction is the main risk with AI-generated code.
- **No silent fallbacks. If a path can fail, fail loud; if a fallback seems needed, stop and ask.**
  Why: a fallback that masks an error turns a 5-minute bug into a 2am mystery.
- **No magic strings in comparisons or branches — field statuses, error codes, section keys, header/MDC names are enums/constants.**
  Why: a typo in a string branch compiles fine and fails silently; an enum typo doesn't compile.
- **Vertical-slice modules (`cases/`, `queries/`, `health/`); cross-module sharing only via `common/` or a slice's public service.**
  Why: keeps each feature independently understandable and reviewable.
- **Tolerant reader, strict semantics: unknown JSON keys are ignored; missing/malformed required structure → 400 naming the exact path.**
  Why: the live v2 payload is unseen — an unknown extra key must not stall the demo, but a payload we can't merge correctly must never be half-processed. Ignoring unknowns is forward-compatibility, not a fallback.

## API

- **One envelope for everything, including `/health`: success `{success: true, data, trace_id}`, error `{success: false, error: {code, message}, trace_id}`.**
  Why: the frontend branches on `success` exactly once, globally.
- **Error codes are namespaced constants: `validation.*`, `case.not_found`, `query.*`, `system.unexpected`.**
  Why: scripts and the runbook triage by code, not by parsing prose messages.
- **JSON is snake_case end to end.**
  Why: `case_v1.json` and the brief's own examples are snake_case; one casing beats two.
- **Validation error → 400, unknown resource → 404, our fault → 500 with stacktrace LOGGED, never returned.**
  Why: correct status codes make client behavior and monitoring trivial; leaked stacktraces are noise at best.
- **Inbound bodies are typed DTOs with Jakarta validation, never raw `Map`.**
  Why: a Map pushes every structural error past the boundary into merge logic where it's harder to attribute.
- **trace_id on every request and response via servlet filter + SLF4J MDC, cleared in `finally`.**
  Why: correlating a user report to log lines is the first move of any triage; uncleaned MDC leaks ids across pooled threads.

## Concurrency & state

- **In-memory storage is `ConcurrentHashMap` mutated only through atomic `compute` / `computeIfAbsent`.**
  Why: Spring singletons are shared across request threads; non-atomic read-modify-write loses updates under concurrent follow-ups.
- **`MergeService` is a pure, dependency-free function.**
  Why: pure logic is trivially unit-testable and cannot have concurrency bugs.

## Testing

- **A test is worth writing only if its failure signals a real bug. ≥3 on merge edge cases.**
  Why: assertion-free or framework-testing tests inflate coverage while catching nothing.

## Shell & Docker

- **Every script: `#!/usr/bin/env bash`, `set -euo pipefail`, every expansion quoted.**
  Why: unquoted expansions and swallowed mid-pipe failures are the two classic silent-corruption bugs in bash.
- **Check preconditions before work: `docker info` guard, `command -v curl jq`, service health before curl loops.**
  Why: a clear "Docker isn't running" beats a raw daemon stacktrace at 2am.
- **Logs → stderr with timestamps; data/paths → stdout; non-zero exit on any failure; no interactive prompts.**
  Why: cron-safe means machine-consumable: stdout pipes cleanly, exit codes drive alerting, prompts hang forever.
- **Write output atomically: temp file then `mv`. Resolve paths from the script's location, never the caller's cwd.**
  Why: a half-written backup masquerading as a good one is worse than no backup; cron runs from `$HOME`.
- **Dockerfile: multi-stage (JDK build → JRE run), pinned base tags, non-root user, dependency layer before source.**
  Why: small attack surface and image, reproducible builds, cached deps make rebuilds seconds not minutes.

## Guardrails

- **Never commit `BUILD_EXERCISE_BRIEF.md` or recruiter material.**
  Why: the repo is public; the brief is the company's private interview material.
