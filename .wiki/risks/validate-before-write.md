---
title: "Validate-before-write (D5)"
type: "risk"
status: "active"
language: "default"
source_paths:
  - "poc/poc-3-builder-agent/src/main/java/org/iromu/embabel/smith/builder/BuilderAgent.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/BuilderAgent.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/BuilderService.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/AgentSpecValidator.java"
  - "docs/architecture/modules.md"
  - "docs/architecture/builder.md"
  - "poc/poc-3-builder-agent/src/test/java/org/iromu/embabel/smith/builder/BuilderAgentTest.java"
  - "modules/builder/builder-common/src/test/java/org/iromu/embabel/smith/builder/core/BuildCoreTest.java"
updated_at: "2026-12-17"
---

# Validate-before-write (D5)

The single invariant that makes "generate with no code" safe: **the builder must never write a
draft that fails validation.** Its durable statements are `docs/architecture/modules.md` §Cross-cutting invariants
invariants (one of the five, stated as "a generated spec is never written unless the deterministic
`AgentSpecValidator` passes it") and `docs/architecture/builder.md`, with
`docs/research/03-embabel-spec-agent-builder-design.md` for the thesis. The "D5" label is the numbering from
the builder's pre-consolidation design doc; `docs/` no longer numbers the decisions, so treat it as
this page's name rather than a pointer into a design document.

## Why it is load-bearing

The NL compiler is model-driven and **can emit wrong bindings and schemas** — a dangling type
reference, a prompt that references an undeclared input, a goal that isn't exported, a step whose
prompt never names the input it declares. If the builder wrote whatever the model produced, it would
ship broken agent specs that the runtime can't ingest. The validate-before-write guard is the fence
around that risk.

## How it is enforced

In `core/BuilderAgent` (`modules/builder/builder-cli`; the frozen `poc/poc-3-builder-agent` copy carries
the same two actions):

- `validateDraft` runs `AgentSpecValidator` and returns a `ValidatedDraft(specification, valid, issues)`. An
  invalid draft is *reported*, not silently accepted.
- `writeAgentSpec` **throws** if `draft.valid()` is false ("Refusing to write an invalid draft").
  For a valid draft it writes via `AgentSpecWriter`, **re-reads** the specification from disk, and
  **re-validates** what was actually written — so a specification that was valid in memory but corrupt on
  disk is also caught.

`BuilderService.build` consults `validateDraft` before it ever reaches `writeAgentSpec`: an invalid
draft returns `BuildResult.blocked("build", …)` with the draft retained for review, and the library
target is never touched. So the throw is the second line, not the reported outcome — a build that
fails validation says so as a blocked result rather than as an exception.

So there are two gates: the draft must validate *before* it is written, and the written specification must
re-validate *after*. It is a different gate from the eval score, which comes later: the specification is already
on disk by the time `eval/RefinementLoop` rewrites the terminal action's prompt, and a candidate below
the score gate after the refinement rounds stops at the `eval` stage and publishes nothing
(`docs/architecture/builder.md` §Evaluation and refinement). See [[builder-pipeline]] and
[[validation-codes]].

The guard belongs to the pipeline, not to one route through it: `embabel-smith build --flow` has four values
(`java`, `specification`, `agentic`, `harness`), and the `harness` flow — whose validator runs inside its own
generate stage — changes the recorded gate list and not the outcome: on a failing draft it stops at the
same `build` stage as the `java` flow and publishes nothing (`FlowGateParityTest`). The skill path
carries a second instance of the same invariant in another shape: `skill/SkillBuilderService` calls
`skill/SkillFileReferences.missing(skill)` just after the security scan and blocks at stage
`references`, before publishing, when the generated `SKILL.md` names a file the published folder will
not contain. Different checker, same posture — a reader's loader validates those references as it loads
and refuses the *whole* skill on a missing one, logging it where the builder cannot see it, so the
builder refuses to publish an artifact that would not load. See [[skill-output-target]].

## What a rejected draft leaves behind

Nothing on disk says why the build stopped. The rejection happens *before* `writeAgentSpec`, so a
draft that fails `AgentSpecValidator` survives only inside the returned `BuildResult`: the CLI report
prints the specification's name, and the run leaves `report.md` and `build.log` behind with no YAML on disk and
none in the log (`docs/architecture/builder.md:584-585`). Working out *why* a draft was rejected means
re-running the build rather than reading an artifact. The retained draft in the result is the handle to
inspect; it is not a file.

## What would go wrong if it were removed

Removing the guard (a tempting shortcut to make a test pass or to "just get it to write") would let
malformed specifications reach disk. They would then fail at runtime ingest — far from where the root cause
is — or worse, partially ingest and misbehave. Two offline tests lock this in: the POC's
`BuilderAgentTest.writeAgentSpecRefusesAnInvalidDraft` asserts the throw **and** that nothing was written
(`out.toFile().list()` is empty), and `BuildCoreTest.invalidDraftWritesNothing` drives the product
`build` and asserts a result that is not built, blocked at stage `build`, with the draft retained and
neither the publish target nor the scratch area created.

## Do not

- Do not remove or bypass the `valid()` check in `writeAgentSpec`.
- Do not weaken `AgentSpecValidator` to make an invalid draft pass. If a legitimate specification is being
  rejected, fix the specification or the format contract (see [[agent-spec-format]]), not the guard.
