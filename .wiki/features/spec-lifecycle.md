---
title: "Spec lifecycle and drift detection (POC 18)"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "poc/poc-18-agent-spec-lifecycle/src/main/java/org/iromu/embabel/smith/lifecycle/LifecycleManager.java"
  - "poc/poc-18-agent-spec-lifecycle/src/main/java/org/iromu/embabel/smith/lifecycle/DriftDetector.java"
  - "poc/poc-18-agent-spec-lifecycle/src/main/java/org/iromu/embabel/smith/lifecycle/SpecContentHash.java"
  - "poc/poc-18-agent-spec-lifecycle/src/main/java/org/iromu/embabel/smith/lifecycle/LifecycleState.java"
  - "poc/poc-18-agent-spec-lifecycle/src/main/java/org/iromu/embabel/smith/lifecycle/LiveEvalRunner.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/lifecycle/LifecycleStamper.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/improve/LifecycleTransitions.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/LifecycleSidecar.java"
updated_at: "2026-12-30"
---

# Spec lifecycle and drift detection (POC 18)

POC 18 closes doc 03 §1's "Spec decay / lifecycle" gap (claim C17): a spec's **contract is its
eval pass-rate**, and *drift* is the divergence of its content or score from the recorded baseline.
The POC builds a SpecOps-style **proactive re-eval** that detects drift, re-scores, and moves the
spec through a lifecycle state machine.

## The lifecycle states

`LifecycleState` — `INCUBATING → ACTIVE → DEGRADED → RETIRED`:

- **INCUBATING** — a new spec with no recorded baseline.
- **ACTIVE** — baseline recorded, content and score stable.
- **DEGRADED** — drift detected (content changed or score dropped); re-evaluate before trusting.
- **RETIRED** — terminal; the spec's contract is broken (score collapsed).

## The two drift signals

**`SpecContentHash`** — a SHA-256 over the specification's prompt text, declared types, and tool groups.
Any prompt edit, type rename, or tool-group change produces a different hash → **content drift**.

**`DriftDetector`** — compares the current content hash and pass-rate against the recorded
baseline. Two independent signals:

- **Content drift** — the hash diverged (the spec's declared behaviour changed).
- **Score drift** — the pass-rate dropped below the baseline (the spec's actual behaviour
  degraded).

## The state machine (`LifecycleManager`)

`LifecycleManager.evaluate(spec, currentHash, currentScore)` produces a `DriftReport` with the
before/after state and a verdict:

- Clean baseline (first eval) → `INCUBATING → ACTIVE`.
- Content hash changed, score unchanged → `ACTIVE → DEGRADED` ("content changed; re-evaluate").
- Score dropped below threshold → `ACTIVE → DEGRADED` ("score dropped; re-evaluate").
- Score collapsed (pass-rate 0.0) → `ACTIVE → RETIRED` ("score collapsed; contract violated").
- `RETIRED` is terminal — no further transitions.

## Live re-eval (`LiveEvalRunner`)

The endpoint-gated half: deploys the spec as a throwaway agent, runs a set of eval tasks against
it, and measures the live pass-rate. Only specs whose actions use the built-in `UserInput` /
`BackgroundMessage` types are supported (the runner registers exactly those).

## What it proves

The deterministic walkthrough (no model) exercises the full lifecycle: healthy **100%** →
reworded (content drift) → regressed **0%** → `RETIRED`. The live re-eval confirms the same on a
real model. Seventeen offline tests pin the hash, both drift signals, and every state transition.
The lifecycle is **applied in the POC 15 builder UI**: the retrieval pane drops retired specs and
de-ranks degraded ones, and the curate re-eval endpoint moves a spec through the lifecycle.

In `modules/` the same states are carried in a `lifecycle.yml` sidecar and are **binding, not advisory**.
The builder's `lifecycle/LifecycleStamper` always stamps a freshly published specification `incubating` with its
baseline pass-rate; the improvement loop's `improve/LifecycleTransitions` moves a re-evaluated specification
(degraded → retired, a healthy re-eval back to active), and a retired specification is only ever republished by an
explicit rebuild. The runtime then enforces it: a retired specification is not ingested, and a goal exported only
by one fails with a lifecycle block whose message prefix distinguishes it from a spec defect. **Resume
honours the gate too** — `RuntimeCore.resume` re-reads the specification's current lifecycle state, so a run
parked before its specification was retired is refused rather than delivered from the pre-retirement ingest
record: retiring a specification revokes its parked runs (`ebfd278c`)
([[embabel-smith-runtime]]).

See [[retrieval-shadowing]] and [[what-the-pocs-prove]].
