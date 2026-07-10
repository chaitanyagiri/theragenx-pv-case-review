# TheragenX PV Case Review — Build Exercise

Interview exercise graded on process as much as output; the Claude Code session log is
itself evaluated. Work in small reviewed increments: propose, wait for approval, build.

## Mental model
AI extracts fields from a document — each field `{value, confidence, source}`, grouped
in sections. Follow-up payloads arrive later; merge onto the stored version and annotate
every field `unchanged | overridden | new | untouched`. A human reviews the merged case
in a React UI and raises queries against specific fields.

## Deliverables (one public repo)
| Dir | Stack |
|---|---|
| `/backend` | Java 17, Spring Boot 3.x, Gradle |
| `/ops` + root Docker/Make | Docker, bash, Make |
| `/frontend` | Vite + React + TypeScript (built live) |

## Reading order — before every task
1. `context.md` — never repeat a mistake logged there
2. `docs/conventions.md` — the rulebook
3. `docs/architecture.md` — endpoints, envelope, merge algorithm

## Workflow — every feature, no exceptions
1. Plan in chat first; wait for approval.
2. Implement one small vertical slice.
3. Run `/super-review`; show the full report. Don't auto-commit.
4. Conventional Commit (scope = module), every 10–15 min.
5. Same commit updates `context.md` + `CHANGELOG.md` — not done until docs reflect it.

## Principles (full rulebook in conventions.md)
KISS first, DRY after 3rd occurrence. No silent fallbacks — fail loud or stop and ask.
No magic strings — statuses, error codes, section keys are enums/constants. One response
envelope `{success, data, trace_id}`. trace_id on every request via filter + MDC.
Vertical slices; cross-module sharing only via `common/`. ConcurrentHashMap with atomic
compute. Validation→400, unknown→404, our fault→500 (stacktrace logged, never returned).
Typed DTOs, never raw Map. Meaningful tests only. JSON is snake_case.

## Commands
Backend: `cd backend && ./gradlew bootRun` (port 8080) · tests: `./gradlew test`
Ops: `./ops/run.sh {build|start|stop|test|logs|clean}` · `make help`

## Guardrails
NEVER commit `BUILD_EXERCISE_BRIEF.md` or recruiter material — this repo is public.
The brief says "don't over-engineer": obey it.
