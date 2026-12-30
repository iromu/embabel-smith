# output-guardrails Specification

## Purpose

The agent spec format can declare output guardrails that inspect replies, side-effect summaries, and typed objects before delivery, with both deterministic (regex, schemas, permissions, transaction limits) and model-based (judge models for semantic drift, hallucination) mechanisms.

## Requirements

### Requirement: Agent spec declares guardrails

The agent spec format SHALL allow declaring guardrails at the agent level and at the step level. Both lists compose as a union: the runtime collects the agent-level declarations plus every step's declarations, in declaration order, and applies the union at the run-level seams. Per-step scoping is not observable at those seams — the platform exposes only the final result after the tool loop (POC P7), so a step-level declaration applies to the run's delivered output, the run's post-conversion objects, and the spec's script calls, beside the agent-level ones.

#### Scenario: Agent-level guardrail declared

- **WHEN** an agent spec declares a guardrail in the agent-level `guardrails` list
- **THEN** the guardrail applies to the agent's run output

#### Scenario: Step-level guardrail declared

- **WHEN** a step declares a guardrail in its step-level `guardrails` list
- **THEN** the guardrail joins the run's union at the run-level seams

#### Scenario: Both agent-level and step-level guardrails

- **WHEN** an agent declares a guardrail and a step declares a guardrail
- **THEN** both guardrails are collected into the run's union (union composition)

### Requirement: Guardrail names kind, target, and concern

Each guardrail declaration SHALL name a mechanism kind (deterministic or model-based), a target (reply, side-effect, or typed-object), and a concern (secrets, policy, hallucination, permissions, calculation, or other).

#### Scenario: Deterministic secret check on reply

- **WHEN** a guardrail declares `kind: deterministic`, `target: reply`, `concern: secrets`
- **THEN** the runtime constructs a regex-based rail that inspects the reply text for secret patterns

#### Scenario: Model-based policy check on reply

- **WHEN** a guardrail declares `kind: model-based`, `target: reply`, `concern: policy`
- **THEN** the declaration validates and round-trips, and the runtime logs that the rail was skipped pending enforcement wiring (see the model-based requirement)

#### Scenario: A guardrail names a value the format does not own

- **WHEN** a guardrail declares a `kind`, `target`, `concern` or `severity` outside the format's domains
- **THEN** validation refuses the spec (`GUARDRAIL_UNKNOWN_KIND`, `GUARDRAIL_UNKNOWN_TARGET`, `GUARDRAIL_UNKNOWN_CONCERN` or `GUARDRAIL_UNKNOWN_SEVERITY`) rather than the declaration reading as configured while enforcing nothing

### Requirement: Reply guardrails fire post-tool-loop

Reply guardrails SHALL fire after the tool loop completes, on the final result only. Intermediate tool-calling iterations are not validated.

#### Scenario: Multi-step agent with reply guardrail

- **WHEN** a multi-step agent runs with a reply guardrail declared
- **THEN** the guardrail fires once, after the final step's output is produced, before the result is returned

### Requirement: Side-effect guardrails fire at the tool-call boundary, disclosed not refused

Side-effect guardrails SHALL fire at the skill-script execution boundary the Java host controls. The platform builds `ToolCallInspector`s internally per step, so a host declaration never reaches one; the host-reachable seam is the script execution engine, which the runtime wraps. A side effect is irreversible and the preventive seam is out of a host's reach, so the enforcement is detective: a detection is disclosed in the log at its severity and the call runs regardless — no side-effect detection is refused. The rails inspect the call's argument strings, its stdin, the input files' path strings, and a successful script's output — not the script's source or the input files' contents.

#### Scenario: Secret-carrying script call disclosed

- **WHEN** a side-effect guardrail is declared and a script call carries a secret pattern
- **THEN** the wrapped engine runs the call and logs the detection at its severity, naming the call and the detection — not the call's content, whose logging would leak what the rail exists to catch

### Requirement: Typed-object guardrails fire post-conversion

Typed-object guardrails SHALL fire after the run delivers its output: the runtime renders the run's converted output objects — the objects the steps declare as their outputs — off the blackboard and checks them against the spec's typed-object guardrails; input bindings are not checked. This is the post-conversion seam a Java host reaches on 1.5.6, the jakarta validation path being unobservable for spec-generated types (POC P5). Checks run on delivered runs only; a parked or failed run's intermediates are not checked.

#### Scenario: Converted object checked against a typed-object guardrail

- **WHEN** a typed-object guardrail is declared and a run delivers a converted object carrying a violation
- **THEN** the runtime renders the converted object off the blackboard and the rail inspects it there

### Requirement: Resumed runs are checked before delivery

A resumed run SHALL have its delivered output checked the way a fresh run's is, and a resumed run whose guardrail spec cannot be resolved SHALL fail rather than deliver its output unchecked.

#### Scenario: Resumed run completes with a delivered output

- **WHEN** a run parked at a form step resumes and completes
- **THEN** the runtime checks the delivered output against the spec's reply and typed-object guardrails before returning the result

#### Scenario: An unresolvable spec fails the run

- **WHEN** a resumed run completes but the spec that ran cannot be resolved for checking
- **THEN** the run fails rather than delivering its output unchecked

### Requirement: Severity ladder controls enforcement

Each guardrail SHALL produce a `ValidationResult` with a severity (INFO, WARNING, ERROR, or CRITICAL). At the reply and typed-object seams, INFO, WARNING, and ERROR are log-only; CRITICAL throws `GuardRailViolationException`, which the runtime converts into a failed run outcome — the offending output is never delivered. At the side-effect seam the ladder shapes the log only: the call has already run and is irreversible, so a detection is disclosed at its severity and never refused. The severity a rail reports is the one its built-in check produces; the `severity` a declaration carries is pending enforcement wiring.

#### Scenario: CRITICAL severity halts run

- **WHEN** a reply or typed-object guardrail produces a CRITICAL severity result
- **THEN** the runtime throws `GuardRailViolationException` and the run's outcome is a guardrail failure

#### Scenario: ERROR severity logs only

- **WHEN** a guardrail produces an ERROR severity result
- **THEN** the runtime logs the violation but the run continues

### Requirement: Model-based guardrails carry the judge declaration, enforcement pending

The format SHALL carry a `model-based` guardrail's judge `prompt` declaration, and the guardrail system SHALL NOT introduce a new model provider dependency — enforcement, when wired, reuses the agent's configured chat model as the judge (POC P2: no per-interaction construction seam exists on 1.5.6, so the wiring is deferred). Today the runtime skips model-based declarations at every seam and logs the skip; the declaration ingests, validates, and round-trips.

#### Scenario: Model-based guardrail declared

- **WHEN** a guardrail declares `kind: model-based`
- **THEN** the declaration validates and round-trips, and the system logs that the rail was skipped pending enforcement wiring (the side-effect seam logs the skip at ingest, the reply and typed-object seams at check time)

### Requirement: Guardrail declaration is centrally owned

The guardrail declaration keys SHALL be owned by the spec format's centrally-owned-keys convention (the validator declares known keys per file type). The format's writer SHALL preserve the declaration on round-trip.

#### Scenario: Guardrail declaration round-trips

- **WHEN** an agent spec with guardrail declarations is read, written, and read again
- **THEN** the guardrail declarations are byte-identical in the second read

#### Scenario: A key the format does not own is refused

- **WHEN** a spec's `manifest.yml` carries a top-level key the format does not write (a misspelled `guardrail:` among them)
- **THEN** validation refuses the spec (`MANIFEST_UNKNOWN_KEY`) rather than the key being databound away in silence

### Requirement: Guardrail composition is deterministic

When multiple guardrails apply to the same output (agent-level + step-level, or multiple step-level), the runtime SHALL evaluate every applicable rail before deciding the outcome: in declaration order, logging each advisory result, and halting the run if any rail produces CRITICAL severity — every rail is evaluated even when an earlier one is CRITICAL.

#### Scenario: Multiple guardrails on one output

- **WHEN** three guardrails apply to one output
- **THEN** the runtime evaluates all three, logs each result, and the run halts if any produces CRITICAL severity
