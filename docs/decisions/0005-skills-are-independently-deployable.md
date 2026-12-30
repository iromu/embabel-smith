# 5. Skills are independently deployable

## Status

Accepted.

## Context

The alternative is baking each capability into a spec's prompt or steps: every new capability then
means a spec authored, validated and rebuilt, and the spec's definition carries knowledge it only
needs for one kind of task. The research survey is explicit that the advanced stance is the
opposite — run one general-purpose agent and give it capabilities by **loading skills on demand**,
skills being portable, versionable files an agent discovers at run time
([`research/02`](../research/02-skill-research.md) §1, §3-level progressive disclosure).

## Decision

A skill is a **folder** — `SKILL.md` plus its `scripts/` and `references/` — that lives beside the
specs in a source and is loaded by name at run time. A spec does not embed a skill; a step's
`references:` entry attaches the *container* that answers the declared name, and that container sees
every skill beside it. Generalisation needs no edit to the spec: `agent-specs/skill-first-agent/`
carried out a task through a skill it was never written for, its step files byte-identical to the
shipped ones ([`choosing-flow-vs-skills.md`](../concepts/choosing-flow-vs-skills.md) §Where the
skill route holds; [`runtime.md`](../architecture/runtime.md) §References and skills).

Resolution rules that make the folder the deployment unit:

- one `Skills` container per definition — the definition's own `skills/` plus the `skills/` of its
  immediate parent (`shared-skills`); ancestors higher up are never consulted;
- **own shadows shared**, and the run names the folder that answered;
- the spec validator refuses a step whose declared reference resolves nowhere, so a dangling name is
  dropped at the source, never at run time;
- a reference never changes the plan — it alters what a selected step's model call can reach, not
  which steps the planner selects ([ADR 0003](0003-embabel-goap-handles-planning.md)).

## Consequences

- Adding a capability is a folder added to the source, with no rebuild and no revalidation of the
  specs that may use it: a running source can hold a capability it did not have a minute ago.
- The cost is that **planning sees the whole source**: a broad source can route an unrelated spec's
  step into a run asked for something else. Run one spec when that is the run you mean.
- Scripts travel with the folder and must run under two hosts — the builder's embedded GraalJS and a
  reader's `node` — so a skill script is written against a portability subset, feature-detecting
  above it ([`skill-scripts.md`](../concepts/skill-scripts.md)).
- The skill route is the default only while the capability is knowledge plus a script and the task
  set is open; where the order itself is the requirement, the answer is an authored multi-agent specification
  ([ADR 0004](0004-no-explicit-flow-control-language.md)).

## Sources

[`research/02`](../research/02-skill-research.md) §1–§2;
[`runtime.md`](../architecture/runtime.md) §References and skills, §Scripts;
[`choosing-flow-vs-skills.md`](../concepts/choosing-flow-vs-skills.md);
[`skill-scripts.md`](../concepts/skill-scripts.md);
[`spec-format.md`](../reference/spec-format.md) §References.
