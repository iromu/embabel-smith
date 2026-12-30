---
title: "Two-candidate build (single-agent spec vs multi-agent specification)"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/BuilderService.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/BuildResult.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/Candidate.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/CandidateShape.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/CandidateRecommender.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/Recommendation.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/SingleShotMultiAgentSpecGenerator.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/MultiAgentSpecRepair.java"
  - "modules/builder/builder-cli/src/main/java/org/iromu/embabel/smith/builder/cli/BuildCommand.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/MultiAgentSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/MultiAgentSpecValidator.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/MultiAgentSpecValidationResult.java"
  - "docs/architecture/builder.md"
  - "docs/guides/build-a-spec.md"
updated_at: "2026-12-30"
---

# Two-candidate build (single-agent spec vs multi-agent specification)

One description, two shapes. `BuilderService.build` compiles the same text twice — once into a
single-agent specification, once into an `MultiAgentSpec` (a named, ordered list of `AgentSpec`s) — scores both
against the same eval tasks, and publishes the winner. Decomposing is the better answer only when it
is both sound *and* measurably better, so the default is always the candidate the single-spec
validator already vouched for. See [[embabel-smith-builder]] for the pipeline this sits inside.

Nothing selects the multi-agent shape. `core/BuildTarget` declares `AGENT_SPEC` and `SKILL` and nothing
else, so `--target process` is a usage error; and `BuilderService.build` generates the second candidate
on every `agent-spec` build whatever the caller asked for (`BuilderService.java:106`). That is a
second set of model calls per build, and it is not surfaced in `--help`: the multi-agent specification is a candidate
the recommendation may pick, never a target, which is why `docs/architecture/builder.md` files it under
*Multi-agent specification output — not a target* rather than beside the two targets.

## The recommendation rule

`CandidateRecommender.recommend` picks the multi-agent specification **only** when it is non-null, `valid()`, and
both scores exist with `process.score() > single.score()`. Strictly greater: a tie recommends the
single agent, as does an invalid specification or a missing candidate.

The word `process` in that signature is the method's **own parameter name**
(`core/CandidateRecommender.java:13`) and nothing user-facing prints it — the rename to *multi-agent specification*
did not miss it. What a reader sees comes from elsewhere: `CandidateShape.MULTI_AGENT` carries the
label `"multi-agent-spec"` (`core/CandidateShape.java:14`), `Recommendation`'s fields are `multiAgentSpec` and
`multiAgentSpecNote` (`core/Recommendation.java:8`), and the failure note reads "the multi-agent specification
'<name>' did not validate" (`core/CandidateRecommender.java:28`). `Recommendation` keeps all three
candidates (chosen, single, multiAgentSpec) plus the note, because the rejected candidate is the evidence
that the choice was made rather than assumed.

## Generation, validation, repair

`SingleShotMultiAgentSpecGenerator` asks the model for the decomposition and **throws when it returns
fewer than two agents** — one specification is the other candidate, not a second shape of this one. The throw
lands in the `build`'s "candidate failed to generate" note; the build continues. `embabel-smith build --flow specification`
does not change the pair: the flow branches only in `cli/BuildCommand.generators()`, while `newService`
wires `SingleShotMultiAgentSpecGenerator` unconditionally (`cli/BuildCommand.java#newService`), so under
`specification` the multi-agent specification candidate is still generated Java-side and still spends Java-issued model calls
([[embabel-smith-builder]]).

`MultiAgentSpecValidator` (`spec-format`) is the check a single-spec validator cannot make, because it is
about hand-offs rather than any one agent: exported goal present, goal produced by the agent's own
steps, connected from `UserInput` to the final goal, every step input fed by some agent, goal names
unique across agents, and no cycle. Type names match by **short name**, so
`com.embabel.agent.domain.io.UserInput` and `UserInput` are the same hand-off. `BuilderService` then
adds one rule of its own: every member agent spec of the specification must also pass `AgentSpecValidator`, or
the runtime would refuse to ingest what the build just published.

A detected cycle gets one bounded repair — `MultiAgentSpecRepair` reorders the agents topologically over the
data-flow graph, up to `MAX_ATTEMPTS = 3`, then re-validates. A reorder cannot fix data flow that is
itself circular; that case **blocks the multi-agent specification candidate only**
(`docs/architecture/builder.md` §Multi-agent specification output — not a target records the ruling): the candidate is neither stored nor
published, the report names the cycle, and the build ships the single-agent spec.

## Gate, storage, publication

The score gate applies to the **recommended** candidate, not to each — what must not ship below the
gate is what the build ships. Both candidates are then stored (`BuilderAgent.writeMultiAgentSpec` refuses
an invalid specification, so only valid ones reach disk); only the recommended one is published, as an
`MultiAgentSpecPublishable` — `agents.yml` plus one specification directory each, so a source pointed at the
directory ingests the multi-agent world the runtime composes ([[spec-sources]]).

The report carries the decision: `candidate:` is the recommendation's `reason()` (scores plus the
note, if any), and `candidates:` lists both scores as `candidates:  single X, multi-agent specification Y`
(`BuildResult.java:67-74`), with `not scored` (`:128`) for a candidate that never got a model call.

## Known residual

`MultiAgentSpecValidationResult` reports `sharedTypes` (types used by more than one agent — the glue that
makes it a multi-agent specification rather than a pile of specifications) but **nothing fails on it**. Two agents that share
no type still validate: the two-or-more-agents rule is enforced only on the count, by
`SingleShotMultiAgentSpecGenerator` throwing below two, not on the sharing.
