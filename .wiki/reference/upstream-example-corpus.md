---
title: "The upstream example corpus"
type: "reference"
status: "active"
language: "default"
source_paths:
  - examples/embabel/README.md
  - examples/embabel/embabel-examples/README.md
  - examples/embabel/embabel-examples/AUTHORING.md
  - examples/embabel/embabel-examples/check-specs.sh
  - examples/embabel/embabel-examples/CheckSpecs.java
  - examples/embabel/decker/BLUEPRINT.md
  - examples/embabel/decker/decker/goal.yml
  - examples/embabel/prepper/BLUEPRINT.md
  - docs/architecture/spec-format.md
  - agent-specs/explainer
  - examples/blueprints
updated_at: "2026-12-09"
---
# The upstream example corpus

Fourteen worked examples of the same question the builder answers: given a real agent written in
Kotlin or Java, what does it look like written as a [[agent-spec-format]] pack instead?

`examples/embabel/embabel-examples/` holds one folder per example from
[embabel-agent-examples](https://github.com/embabel/embabel-agent-examples). Each folder carries a
`BLUEPRINT.md` — the document a generation run would be handed — and one pack per distinct agent,
so 14 folders hold 15 packs: `handoff/` declares two agents that collaborate, and where an example
ships a Java and a Kotlin version of the same agent they collapse into one pack rather than two.

The corpus is worth reading because of what it *fails* to express. It is the only place in the repo
with a large, varied set of real agents put through the format, so it turns "the format is complete"
into a measured claim: 15 packs are structurally valid, and 3 of them cannot be planned.

## The two columns that matter

The tracking table in `examples/embabel/embabel-examples/README.md` separates **validates** from
**plans**, and they are different questions.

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

`./examples/embabel/embabel-examples/check-specs.sh .` runs the project's own validator over every
pack and adds a forward-reachability fixpoint from `UserInput`, per pack and per folder where a
folder holds more than one pack. It reports `15 pack(s) checked, 0 invalid, 3 with no plan from
UserInput`. The
source-wide pass matters for `handoff/`: two packs that are each unplannable alone plan both goals
when read together, which is the same rule an agents-pack follows.

`AUTHORING.md` is the contract the packs were written against — pack layout, allowed keys, and what
counts as "not expressible" — so a pack added later is written the same way rather than guessed at.

## The folders beside it

This corpus is the upstream half of one tree: `examples/embabel/` is the one tree for Embabel example
repositories, and its README frames it as one folder per agent example from an Embabel organisation
repository, converted under the same authoring contract. Two folders sit outside the upstream corpus:

- **`prepper/`** — `embabel/prepper` at `a2f9dd8`, the Meeting Prep Agent. Five steps from `UserInput`
  to `briefingProduced` → `Briefing`, with three script skills (`web-search`, `wikipedia`,
  `linkedin`) in place of the upstream MCP gateway tools. Script skills execute only where a script
  engine is selected: `embabel-smith.tools.scripts.engine=process` runs them as a spawned `node`; the default
  `none` offers no script tool. See [[skill-script-javascript]].
- **`decker/`** — `embabel/decker` at `71ad073`, the Presentation Maker Agent (joined the tree in
  commit `cadb545`, 2026-12-08). Five prompted steps chain `UserInput` → `PresentationRequest` →
  `ResearchTopics` → `ResearchResult` → `SlideDeck` → an amended `SlideDeck`, and the exported goal
  `presentationProduced` ends there — upstream's two deterministic stages, the GraphViz `dot -Tsvg`
  diagram expansion and the Marp CLI conversion to HTML (which carries the sole `@AchievesGoal` and
  its `FileArtifact`), have no prompt to stand on, so the goal stops at the deck rather than the
  artifact. `decker/BLUEPRINT.md` records the rest of what the conversion loses: the `coStar` persona,
  the RAG reference, the per-role models, and both upstream `parallelMap` fan-outs — per-topic
  research and per-slide illustration — which became single plural calls, the latter unconditionally
  (`autoIllustrate` is inert in the pack). Four of the five steps carry `toolGroups: [web]`, where
  the source's roles did, and the checker reports the pack valid with a plan from `UserInput` to
  `SlideDeck`.

Two tree-level rules the README states and a run needs. A `folder:` source names the folder that
*contains* the packs, so a sibling pack is `--source folder:examples/embabel/prepper` — pointing at
`prepper/prepper` itself resolves zero packs (the grammar is on [[spec-sources]]). And the checker
takes any tree: `./examples/embabel/embabel-examples/check-specs.sh examples/embabel` reports the
whole tree at **17 packs, 0 invalid**, where the same checker over `embabel-examples/` alone reports
the 15 above.

## Related

- [[agent-spec-format]] — the on-disk format these packs use.
- [[exported-goal-as-spec]] — why an exported goal is the spec, and where that entry point stops.
- [[spec-composition]] — the multi-pack case where connectivity is checked across members.
- [[validation-codes]] — the codes a failing pack reports.
- [[generation-approaches]] — the blueprints here are inputs to generation, which this page measures.
- [[spec-sources]] — the `folder:` grammar that makes the sibling folders runnable as sources.
