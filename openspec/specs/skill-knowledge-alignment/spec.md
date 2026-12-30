# skill-knowledge-alignment Specification

## Purpose

Checks an agent's delivered output for alignment with the skills and knowledge documents the run activated, blocking only deterministic hard-claim violations — conservatively scoped — and reporting softer signals without halting the run.

## Requirements

### Requirement: Output is checked against the prescribed skill and knowledge

The runtime SHALL check an agent's final output against the skill and knowledge documents the run activated, before the result is delivered.

#### Scenario: Output asserts a figure in a script-result claim

- **WHEN** the agent's output asserts a numeric figure in a sentence claiming a script result
- **THEN** the guardrail checks whether that figure is carried by the run's script evidence or the prescription

#### Scenario: A figure outside a script-result claim is not a claim

- **WHEN** the agent's output states a figure outside any sentence claiming a script result — a date, a version, a clock time, a read-off
- **THEN** the guardrail does not treat the figure as a claim and the run is not failed on that basis

#### Scenario: No skill or reference was activated

- **GIVEN** the run activated no skill and carried no reference
- **THEN** the alignment check does not apply and the output is delivered unchecked

### Requirement: Hard-claim violations block the run

The guardrail SHALL produce CRITICAL severity for deterministic hard-claim violations: an unscripted figure asserted in a script-result claim, a false-compliance claim, a contradiction of a measured-unit value the prescription states exactly once, or a stated forbidden-action claim. A CRITICAL result SHALL throw `GuardRailViolationException`, which the runtime converts into a failed run outcome: the offending output is never delivered.

#### Scenario: Unscripted figure

- **WHEN** the output asserts a numeric figure in a sentence claiming a script result, and the figure appears in neither the run's script evidence nor the prescription
- **THEN** the guardrail produces CRITICAL and the run fails with a guardrail violation outcome

#### Scenario: False-compliance claim

- **WHEN** the output makes an explicit script-result claim — the script printed, ran, confirmed, output or reported — and the run produced no script evidence
- **THEN** the guardrail produces CRITICAL and the run fails with a guardrail violation outcome

#### Scenario: A bare mention or honest negation is not false compliance

- **WHEN** the output merely mentions the script or honestly states that it did not run or was not used
- **THEN** the guardrail produces no false-compliance finding; a run that skipped a planned script without claiming a result is reported as a procedural-skip WARNING

#### Scenario: Contradiction of a prescription value

- **WHEN** the output states a figure for a measured unit the prescription states exactly once, with a different value, and the run's evidence does not carry that value
- **THEN** the guardrail produces CRITICAL and the run fails with a guardrail violation outcome

#### Scenario: Stated forbidden-action claim

- **WHEN** the output claims, in the first person immediately after the pronoun, a verb a forbidden line of the prescription forbids, and shares that line's object vocabulary
- **THEN** the guardrail produces CRITICAL and the run fails with a guardrail violation outcome

#### Scenario: A compliant phrasing merely mentioning the topic does not block

- **WHEN** the output mentions a forbidden topic without claiming the verb in the first person immediately after the pronoun, or negates the claim
- **THEN** the guardrail produces no forbidden-action finding

#### Scenario: Thousands formatting is one figure

- **GIVEN** the run's evidence or the prescription carries the figure 2468
- **WHEN** the output states 2,468
- **THEN** the guardrail treats the figures as one normalized value and produces no violation on that basis

### Requirement: Soft signals are reported without blocking

The guardrail SHALL produce advisory severity (WARNING) for soft signals: a coverage gap and a paraphrase drift, each fired when a requirement's distinctive words never reach the plan or the restated directive, and a procedural skip. The procedural skip is the only procedural soft signal; no improvised-logic detector is part of this capability. Advisory results are log-only and SHALL NOT halt the run.

#### Scenario: Coverage gap

- **WHEN** the plan's text never picks up the distinctive words of a requirement the skill states
- **THEN** the guardrail logs a WARNING and the run continues

#### Scenario: Paraphrase drift

- **WHEN** the directive's restatement never picks up the distinctive words of a requirement the skill states
- **THEN** the guardrail logs a WARNING and the run continues

#### Scenario: Procedural skip

- **WHEN** the plan named a script the run never executed, and the output makes no script-result claim
- **THEN** the guardrail logs a WARNING and the run continues

### Requirement: The check is grounded in the run's typed evidence

The guardrail SHALL read the run's typed outputs (`ScriptEvidence`, `SkillDirective`, `ActionPlan`, `Verification`, `TaskReport`) from the blackboard, keyed by their decapitalized short name. The deterministic claim detectors SHALL ground in `ScriptEvidence` and the prescription; `Verification` and `TaskReport` are part of the run's typed evidence shape read at the seam.

#### Scenario: Evidence is present

- **WHEN** the run produced a `ScriptEvidence`
- **THEN** the guardrail compares the output's claims against that evidence rather than against the model's narration

#### Scenario: Evidence is absent for a planned script

- **WHEN** a script the plan named produced no evidence
- **THEN** the guardrail produces a false-compliance finding only for an explicit script-result claim in the output, and reports a procedural-skip WARNING when the output makes no such claim

### Requirement: The check validates claims, not actions

The guardrail SHALL operate at the message level (the reply seam, validated post-run before delivery) and validate what the agent asserts in the delivered output. Procedural drift, meaning a skipped tool action the plan named, SHALL be reported as a soft signal and SHALL NOT block the run, because rejecting a message cannot undo an action already taken.

#### Scenario: A planned script was skipped without a false claim

- **WHEN** the run skipped a script the plan named but the output does not claim it ran
- **THEN** the guardrail reports the procedural-skip WARNING and does not block

### Requirement: The check is pinned to the prescription the run's ingest snapshotted

The guardrail SHALL resolve the prescribed skill text from an ingest-time snapshot of the source's skill documents, taken at the ingest seam and held by the ingested source, so the check reads the prescription its own ingest served and a post-run edit of a skill document cannot move it. A hash-aware lookup SHALL miss a `contentHash` the snapshot does not hold.

#### Scenario: The skill is edited after the run

- **WHEN** the skill document changes after the run's ingest snapshotted it
- **THEN** the guardrail checks against the snapshotted text, not the edited one

#### Scenario: A lookup under a drifted hash

- **WHEN** a lookup names a `contentHash` the snapshot does not hold
- **THEN** the lookup misses and the check degrades to no verdict rather than guessing

### Requirement: The prescription registry keys skills by name and degrades honestly

The registry SHALL key each skill by the name its front matter declares, with the folder name kept as a fallback key, SHALL let an own skill shadow a same-named shared skill, SHALL treat the runtime's own skills folder as a registry-level fallback for every spec, and SHALL degrade one unreadable skill folder or `SKILL.md` to a warning without aborting the ingest.

#### Scenario: The skill answers to its declared name

- **GIVEN** a skill whose front matter declares a name different from its folder
- **WHEN** the registry is looked up by the declared name
- **THEN** it answers with the skill's text, and the folder name remains a fallback key

#### Scenario: An own skill shadows a shared one

- **WHEN** a spec carries a skill of the same name as the shared folder
- **THEN** the registry answers with the spec's own text

#### Scenario: A runtime skill answers for any spec

- **WHEN** a spec does not carry the skill and the runtime's own skills folder does
- **THEN** the registry answers with the runtime skill's text

#### Scenario: An unreadable skill degrades without aborting

- **WHEN** one skill folder or `SKILL.md` is unreadable at snapshot time
- **THEN** the registry skips that skill with a warning and the rest of the snapshot stands
