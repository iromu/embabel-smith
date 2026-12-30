# Skill and knowledge alignment

A skill-first agent follows a prescription: a `SKILL.md` that states what the run must do, the
scripts it should run, and the figures it may quote. Alignment drift is the delivered output
straying from that prescription — quoting a figure no script produced, claiming a script result the
run did not produce, contradicting a figure the prescription states, or asserting an action the
skill forbids.
**Skill-knowledge alignment** is a runtime-wired, spec-scoped post-run check that validates what an
agent asserts in its delivered output against the skill and knowledge documents the run activated.
It is the sibling of the [output guardrails](output-guardrails.md) reply check: the same
`RuntimeCore` delivered-output site, the same severity ladder, the same fail-before-delivery
enforcement — but grounded in the run's own evidence rather than a declared concern list.

The check is not a declared `guardrails` concern. The concern vocabulary is closed — the validator
refuses values outside `secrets, policy, hallucination, permissions, calculation, other` — and
exposing alignment as a declared concern is a follow-up format change. The alignment check is wired
into the runtime directly, scoped to the specs that carry skills, and handed the prescription at the
call site.

## The checks

The check runs seven detectors over the delivered output. Four are the deterministic hard-claim core
and report **CRITICAL** — the run fails and the offending output is never delivered. Three are soft
signals and report **WARNING** — they are logged and the run continues.

| Check | Severity | What it sees |
| --- | --- | --- |
| Unscripted figure | CRITICAL | The output asserts a figure in a sentence claiming a script result, and the figure appears in neither the run's script evidence nor the prescription. |
| False compliance | CRITICAL | The output makes an explicit script-result claim — the script printed, ran, confirmed, output or reported — but the run produced no script evidence. |
| Reference contradiction | CRITICAL | The output states a figure for a measured unit the activated skill states exactly once, with a different value, and the run's evidence does not carry it. |
| Forbidden-action claim | CRITICAL | The output claims, in the first person immediately after the pronoun, a verb the skill forbids, and shares that line's object vocabulary. |
| Coverage gap | WARNING | A requirement the skill states whose distinctive words never reach the plan. |
| Paraphrase drift | WARNING | A requirement whose distinctive words never reach the agent's restated directive. |
| Procedural skip | WARNING | The plan named a script the run never executed, and the output does not falsely claim it did. |

The split is by determinism, not by importance. At the reply seam a CRITICAL fails the run's
delivery, so a wrong block kills a compliant run's output rather than saving a retry; CRITICAL is
therefore limited to what is decidable without a judge — a figure no evidence carries, a claim the
evidence contradicts. The soft signals are lexical checks set deliberately below that bar: a
requirement the plan never picked up, a restatement that never carried it, a script that was
planned but skipped. They are real drift, but they are reported, never blocked — no model judges
anything at this seam, and no improvised-logic detector exists here.

The thresholds are deliberately conservative: a miss is preferred to a false block. The
unscripted-figure check, for example, fires only inside a sentence claiming a script result — a
date, a version, a clock time, a read-off outside such a sentence is not a claim — and thousands
formatting is normalized, so `2,468` and `2468` are one figure. The forbidden-action check fires
only when the output claims the forbidden verb in the first person *immediately after the pronoun*
*and* shares the forbidden line's object vocabulary, so a compliant phrasing that merely mentions
the topic, or negates the claim, passes.

## Evidence grounding

The check reads the run's typed outputs off the blackboard — `ScriptEvidence`, `SkillDirective`,
`ActionPlan`, `Verification`, `TaskReport` — keyed by their decapitalized short name, the shape
`TraceRecorder` already reads and the live probe confirmed: every step output binds as a
`LinkedHashMap` under its decapitalized short name. The deterministic claim detectors ground in two
sources: the `ScriptEvidence` the run actually produced and the prescription itself.
`Verification` and `TaskReport` are read as part of the run's typed evidence shape at the seam; no
hard-claim detector gates on them.

The unscripted-figure check is then a containment test over normalized figures: thousands
separators are formatting, so `2,468` and `2468` are one figure. A figure the output asserts in a
sentence claiming a script result must appear in the `ScriptEvidence.output` the run actually
produced, or in the prescription; a figure carried by either is grounded, and one neither carries
is a claim the run did not earn. Bare figures outside such a sentence — dates, versions, clock
times, read-offs — are not claims, and do not block.

When a script the run was to execute produced no evidence, an explicit script-result claim in the
output is false compliance — the evidence is absent, so the claim is not earned. An honest negation
— "I did not use the script", "The script did not run" — is not a claim: when the plan had named
the script, it reads as the procedural-skip signal.

## The prescription source

The check needs the prescribed skill text — the `SKILL.md` the run followed — to know what the skill
asked for and what it forbade. It resolves that text from an **ingest-time registry**
(`SkillPrescriptions`), snapshotted when the runtime ingests the spec and held by the
`IngestedSource` that same ingest produced: the checker reads the snapshot its own ingest took, so
a post-run disk edit cannot move what the check reads. The spec's own `skills/` folder and the
parent's shared one are both scanned, mirroring how the platform offers skills: an own copy shadows
a shared one of the same name, and each skill answers to the name its front matter declares, with
the folder name kept as a fallback key. The runtime's own skills folder is snapshotted into a
registry-level fallback that any spec-name lookup falls back to. One unreadable skill folder or
`SKILL.md` degrades that skill in the snapshot with a warning; the rest stands and the ingest is
not aborted.

The registry, not a re-read, because the spec `contentHash` covers the spec's YAML surface only — a
`SKILL.md` edit leaves the hash untouched, so a contentHash-pinned re-read cannot see an edit, and
extending the hasher's allowlist would shift every existing hash. The platform serves the activated
skill's text from loaded metadata, so the ingest-time snapshot is exactly what a run following the
ingest saw. The snapshot is immune to post-run edits by construction. The registry also offers a
hash-aware lookup: one that names a `contentHash` other than the snapshotted one misses, so a
drifted spec version degrades the check to no verdict rather than guessing.

The residual window is named: reference files the platform's resource tools may read from disk at
invocation time are not snapshotted. The reference-contradiction check therefore reads measured-unit
figures stated in the prescription — the activated `SKILL.md` — not invocation-time reference
documents. The check's evidence base — the activated skill's instructions, the script evidence — is.

## What this is not

- **Not action gating.** The check validates claims in the delivered output, at the reply seam. A
  skipped tool action the plan named is reported as a soft signal, never prevented: rejecting a
  message cannot undo an action already taken. No improvised-logic detector runs at this seam.
  Action gating is the output-guardrails side-effect concern.
- **Not a declared concern.** The alignment check is runtime-wired and spec-scoped, independent of
  the `guardrails` declaration. Exposing it as a declared concern is a follow-up format change.
- **No bounded re-run.** A CRITICAL fails the run; there is no retry loop that feeds the violation
  back. The failed outcome names the violation, and the operator or harness holds the message and the
  remedy. A re-run loop would add retry policy, feedback format, and cost at a seam that
  deliberately has no retry.

## Evidence

- The check — `SkillKnowledgeAlignmentChecker` (the seven detectors, the severity ladder, the
  blackboard reads); the prescription registry — `SkillPrescriptions`; the wiring — `RuntimeCore`
  (the delivered-output site, fresh and resumed paths) and `IngestedSource` (carries the snapshot
  the same ingest's checker reads).
- The tests — `SkillKnowledgeAlignmentCheckerTest` (the four CRITICAL and three WARNING paths, the
  conservative legs — bare figures outside a script-result claim, honest negations, thousands
  formatting), `SkillPrescriptionsTest` (snapshot pinning against a disk edit, the drifted-hash
  miss, the shared-folder scan, the declared-name keying with folder fallback, own-shadows-shared,
  the runtime-folder fallback), and `SkillKnowledgeAlignmentOutcomeTest` (the delivered-output
  wiring at the `RuntimeCore` site against the `skill-first-agent` spec's real skill text, on a
  mocked platform: a hard-claim violation fails the run, a soft signal reports without halting, a
  compliant reply is delivered).
- The probes — [`poc-33-skill-alignment-probe`](../../poc/poc-33-skill-alignment-probe/README.md):
  P1 (the prescription source is an ingest-time registry; the spec hash never covers `SKILL.md`),
  P2 (the CRITICAL/WARNING split validates against real prescription text; the live run's hard
  claims were evidence-backed and the check stayed silent; the blackboard shape).
