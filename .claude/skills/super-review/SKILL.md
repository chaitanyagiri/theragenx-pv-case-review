---
name: super-review
description: Read-only convention-and-correctness review of the current uncommitted changes by a subagent. Run after every vertical slice, before committing. Reports issues ranked CRITICAL/HIGH/MEDIUM; never edits anything.
---

# /super-review

Spawn ONE review subagent using the Agent tool with `subagent_type: "Explore"` (it is
read-only by construction: Read/Grep/Glob, no Edit/Write). Wait for it synchronously
(`run_in_background: false`). Then relay its FULL report to the user verbatim — do not
summarise it away, do not act on findings, do not commit. The user decides what gets
fixed.

## Prompt to give the subagent

Include, verbatim, in the subagent prompt:

1. Instruction to FIRST read `docs/conventions.md` and `docs/architecture.md` — they are
   the review baseline.
2. The list of files changed in this slice (get it from `git status --short` and
   `git diff` yourself before spawning; pass both the file list and a summary of intent).
3. The review checklist below.
4. Output format: findings ranked CRITICAL / HIGH / MEDIUM, each with file:line, the
   violated rule (quote the convention), why it's a problem here, and a suggested fix
   direction (no code edits). End with a verdict line: `PASS` (no CRITICAL/HIGH) or
   `FAIL` (any CRITICAL/HIGH). If nothing is found, say so explicitly — do not invent
   findings to seem useful.

## Review checklist

- **Spring singleton state & concurrency** — mutable fields on singletons; shared state
  mutated outside atomic `compute`/`computeIfAbsent`; non-atomic read-modify-write.
- **Silent fallbacks** — catch-and-continue, default values masking failures, empty
  catch blocks, `.orElse(...)` hiding an error path that should be loud.
- **Magic strings** — statuses, error codes, section keys, header/MDC names appearing as
  string literals in comparisons or branches instead of enums/constants.
- **Envelope integrity** — any endpoint or error path returning a body that is not the
  `{success, data|error, trace_id}` envelope; missing trace_id; error codes not from
  the namespaced constants.
- **Merge correctness** — against the pseudocode in architecture.md: value-only
  comparison, `untouched` carry-forward never drops fields, `previous_value` only on
  `overridden`, `missing_fields` verbatim, version assignment, single pipeline for
  baseline + follow-ups.
- **Meaningful tests only** — tests whose failure would not signal a real bug;
  assertion-free tests; tests of framework behavior; missing merge edge cases.
- **Architecture boundaries** — slice-to-slice imports bypassing `common/` or the
  sanctioned `CaseService` seam; DTO/model leakage across slices.
- **Shell/Docker discipline** (when ops files changed) — missing `set -euo pipefail`,
  unquoted expansions, unchecked external calls, non-atomic writes, interactive
  prompts, unpinned base images, root runtime user.

## Hard rules

- The subagent must NOT edit, write, or execute anything — review only.
- Relay the report in full, then STOP and wait for the user's commit decision.
