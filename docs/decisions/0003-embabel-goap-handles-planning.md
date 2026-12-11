# 3. Embabel GOAP handles planning

## Status

Accepted.

## Context

A spec source holds many packs, each exporting a goal and declaring steps with typed inputs,
outputs, costs and descriptions. Something must choose which steps produce a run — and the choice
must work across packs, because the planner chains an action from one pack into another through a
shared intermediate type. The alternatives were a host-written orchestration layer or an LLM as the
planner; the first duplicates what the platform ships, and the second makes plan structure
nondeterministic and charged per run. Research verified the platform's planners against the 1.5.4
source before committing
([`research/01`](../research/01-embabel-agent-builder-research.md): GOAP is the default, a
deterministic goal-oriented A* over pre/postconditions).

## Decision

Planning is a **non-LLM platform responsibility**, delegated to Embabel's planner family. The spec
format carries no planner logic: steps declare typed pre/postconditions, `description` text the
planner reads, and `cost`/`value` that steer A* and utility planning respectively
([`spec-format.md`](../reference/spec-format.md)). The runtime runs the platform's planner over
every ingested pack as one pool; `GOAP` is the default, selectable per run, and `SUPERVISOR` routes
to the GOAP algorithm and behaves like it ([`runtime.md`](../architecture/runtime.md) §Planner
selection).

## Consequences

- **Plan structure is deterministic.** The same pack and goal produce the same step sequence every
  time; only the action bodies vary, because those are model calls.
- The planner is a run-time choice, not a run-time cost: the utility family plans with a one-step
  horizon and fails at **zero model cost**, naming the type it could not produce.
- A planner changes what a run *does*, not what it *may reach*: reach is the same under all four
  `PlannerType` values; the trust tier is the reach boundary, whatever plans.
- The builder does not plan at run time either: its pipeline order is deterministic by construction
  (`BuilderAgent`'s actions invoke in a fixed sequence), so GOAP planning appears on the execution
  side only ([`builder.md`](../architecture/builder.md) §Pipeline).
- A pack's `defaultPlanner` names a planner but cannot change the algorithm's family:
  `DefaultPlannerFactory` maps `SUPERVISOR` to `AStarGoapPlanner`, and `UTILITY` needs goals a pack's
  callable surface always has — so naming one changes nothing structural
  ([`spec-format.md`](../reference/spec-format.md) §What the format cannot express).
- Re-planning arrives from the platform's machinery (`ReplanRequestedEvent` and friends), not from
  any declaration in `agent-specs/` — the runtime only listens and records
  ([`runtime.md`](../architecture/runtime.md) §Re-planning).

## Sources

[`research/01`](../research/01-embabel-agent-builder-research.md) (planner table, verified against
1.5.4 source); [`research/03`](../research/03-embabel-spec-agent-builder-design.md) (GOAP planning
over ingested specs); [`runtime.md`](../architecture/runtime.md) §Planner selection, §Re-planning;
[`spec-format.md`](../reference/spec-format.md) §`steps/<name>.yml`, §What the format cannot express.
