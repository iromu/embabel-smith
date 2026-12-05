---
title: "The upstream example corpus"
type: "reference"
status: "active"
language: "default"
source_paths:
  - examples/embabel-examples/README.md
  - examples/embabel-examples/AUTHORING.md
  - examples/embabel-examples/check-specs.sh
  - examples/embabel-examples/CheckSpecs.java
  - docs/architecture/spec-format.md
  - agent-specs/explainer
  - examples/blueprints
updated_at: "2026-12-04"
---
# The upstream example corpus

Fourteen worked examples of the same question the builder answers: given a real agent written in
Kotlin or Java, what does it look like written as a [[agent-spec-format]] pack instead?

`examples/embabel-examples/` holds one folder per example from
[embabel-agent-examples](https://github.com/embabel/embabel-agent-examples). Each folder carries a
`BLUEPRINT.md` — the document a generation run would be handed — and one pack per distinct agent,
so 14 folders hold 15 packs: `handoff/` declares two agents that collaborate, and where an example
ships a Java and a Kotlin version of the same agent they collapse into one pack rather than two.

The corpus is worth reading because of what it *fails* to express. It is the only place in the repo
with a large, varied set of real agents put through the format, so it turns "the format is complete"
into a measured claim: 15 packs are structurally valid, and 3 of them cannot be planned.

## The two columns that matter

The tracking table in `examples/embabel-examples/README.md` separates **validates** from **plans**,
and they are different questions.

- **validates** — `AgentSpecValidator` accepts the pack: keys it knows, types that resolve, prompts
  that reference declared properties.
- **plans** — the GOAP planner can actually build a path from `UserInput` to the goal's output type.

All 15 pass the first check. Three fail the second: `bank-support`, `horoscope/star-news-finder` and
`wikipedia`. A pack can therefore be well-formed, load without complaint, and still be dead on
arrival — which is why the columns are separate rather than one green tick.

## Why those three have no plan

Not three bugs — one cause. The emitted goal exports locally from `UserInput`, so a pack whose first
step needs a domain-typed or service-produced value has no entry point to reach it. The planner is
honest about it: there is no chain, so there is no plan.

- `bank-support` — nothing produces `SupportInput` or `Customer`.
- `star-news-finder` — nothing produces `Horoscope` or `RelevantNewsStories`; the horoscope comes
  from an HTTP call in the original.
- `wikipedia` — nothing produces `ResearchSubject` or `FocusAreas`.

The temptation this documents is the wrong fix: adding a step that "produces" the missing type by
asserting it. That would make the planner happy by inventing an API response or a DNS lookup. The
corpus records the gap instead. `docs/architecture/spec-format.md` carries the fuller
expressiveness-ceiling list, including the constructs with no YAML key at all — subagents,
`@Condition`, planner choice, `WaitFor` forms, aggregation, remote exports, per-step model options.

## Re-verifying it

`./examples/embabel-examples/check-specs.sh .` runs the project's own validator over every pack and
adds a forward-reachability fixpoint from `UserInput`, per pack and per folder where a folder holds
more than one pack. It reports `15 pack(s) checked, 0 invalid, 3 with no plan from UserInput`. The
source-wide pass matters for `handoff/`: two packs that are each unplannable alone plan both goals
when read together, which is the same rule an agents-pack follows.

`AUTHORING.md` is the contract the packs were written against — pack layout, allowed keys, and what
counts as "not expressible" — so a pack added later is written the same way rather than guessed at.

## Related

- [[agent-spec-format]] — the on-disk format these packs use.
- [[exported-goal-as-spec]] — why an exported goal is the spec, and where that entry point stops.
- [[spec-composition]] — the multi-pack case where connectivity is checked across members.
- [[validation-codes]] — the codes a failing pack reports.
- [[generation-approaches]] — the blueprints here are inputs to generation, which this page measures.
