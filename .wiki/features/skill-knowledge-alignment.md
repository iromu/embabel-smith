---
title: "Skill-Knowledge Alignment"
type: "feature"
status: "active"
language: "default"
source_paths:
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails/SkillKnowledgeAlignmentChecker.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails/SkillPrescriptions.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RuntimeCore.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/IngestedSource.java
  - poc/poc-33-skill-alignment-probe/
  - docs/concepts/skill-knowledge-alignment.md
updated_at: "2026-12-30"
---
# Skill-Knowledge Alignment

A skill-first agent follows a prescription: a `SKILL.md` stating what the run must do, the scripts
it should run, and the figures it may quote. **Alignment drift** is the delivered output straying
from that prescription — quoting a figure no script produced, claiming a script result the run did
not produce, contradicting a figure the prescription states, or asserting a forbidden action. The
alignment check is a runtime-wired, specification-scoped post-run validation of exactly that, and the sibling
of the [[output-guardrails]] reply check: the same `RuntimeCore` delivered-output site, the same
severity ladder, the same fail-before-delivery enforcement — but grounded in the run's own evidence
rather than a declared concern list.

It is **not** a declared `guardrails` concern: the concern vocabulary is closed (the validator
refuses values outside the six), and exposing alignment as a declared concern is a follow-up format
change. The check is wired into the runtime directly, scoped to the specifications that carry skills.

## The seven detectors

Four are the deterministic hard-claim core and report **CRITICAL** — the run fails and the offending
output is never delivered:

- **Unscripted figure** — a figure asserted inside a sentence claiming a script result, carried by
  neither the run's `ScriptEvidence` nor the prescription (thousands separators normalized away).
- **False compliance** — an explicit script-result claim ("the script printed, ran, confirmed…")
  with no script evidence in the run.
- **Reference contradiction** — a figure for a measured unit the activated skill states exactly
  once, with a different value the run's evidence does not carry.
- **Forbidden-action claim** — a first-person claim of a verb the skill forbids, sharing that
  line's object vocabulary.

Three are soft signals reporting **WARNING** — logged, never blocking: **coverage gap** (a
requirement whose distinctive words never reach the plan), **paraphrase drift** (a requirement whose
words never reach the restated directive), **procedural skip** (a planned script never executed,
without a false claim about it). The split is by determinism, not importance: a CRITICAL at the
reply seam kills a compliant run's output, so CRITICAL is limited to what is decidable without a
judge. Thresholds are deliberately conservative — a miss is preferred to a false block; honest
negations ("I did not use the script") are not claims.

## The prescription source

`SkillPrescriptions` snapshots the skill documents **at ingest time** — the specification's own `skills/`
folder and the parent's shared one, own copy shadowing shared by name, declared front-matter name
keyed with the folder name as fallback, the runtime's own skills folder as a registry-level
fallback — and `IngestedSource` carries that snapshot, so a post-run disk edit cannot move what the
check reads. A snapshot is used rather than a re-read because the specification `contentHash` covers the
YAML surface only: a `SKILL.md` edit leaves the hash untouched. One unreadable skill degrades with a
warning instead of aborting the ingest; a lookup naming a different hash misses and the check
degrades to no verdict rather than guessing.

The check reads the run's typed outputs off the blackboard — `ScriptEvidence`, `SkillDirective`,
`ActionPlan`, `Verification`, `TaskReport` — keyed by their decapitalized short names, the shape
`TraceRecorder` already reads (POC 33, P2). `RuntimeCore` wires the check at the delivered-output
site on both the fresh and resumed paths.

## What this is not

Not action gating — a skipped tool action the plan named is reported as a soft signal, never
prevented (rejecting a message cannot undo an action already taken). No bounded re-run — a CRITICAL
fails the run; the failed outcome names the violation and the operator holds the remedy.

POC 33 settled the two open points against the real `agent-specs/skill-first-agent` specification: the
prescription source (P1) and the CRITICAL/WARNING split against real prescription text (P2 — the
live run's hard claims were evidence-backed, so the check stayed silent).

Full detail: `docs/concepts/skill-knowledge-alignment.md`.
