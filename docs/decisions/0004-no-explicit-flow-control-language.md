# 4. Agent specifications have no explicit flow-control language

## Status

Accepted.

## Context

A step-based format invites flow-control keys: loops, branches, iteration bounds, score thresholds,
fan-out. Every such key is format surface the validator must understand, a semantics the runtime
must implement, and a second source of ordering that competes with the planner
([ADR 0003](0003-embabel-goap-handles-planning.md)). [`engineering_principles.md`](../architecture/engineering_principles.md)
§12 lists "introducing unnecessary orchestration languages when declarative composition and planning
are sufficient" as an anti-pattern, and §2 prefers declarative specifications over imperative
orchestration. The converting corpus in `examples/embabel/` exercised every candidate construct on
real code and showed each either has no form or would duplicate the planner
([`spec-format.md`](../reference/spec-format.md) §What the format cannot express).

## Decision

The format has **no flow-control construct**. A step is one prompt turning its declared input types
into one output type; ordering comes from the planner over the declared types, and the only ordering
the format records itself is a multi-agent specification's `agents.yml`, whose `agents` list names member specs
in run order — chosen for the multi-agent case, where the sequence is a file a reviewer can read,
not a planner preference ([`spec-format.md`](../reference/spec-format.md) §Process specs).

- Unknown keys refuse the spec (`UNKNOWN_STEP_KEY`), so a construct outside the shape is recorded
  outside the spec — in the example's blueprint — rather than papered over with a new key.
- A step runs a second time only because the platform re-planned and the step's own `canRerun`
  permits it; no spec declaration asks for repetition
  ([`runtime.md`](../architecture/runtime.md) §Re-planning).

## Consequences

- **Order is not enforced inside a spec.** A chain advances through named types; where the sequence
  itself is the requirement — a recorded sequence, a gate that must not be skipped, a hand-off a
  reviewer reads off a file — the answer is an authored multi-agent specification, not a new key
  ([`choosing-flow-vs-skills.md`](../concepts/choosing-flow-vs-skills.md) §Where it stops).
- Fan-out, iteration bounds and score thresholds have no form; convergence belongs to the prompt,
  and a run that fails to converge is a prompt failure, not a format gap.
- The loss is visible: each converted example carries a blueprint listing what the format could not
  express, so the boundary of the decision is documented per construct instead of implicit.
- Planning stays source-wide and planner-owned: the format contributes no scheduling of its own,
  which keeps the planner the single ordering authority
  ([ADR 0003](0003-embabel-goap-handles-planning.md)).

## Sources

[`spec-format.md`](../reference/spec-format.md) §What the format cannot express, §Process specs;
[`choosing-flow-vs-skills.md`](../concepts/choosing-flow-vs-skills.md);
[`runtime.md`](../architecture/runtime.md) §Re-planning;
[`engineering_principles.md`](../architecture/engineering_principles.md) §2, §12.
