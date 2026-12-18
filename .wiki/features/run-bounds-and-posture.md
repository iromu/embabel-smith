---
title: "Run bounds and posture"
type: "feature"
status: "active"
language: "default"
source_paths:
  - modules/runtime/runtime-common/src/main/resources/application.yml
  - modules/runtime/runtime-a2a/src/main/resources/application.yml
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RunBounds.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RePlanEvents.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ServedRunConfiguration.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails
updated_at: "2026-12-18"
---
# Run bounds and posture

A served run states its limits before it starts, and those limits are the ones that actually end
it. The distinction matters because on the platform version this ships against, a declared budget is
not automatically an enforced one.

Every run prints a posture block to **stderr** prefixed `[embabel-smith]` before executing: the guardrails
in force, the bounds, the planner choice. `RunOutcome` carries `plannerChoice` and `RunResult`
carries a `notes` component, so the same facts are machine-readable and not only printed.

## The budget that would not have stopped anything

`application.yml` declares three numbers under `embabel-smith.runs.budget` — `cost: 2.0`,
`actions: 50`, `tokens: 1000000`. Handing the platform a `Budget` object does not, by
itself, make anything stop: on 1.5.5 nothing reads a `Budget` to decide whether a run continues.

So the runtime enforces them itself. `RunBounds.java:56` builds an
`EarlyTerminationPolicy.firstOf(maxActions, maxTokens, hardBudgetLimit)` and attaches it, and when a
bound fires the one that tripped is appended to the failure message by `RuntimeCore.boundClause`. An
untouched boot resolves to `Budget.DEFAULT` by identity and installs no policy at all — which is the
right default, but means "budgets are configured" and "budgets are enforced" are different claims a
reader should not conflate. `LiveRunEndedByABoundIT` pins the live case.

## The knob that looks live and is not

The tool loop declares two bounds: `max-iterations: 20` and
`tool-not-found.max-retries: 3`. They are not equally real. The retries figure becomes the
correction policy the platform's tool-loop factory holds. `max-iterations` is a field of the same
bean that nothing on the 1.5.5 classpath reads — the ceiling a step actually dies on comes from
`LlmInteraction`, which a plain host cannot set. Both are written down precisely so nobody moves
`max-iterations` believing it will change a run. If a run loops on missing tools, the number to
change is the retries one.

## Guardrails are three lines

`user-input` names `PromptInjectionGuardRail`, `assistant-message` is deliberately empty,
and `fail-on-error: true`. Guardrails are component-scanned, so deleting those three
lines installs no guardrail — the app still boots and the runs still succeed. That makes this the
quietest thing on the page to break.

Two more facts round out the posture: `RePlanEvents` is an `AgenticEventListener` the surface's launcher
imports, so re-plan and LLM-retry events are captured rather than lost; and shutdown is graceful
(`server.shutdown: graceful` with `spring.lifecycle.timeout-per-shutdown-phase: 30s` — keys the served
surface's own `application.yml` carries), so a run in flight gets a bounded window instead of a
mid-call cutoff — pinned by `GracefulShutdownOfServedRunsIT`.

What supplies all of this to a served run is `ServedRunConfiguration`, imported by the surface's
launcher rather than component-scanned; it hands the run service the script engine, the budget, the
guardrail posture and the `Ranker` the boot provides when it has one — the engine's choice of goal
for a message that names none ([[runtime-run]]). One consequence worth remembering: its store bean
outranks the A2A wiring's, and `embabel-smith.trace-dir` is the only trace key left — the
surface-specific one is gone.

## Related

- [[embabel-smith-runtime]] — the engine these runs execute on.
- [[a2a-endpoint]] — how a run is requested.
- [[model-endpoint]] — what a run costs and how the endpoint is chosen.
- [[build-tooling]] — where the live bounds are exercised.
