# Changelog

Newest first. Every entry: what changed and why.

## 2026-07-10

- **Backend scaffold.** Spring Boot 3.5.16 (pinned — Initializr now defaults to 4.x),
  Java 17, Gradle, web + validation starters, port 8080 via `application.yml`,
  `case_v1.json` on the classpath. Why: proves the toolchain end to end (test + boot)
  before any feature code exists.
- **Process scaffolding.** Added `CLAUDE.md`, `docs/conventions.md`,
  `docs/architecture.md`, `context.md`, this changelog, the `/super-review` skill, and
  pre-approved tool permissions. Why: the exercise grades process and progression;
  conventions and architecture are written down before the first line of backend code
  so every later change can be reviewed against them.
