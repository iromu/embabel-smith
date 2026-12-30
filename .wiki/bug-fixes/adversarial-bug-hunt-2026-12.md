---
title: "Adversarial Bug Hunt — 2026-12"
type: "bug-fix"
status: "stale"
language: "default"
source_paths:
  - docs/evidence/backlog.md
updated_at: "2026-12-30"
---
# Adversarial Bug Hunt — 2026-12

> **Stale record (2026-12-30).** The hunt's two source reports — `docs/evidence/BUG_HUNT_REPORT.md` and `docs/evidence/BUG_HUNT_BACKLOG.md` — moved to the gitignored `.qwen/handoff/` agent state and left the tracked docs register; their durable content, the ten open investigation leads, is folded into `docs/evidence/backlog.md`. The invariants below were hardened in the product and remain current; this page is kept as the historical record of the hunt.

An adversarial hunt over the shipped Java modules, the admin and studio frontends, process and
filesystem boundaries, and the CI workflows, run at source baseline `55e3384c` on `poc/iteration-13`
(frozen `poc/` excluded, no production code changed by the hunt itself). 35 candidates were verified;
**21 confirmed findings were fixed on 2026-12-29, each pinned by a regression test that fails against
the pre-fix code**. The fixed entries left the report and backlog — the resolutions ledger in
`docs/evidence/BUG_HUNT_BACKLOG.md` § Resolutions is the record; the report keeps the status
vocabulary, the not-re-filed items and the investigate-only leads.

## The invariants the wave hardened

- **Paths stay inside what the caller owns** — `SpecPaths` carries the one containment rule (a name
  resolves strictly under its caller's directory), enforced by the writers, both publishers, the
  builder's write paths and the simulate seam; the validator refuses an unsafe name as
  `UNSAFE_NAME`. A spec-declared name (manifest, process, step, type, agent) is model output or an
  unauthenticated HTTP body, and `../../evil` used to write or delete outside the given directory.
- **Writes refuse what they cannot keep** — one agent name per directory, no jar entry escaping the
  extraction root, a reorder preserving the manifest version and process, a reference round-tripping
  as the object it was read as; a path-backed reference that traverses or names an absolute path
  outside the spec root is no longer accepted ([[agent-spec-format]]).
- **Publishers fail safe** — a folder replacement stages the new tree in a sibling directory and
  moves it into place only once the writer finished; a git publish **without pushing is refused**
  (a no-push commit would die with the publisher's temporary clone); the git source location reports
  the repository and ref, not the spec name ([[spec-sources]], [[embabel-smith-builder]]).
- **Cancellation owns the whole process tree** — an interrupted `CommandTool` kills, reaps and joins
  its readers; `ToolRunner` wraps commands in `setsid` where available so a timeout terminates the
  group, detached children included.
- **The script engines draw one budget and decide file access on resolved paths** — the documented
  cap bounds the combined stdout+stderr payload, and a symlink inside a skill folder no longer reads
  or writes what it points at outside ([[skill-scripts-graaljs]], [[skill-scripts-graalpy]]).
- **The no-auth surfaces stop carrying internals** — streaming error paths log the failure and put a
  stable message on the wire; the reply projection takes the envelope's last content field so an
  earlier reasoning part never hijacks the live draft ([[a2a-endpoint]], [[a2ui-surface]],
  [[copilotkit-surface]]).
- **Polling is proportional** — `TraceStore.findRun` deserializes only the candidate lines carrying
  the id, so a status poll no longer reads the whole trace history ([[embabel-smith-runtime]]).
- **Nothing leaks or hangs per request** — the eval's assembled spec dirs die in the invoker's
  finally and the lazily-read backing dirs live under one per-module shutdown sweep (`StagedDirs`);
  a failed git publish clone deletes its work dir before rethrowing; both git runners redirect merged
  output to a temp file so a stalled process reaches its bounded wait instead of deadlocking on a
  flooded pipe; the CopilotKit SSE emitter carries the same ten-minute bound the siblings use, and
  `message/stream` dispatches the run on a virtual-thread executor so that timeout can fire.
- **The trust tier parses strictly** — one `TrustTiers.parseStrict` refuses blank and unknown tiers
  with an error naming the supported ones; the two studio request surfaces used to fail open to HIGH
  on a mistyped tier ([[trust-tiers]]).
- **The studio's storage settings stop serving passwords** — both storage endpoints return masked
  settings with the passwords nulled, and a blank submitted password resolves as *unchanged*, keeping
  the stored one ([[embabel-smith-studio-storage]]).

Also fixed, each with its own test: the MS Teams JWT validator refusing a token with no `exp`,
`delivery=connector` without `auth-enabled` refused at boot with connector sends pinned to https Bot
Framework hosts ([[msteams-surface]]); Locale.ROOT hygiene where a Turkish-locale JVM wrote `hıgh`
for `high` and rejected `HYBRİD` for `hybrid`; the form checkpoint surviving a framework-typed
awaitable and malformed numeric submissions refused as form errors ([[hitl-form-step]]); the admin
hash deep-links surviving URL-form identities ([[admin-surface]]); the improvement loop quarantining
a corrupt lifecycle sidecar instead of letting an unchecked Jackson 3 parse failure kill the whole
pass; a partial skill-folder assembly no longer masquerading as a complete one (completion marker);
zero-input steps seeding the flow again; and resume honouring the lifecycle gate, so retiring a specification
revokes its parked runs ([[spec-lifecycle]]).

## Still open

Ten **investigate-only** leads stay open until their stated probes produce evidence — including
`destroyForcibly()` descendants in the git runners, `RemoteSkills.GitTree` subpath containment,
streamed drafts preceding a post-run CRITICAL rejection, and the two-argument prescription lookup in
the production alignment checker ([[skill-knowledge-alignment]]). They are hypotheses with a named
probe each, not findings: `docs/evidence/BUG_HUNT_REPORT.md` § Investigate only.
