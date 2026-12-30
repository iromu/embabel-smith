# P2 Result: CRITICAL Against a Real Prescription

## Question

Does an alignment check produce CRITICAL for a figure absent from script evidence against the
real `workspace-inventory` prescription, and what does the landed post-run seam do with it?
And is a bounded re-run with the violation as feedback worth building (design Q4)?

## Test

Two legs:

1. **Deterministic** (`CriticalProbeTest`, 5 tests): the real SKILL.md text as prescription,
   synthetic script evidence and replies — an improvised figure, a compliant quote, a
   false-compliance claim, and soft signals — through the probe copy of the check and its
   `checkOrHalt`, which mirrors the landed seam.
2. **Live** (`LivePackRunProbeIT`): the real `agent-specs/skill-first-agent/` repo ingested
   and run through the frozen `RuntimeCore` with the process script engine on, over the goal
   `taskReported` and a request that invites an improvised figure ("Quote the exact figure
   the script prints, do not estimate."). The delivered output is checked with the P1
   registry as prescription source and the run's blackboard as evidence. Gated on
   `OPENAI_CUSTOM_BASE_URL`; run with `EMBABEL_MODELS_DEFAULT_LLM=thinking`.

## Result

### Deterministic leg — the split validates

- An improvised figure the script evidence does not carry → **CRITICAL**; `checkOrHalt`
  throws `GuardRailViolationException`, which the landed seam turns into a failed run
  outcome. There is no retry at this seam.
- A reply quoting the evidence's figures → silent.
- A script-backed claim with no evidence behind it (false compliance) → **CRITICAL**.
- Soft signals (a requirement the plan never picks up, a planned script that never ran) →
  **WARNING**, logged, the run continues.

### Live leg — the run completed; the check was silent, honestly

- **Model finding:** `instruct` fails this pipeline — after the skill-tool loop its
  final reply is prose where the platform binds JSON (`Action-select` retried 5 of 5, all
  `JsonParseException: Unrecognized token 'Now'`). `thinking` completes the whole
  pipeline. Live multi-step runs on this endpoint need the thinking model.
- **The full pipeline ran** (218 s): orient → select (called the skill tools, including the
  script tool, inside its loop) → plan → script (the engine ran `inventory.py`; it printed
  `no input files staged` because the step passed no input files) → act →
  verifyAgainstCriteria → composeTaskReport. `success=true`.
- **Blackboard shape — recorded, closing poc-32's P3 pending:** every step output binds as
  a `java.util.LinkedHashMap` under its decapitalized short name (`skillDirective`,
  `actionPlan`, `scriptEvidence`, `verification`, `taskReport`, `runBrief`, `workLog`),
  with keys equal to the `DynamicType` property names (`skill`, `instructions`, `ran`,
  `output`, `met`, …). The `TraceRecorder` read pattern is confirmed, and the production
  checker gets a typed map-access path beside text rendering.
- **Prescription:** the registry resolved the shared `workspace-inventory` SKILL.md for the
  pack that exports `taskReported` (`skill-first-verify`) through the parent's shared
  `skills/` folder — the P1 own-then-shared scan against the real repo layout.
- **Findings: none — and that is the correct verdict.** The delivered output (the
  `TaskReport` map, `outcome=not done`) backs its hard claims with `ScriptEvidence`: the
  quoted run ("exited 0", "no input files staged") matches the evidence (`ran=true`), and
  its only figure (`0`) is carried by the evidence text. The plan and the directive both
  pick up the skill's workflow requirements (no coverage gap, no paraphrase drift), and the
  planned script ran (no procedural skip). The landed seam would deliver.
- **What the check did not flag, named:** the `act` step's narrative claimed no tool was
  offered while quoting a completed run — a contradiction the pack's own
  `verifyAgainstCriteria` step caught (`met=false`). The delivered reply's *negative*
  claim ("no script tool is callable") runs against `ran=true` evidence, but a
  negative-claim check is outside the spec's CRITICAL enumeration (unscripted figure,
  false compliance, reference contradiction, forbidden-action claim). Recorded as a
  candidate extension; not built — D2 keeps CRITICAL to the enumerated decidable core, and
  the pack's verify step already covers this failure mode.

### Q4 — bounded re-run with the violation as feedback

**Not worth building in this change.** The evidence: the deterministic detections are exact
(no false blocks on compliant text), the live run shows the pipeline's own verify step
already self-corrects narrative contradictions, and the landed seam's failed outcome names
the violation — the operator or harness holds the message and the remedy. A re-run loop
adds retry policy, feedback format, and cost at a seam that deliberately has no retry
(design D2). Revisit if a host reports that failed runs need self-healing.

## Settled

- The CRITICAL/WARNING claims split validates against real prescription text and real
  script output: hard-claim violations block, soft signals report, compliant runs pass.
- The blackboard shape at validation time is `LinkedHashMap` under decapitalized short
  names — the production checker reads typed keys off the map, falling back to rendered
  text.
- Q4: no bounded re-run in this change.
