---
title: "Eval and scoring (POC 5)"
type: "flow"
status: "active"
language: "default"
source_paths:
  - "poc/poc-5-eval/src/main/java/org/iromu/embabel/smith/eval/GoalSpecEvaluator.java"
  - "poc/poc-5-eval/src/main/java/org/iromu/embabel/smith/eval/SpecEvalScorer.java"
  - "poc/poc-5-eval/src/main/java/org/iromu/embabel/smith/eval/AgentInvocationSpecInvoker.java"
  - "poc/poc-5-eval/src/main/java/org/iromu/embabel/smith/eval/PromptRewriteLoop.java"
  - "poc/poc-5-eval/src/main/resources/prompts/rewrite_failing_prompt.jinja"
  - "poc/poc-5-eval/src/test/java/org/iromu/embabel/smith/eval/ScoreStabilityTest.java"
updated_at: "2026-12-21"
---

# Eval and scoring (POC 5)

POC 5 adapts `embabel-agent-eval` (which is conversational/chatbot-oriented) to score a
**goal-type** spec — a spec invoked as a single typed goal run, not a chat session (design D6:
the eval is *adapted, not assumed*).

## The invocation seam

The key decoupling is the `SpecInvoker` functional interface: "run the goal-type spec on an
input and return the goal output's content."

- **Production (endpoint-gated):** `AgentInvocationSpecInvoker` runs the spec via Embabel's
  `AgentInvocation` (the non-chat path) and returns the `BackgroundMessage` content.
- **Offline:** tests inject a fake invoker, so the full evaluate → score → composite flow is
  verifiable without a live model.

`EvalApp` deploys the target spec reusing POC 1's `StepSpecAssembler` and `AgentSpecTypeMapper`
(hence `poc-5-eval` depends on `poc-1-no-code-runtime`), then invokes it. See [[architecture]] and
[[runtime-run]].

## Scoring

- **`SpecEvalTask`** — one task: a user `input`, human-readable `acceptanceCriteria`, and an
  `acceptance` `Predicate<String>` checked against the goal output. `EvalApp` ships two sample
  tasks (coffee machine, black hole), each passing if the output contains the expected keyword.
- **`SpecEvalScorer.scoreOne`** — `1.0` when the goal output is present and satisfies the
  acceptance check, `0.0` otherwise.
- **`SpecEvalScorer.composite`** — the composite is the **mean** of the per-task assertion
  scores, with a failure count. The conversational-only dimensions (subjective tone, response
  times) are zeroed because they don't apply to a single-shot goal run. The result is expressed in
  the eval module's own `Score`/`FullScores` types so it is comparable to the conversational eval.
- **`GoalSpecEvaluator.evaluate`** — maps each task through the scorer and returns the composite.

## Stability measurement

`EvalApp` runs the same spec + tasks `BUILDER_EVAL_RUNS` times (default 5) and reports the
per-run composite scores' mean/min/max/range/stdev plus a stable/noisy verdict, via
**`ScoreStability`** (pure, offline). That closes a caveat the POC work carried: eval scores are
only as stable as the harness, and the harness had not been measured. It is measured now — the
non-LLM scoring is deterministic, so the score is only as noisy as the LLM's outputs, and for the
explainer spec the range is 0 across runs, a **stable, repeatable signal**. The verdict itself is
covered offline by `ScoreStabilityTest`: identical scores are stable, a `1.0 / 0.0 / 1.0` spread is
not, and a 0.2 range still is. See [[what-the-pocs-prove]].

## The rewrite loop (stretch)

`PromptRewriteLoop` is the eval→rewrite half (task 6.2, marked stretch in the tasks file):

- **`rewritePrompt`** — *endpoint-gated.* Asks the LLM to revise the prompt so it handles a
  failing case better; since 2026-12-19 the instruction renders from
  `src/main/resources/prompts/rewrite_failing_prompt.jinja` through `poc-support`'s copy of
  `PromptTemplates` — a verbatim extraction, so the loop behaves as it did before the move.
- **`applyRevisedPrompt`** — *pure.* Splices the revised prompt into the named step, rebuilds the
  `AgentSpec`, and **re-runs the group-1 validation**. Nothing is written; the caller decides what
  to do with the result. The re-validation half is what is verified offline.

## What is primary

The **score** is the primary deliverable; the rewrite loop is demoted to a stretch goal if it
proves too costly (see the rationale in
`docs/research/03-embabel-spec-agent-builder-design.md`). Offline tests: `GoalSpecEvaluatorTest`,
`SpecEvalScorerTest`, `PromptRewriteLoopTest`, `ScoreStabilityTest`.
