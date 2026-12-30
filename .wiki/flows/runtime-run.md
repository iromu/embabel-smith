---
title: "Runtime run flow (POC 1)"
type: "flow"
status: "active"
language: "default"
source_paths:
  - "poc/poc-1-no-code-runtime/src/main/java/org/iromu/embabel/smith/runtime/NoCodeRuntime.java"
  - "poc/poc-1-no-code-runtime/src/main/java/org/iromu/embabel/smith/runtime/SpecRunner.java"
  - "poc/poc-1-no-code-runtime/src/main/java/org/iromu/embabel/smith/runtime/PlannerResolver.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/AgentSpecRunService.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RuntimeSkills.java"
  - "modules/runtime/runtime-common/src/test/java/org/iromu/embabel/smith/runtime/AgentSpecRunServiceGoalChoiceTest.java"
  - "modules/runtime/runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/A2uiController.java"
updated_at: "2026-12-21"
---

# Runtime run flow (POC 1)

POC 1 is the **keystone**: the fixed no-code runtime ingests an agent spec from YAML with zero
compilation and runs a plan over its exported goal. `NoCodeRuntime` is the Spring Boot launcher;
`SpecRunner` does the work. Entry point:
`poc/poc-1-no-code-runtime/src/main/java/org/iromu/embabel/smith/runtime/SpecRunner.java`.

## Step by step

1. **Check the endpoint.** `NoCodeRuntime.run()` first calls
   `ModelEndpointConfig.configError()` and throws if unresolvable — the clear-configuration-error
   contract. See [[model-endpoint]].
2. **Load and validate.** `SpecRunner.run()` reads the specification with `AgentSpecReader` and validates
   it with `AgentSpecValidator`. An invalid specification throws before anything runs. See
   [[agent-spec-format]] and [[validation-codes]].
3. **Register the types.** `AgentSpecTypeMapper.allRuntimeTypes(specification)` maps the specification's
   `DynamicTypeDef`s to Embabel `DynamicType`s (plus the built-in `UserInput` /
   `BackgroundMessage`), registered via `DataDictionary.fromDomainTypes("spec-types", …)`. See
   [[no-code-ingestion]].
4. **Assemble the flat step directory.** `StepSpecAssembler` copies `goal.yml` and every
   `steps/*.yml` into a fresh temp directory so `YmlStepSpecRepository` can load the goal and its
   action chain together. The source specification is untouched.
5. **Deploy.** `StepSpecAgentScopeBuilder(...).deploy()` ingests the YAML (no compilation) and
   produces an `AgentScope`; `scope.createAgent(...)` + `platform.deploy(agent)` register the
   agent on the `AgentPlatform`.
6. **Resolve the planner.** `PlannerResolver` picks the planner with precedence:
   per-run override (e.g. `-Dbuilder.planner`) → the specification's `manifest.defaultPlanner` →
   **`GOAP`** (the deterministic default). Unknown names throw with the supported list.
7. **Run the plan.** `platform.runAgentFrom(agent, options, Map.of("userInput", new UserInput(input)))`
   plans from `UserInput` to the goal's output type and executes it. **Only the action bodies call
   the model**; planning itself is the non-model GOAP planner, so the step sequence is
   reproducible.
8. **Extract the goal output.** `process.lastResult()` is expected to be a `BackgroundMessage`;
   its `content` is returned. If it isn't, the runtime throws with the planner and process status
   (e.g. the input didn't satisfy the spec's preconditions).

## Why GOAP by default

GOAP (Goal-Oriented Action Planning) plans over typed pre/postconditions without a model, so the
sequence is deterministic and only the LLM-backed action prompts vary. This keeps the *structure*
of a run reproducible while the *content* stays model-generated — the same principle the builder
uses. See [[exported-goal-as-spec]] and [[builder-pipeline]].

## The product path: what a run result now carries

The product's flow is the same eight steps behind `modules/runtime/runtime-common`'s
`AgentSpecRunService` (see [[embabel-smith-runtime]]), and five of its properties are worth knowing before
you read a run result or a surface:

- **The result carries the declaring specification's presentation.** `RunResult`'s last component is
  `presentation` — seventh since the iteration-8 wave added `outputJson` ahead of it: the run service
  resolves the goal's specification from the ingested source and carries that
  specification's presentation declaration — read from the specification's `a2ui.yml` — `null` when no installed specification
  exports the goal or the specification declares none. That is the whole wiring from a specification's `a2ui.yml` to a
  rendered flow: the browser surface renders the flow the declaration names ([[a2ui-surface]]), pinned by
  `AgentSpecRunServiceIT.theResultCarriesTheRunsSpecsPresentationDeclaration` and its undeclared
  control.
- **The engine chooses the goal of a message that names none.** `run(...)` resolves the goal through
  `chooseGoal`: a named goal always wins, a source exporting one goal runs it, and a source exporting
  several ranks the deployed agent's own `Goal` objects against the message with Embabel's `Ranker`
  and runs the top one, logging the choice and its score. A boot without the ranker bean keeps the
  refusal — and an empty ranking is a refusal too. Every host passes its ranker through (the served
  surfaces via `core/ServedRunConfiguration`, the studio and the cli/tui/a2ui surfaces via their own
  run configurations); `AgentSpecRunServiceGoalChoiceTest` pins the three shapes.
- **A trace-write failure speaks.** `safeRecord` kept a trace-write failure from changing the run's
  result — tracing observes, never intervenes — but it used to say nothing, so a run whose record
  went missing left no evidence of why. The caught failure is now logged at **WARN with its stack
  trace** (`AgentSpecRunService`'s `safeRecord`), pinned by
  `AgentSpecRunServiceIT.aTraceWriteFailureIsLoggedRatherThanSwallowedInSilence`;
  `TraceRecorderIT.recordsAFailedRunThatExecutedAnAction` covers the failed-run shape a live run
  has when an action dies after executing — the record is written and says so.
- **A finished run is never resumed.** A continuation — a dispatched action from the A2UI surface —
  asks the engine for exactly **one fresh run** through the existing `run(...)` shape: the action's
  message and selections become the input, and the goal and planner travel under the metadata keys
  `RunBackedA2ARequestHandler` already reads. The action carries no run identity to resume with, and
  the service exposes no resume to call (`FinishedRunIsNeverResumedTest` pins the call shape against
  a mock; `ActionStartsANewRunIT` proves it against the real engine). See [[a2ui-surface]].
- **Every step is offered the runtime's skills folder.** The run service takes a skills location —
  `embabel-smith.skills-dir`, default `classpath:skills`, accepting a filesystem path, `classpath:`,
  `file://`, a git repository over http(s), or a `skills-lock.json` of pinned commits — and
  `core/RuntimeSkills` wraps it as the `runtime-skills` reference that rides every ingest: every step of
  every ingested agent is offered what the folder carries, declared or not. A location that refuses or
  carries nothing never fails a run — it reports a note and rides nothing (`RuntimeSkillsTest`).
