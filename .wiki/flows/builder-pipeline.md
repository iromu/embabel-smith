---
title: "Builder pipeline (POC 3)"
type: "flow"
status: "active"
language: "default"
source_paths:
  - "poc/poc-3-builder-agent/src/main/java/org/iromu/embabel/smith/builder/BuilderAgent.java"
  - "poc/poc-3-builder-agent/src/main/java/org/iromu/embabel/smith/builder/DraftToAgentSpec.java"
  - "poc/poc-3-builder-agent/src/main/java/org/iromu/embabel/smith/builder/BuilderApp.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/DraftQuality.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/BuilderAgent.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/eval/BuilderAgentSpecTools.java"
  - "docs/architecture/builder.md"
  - "docs/evidence/backlog.md"
  - "docs/guides/build-a-spec.md"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/BuilderService.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/DraftToAgentSpec.java"
  - "modules/builder/builder-cli/src/main/java/org/iromu/embabel/smith/builder/cli/BuildCommand.java"
  - "modules/builder/builder-common/src/test/java/org/iromu/embabel/smith/builder/core/BuildCoreTest.java"
  - "poc/poc-27-recursive-self-improvement/src/main/java/org/iromu/embabel/smith/selfimprove/process/BuilderPipelineStages.java"
updated_at: "2026-12-18"
---

# Builder pipeline (POC 3)

POC 3 is **the builder** (design D2): a code-backed `@Agent`, GOAP-planned, with a single goal —
"a validated agent spec exists on disk" (represented by `AgentSpecRef`). Its pipeline is three
code-backed actions:

```
UserInput --compileFromDescription--> CompiledDraft
        --validateDraft-------------> ValidatedDraft
        --writeAgentSpec------------> AgentSpecRef   (goal)
```

The LLM is called **only** inside `compileFromDescription`. The validate and write steps are pure
Java, so the pipeline order is deterministic (GOAP matches the typed pre/postconditions) and the
offline behaviour is testable. The emitted *prompts*, however, remain model-generated.

That is a claim about the *stage*, not about the call count. In the product builder the stage delegates to
whichever `AgentSpecGenerator` the build wires (`modules/builder/builder-common/.../core/BuilderAgent.java:65-71`),
and under `embabel-smith build --flow specification` that generator is a deployed specification whose own tool loop can spend several
calls. The measurement that used to sit here — one input spending 6 validator calls "because repeats on an
unchanged draft are not deduped" (the parity record in `docs/architecture/builder.md` §Who issues the generation call: `--flow` issues the generation call)
— is no longer true: every tool
body now answers an identical repeat from the first call, the validator's included
(`eval/BuilderAgentSpecTools.java:53`, through `ToolSurface.remembered` at `tools/ToolSurface.java:109-119`,
bounded at 128 entries and emptied by `startRun()` so a second build in one process cannot be answered from
the first build's files). What makes that safe rather than stale is stated where the memo lives —
`docs/architecture/builder.md` §Tool surface, which the class javadoc points at: the deterministic
services behind these tools are pure functions of their argument over one run. See
[[embabel-smith-builder]].

## The three steps

1. **`compileFromDescription(UserInput)`** — *endpoint-gated.* The stage, not the call: in the
   product builder it hands the description to whichever `AgentSpecGenerator` the build wired for the
   chosen technique and returns the builder's own `CompiledDraft` (specification name + `AgentSpec` + issues),
   so no Embabel-specific type crosses the seam and both techniques have one shape
   ([[embabel-smith-builder]] §The generation seam). Wrapping `DefaultNaturalLanguageCompiler.compileAgent(...)`
   and mapping its `AgentCompilationResult` (actions + goal + intermediate types + issues) through
   `DraftToAgentSpec` is what the `embabel` generator does — `core/EmbabelAgentSpecGenerator` with
   `DraftToAgentSpec`, whose `normalizeGoalOutput` repairs degenerate void/no-op/scalar goals — while
   the default `single-shot` generator asks for the whole spec in one call and never reaches the
   compiler. That mapping is also why the `embabel` technique cannot publish a multi-step specification:
   `DraftToAgentSpec` fills `types/` from `getIntermediateTypes()` alone (`core/DraftToAgentSpec.java:31`),
   and the compiler reports a type as intermediate only when no step outputs it, so a normal multi-step
   draft arrives with undeclared step outputs and the validator blocks with one `DANGLING_TYPE_REF` per
   reference. Upstream behaviour, carried as deferred in `docs/evidence/backlog.md` §Builder — generation.
   The stage also logs the draft's **goal-shape quality** (the `DraftQuality` classifier) before and
   after normalization — e.g. `raw=NO_OP_GOAL → normalized=HEALTHY` — making the "weak at source" draft
   weakness observable (doc 02 caveat #2). Throws if no `Ai` bean is present (the offline tests don't
   reach here). See [[nl-compile]] for the standalone de-risking POC.
2. **`validateDraft(CompiledDraft)`** — *pure.* Runs `AgentSpecValidator` on the draft and returns
   a `ValidatedDraft(specification, valid, issues)`. An invalid draft is **reported, not silently
   accepted**. See [[validation-codes]].
3. **`writeAgentSpec(ValidatedDraft)`** — *pure.* **Refuses to write an invalid draft** (throws
   "Refusing to write an invalid draft"). For a valid draft it writes via `AgentSpecWriter`,
   re-reads the specification from disk, and **re-validates** what was written; if the written specification fails
   re-validation it throws. Returns an `AgentSpecRef(path, name, version)`. This is the guardrail
   — see [[validate-before-write]].

## The same three actions inside the product's eight stages

The three actions above are the front of the product pipeline, not all of it. What ships is the
sequence `docs/architecture/builder.md` §Pipeline states in eight stages — generate, validate, write,
evaluate, inspect, security scan, lifecycle stamp, publish — and `BuilderService.build` holds them in
that order (`BuilderService.java:89-154`; the numbered stage comments the docs' account mirrors were
condensed away by the comment-hygiene sweep, but the sequence they named is what the method holds).
The ordering is a tested fact rather than a documentation nicety: `BuilderPipelineStages` (POC 27)
lists the same eight ids in the same order, and `BuilderPipelineStagesTest` asserts that each stage's
docs anchor — a phrase quoted from that page — is still present in it, so the page and the builder
cannot quietly disagree.
The POC's three actions are that list's first three stages; the product adds the eval/refine loop, the
second candidate and its recommendation, the score gate, the security scan, the lifecycle stamp and the
publish, with the skill `inspect` gate belonging to the skill target rather than to this path. Publish
is also the one stage a caller can waive: a null target skips it
(`BuilderService.java:141-143`), which is how the studio's `/author` page builds. The commands that run
it are in `docs/guides/build-a-spec.md`.

## Where it writes

In the POC, built specifications go to `builder.output-dir` (default `./built-specs`) under the specification's name:
`./built-specs/<name>/`. `BuilderApp.run()` deploys the agent via `AgentScopeBuilder.fromInstance`
and reports the produced `AgentSpecRef`, or "No agent spec produced" with the process status.

That property is POC-only. The product's `writeAgentSpec` writes into a scratch directory the CLI
creates per build (`Files.createTempDirectory("embabel-smith-builder-scratch-")`, deleted once the report has
printed — `cli/BuildCommand#call`), and nothing there is published: what ships goes through the publish
seam to a `file:` or `git:` source ([[spec-sources]]). `git grep -n "new BuilderAgent(" modules/` returns
the CLI, the studio's `StudioConfiguration` and the tests, each passing a scratch path; no prod source
reads `builder.output-dir`.

## The two invariants

- **Deterministic structure, model-generated content** (D2). Code-backed actions preserve the
  typed contract between steps; the alternative (LLM-backed actions) would make the pipeline order
  model-dependent — the non-determinism the builder explicitly avoids.
- **Validate-before-write** (D5). `writeAgentSpec` runs only after `validateDraft` passes. This is
  the guard that makes "generate with no code" safe. See [[validate-before-write]].

The offline tests (`BuilderAgentTest`) exercise steps 2 and 3 directly against a hand-built agent
instance (with `ai == null`), confirming a consistent specification validates, a dangling type reference is
rejected, a valid draft writes and re-validates, and an invalid draft is refused with nothing
written. That test lives in the POC module; the product's equivalent is `core/BuildCoreTest`, whose
cases are that a coherent description builds and publishes, an invalid draft writes nothing, an
ambiguous description returns the generator's issues rather than a specification, and a build dispatches to the
generator of its technique — the seam the first step above runs through.
