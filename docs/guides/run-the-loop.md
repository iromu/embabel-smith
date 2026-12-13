# Run the loop

Run a trace-driven improvement pass over a source, and decide what happens to what it finds.

Mechanism: [`../architecture/self-improvement-loop.md`](../architecture/self-improvement-loop.md) —
detect, refine, gate, publish; the preconditions before a spend; what is advisory.

## Prerequisites

- The studio running — [`operate-the-studio.md`](operate-the-studio.md).
- Traces to read. The loop consumes the runtime's JSONL trace store
  (`~/.embabel-smith/traces/runs.jsonl`, or `EMBABEL_SMITH_STUDIO_TRACE_DIR`), so run goals first.
- A model endpoint. Refine and re-eval are model calls.
- A destination to publish to: `embabel-smith.studio.improve-source` (`EMBABEL_SMITH_STUDIO_IMPROVE_SOURCE`), a
  `folder:` or `git:` source. Unset, the loop reads the builder's own packs in the checkout and refuses
  to publish into it.

```bash
export EMBABEL_SMITH_STUDIO_IMPROVE_SOURCE=folder:/path/to/packs
```

## Run one iteration

The interval schedule is off by default; nothing runs until you start it or trigger a pass.

```bash
curl -s -X POST http://localhost:8080/api/loop/trigger      # one iteration now
curl -s        http://localhost:8080/api/loop/status         # schedule + auto-publish state
curl -s        http://localhost:8080/api/improve/candidates  # what the pass queued
```

Or from the Auto-improve pane, which reports which specs were detected, refined, gated, and published
or queued.

Run it on a schedule:

```bash
curl -s -X POST http://localhost:8080/api/loop/start
curl -s -X POST http://localhost:8080/api/loop/stop
```

The interval is `embabel-smith.studio.loop.interval` (`EMBABEL_SMITH_STUDIO_LOOP_INTERVAL`, default 60000 ms). An
on-demand trigger calls `runOnce()` directly and does not touch the schedule.

## Decide what happens to a candidate

Candidates hold for approval by default.

```bash
curl -s -X POST http://localhost:8080/api/improve/candidates/<id>/approve
curl -s -X POST http://localhost:8080/api/improve/candidates/<id>/reject
curl -s        http://localhost:8080/api/loop/auto-publish
curl -s -X PUT http://localhost:8080/api/loop/auto-publish   # publish gated candidates immediately
```

Approving publishes the candidate and transitions its lifecycle; rejecting discards it. Auto-publish is
toggleable at runtime from the pane or that `PUT`.

Pushing is not. `embabel-smith.studio.loop.push` defaults to `false` and can only be set when the studio is
configured and started — pushing to a shared remote is the credential-and-intent decision the
commit-never-push rule protects. A `git:` improve source with pushing off is refused rather than
committed into a clone the publisher deletes; the candidate stays pending.

## What the gates do

A candidate must clear every gate, cheapest first, so a broken or unsafe candidate never spends eval
budget:

1. **Validation** — structural, free, deterministic.
2. **Security scan** — the static scanner; a critical finding blocks. Free and deterministic.
3. **Re-eval** — the candidate is deployed and run against the eval tasks. This is the step that costs
   model calls.
4. **Baseline comparison** — the pass rate must be *strictly* greater than the pack's baseline. Equal
   is not progress.

A rejection names the stage and records the reasons, and the score and scan when it reached them.
Detection triggers on failed traces that are not trust-tier blocks, on content-hash drift, and on a
re-eval below baseline; `retired` packs are excluded from automatic refinement.

## Keep a paid run meaningful

Check these before the spend, not after:

- **Prove headroom.** If the unmodified subject already passes every task in the frozen set, a paid run
  is refused with the score that caused the refusal and no call made.
- **Record judge disagreement.** Where the deciding deterministic arm and an independent labelled arm
  disagree, that task leaves the deciding score and the smaller denominator is stated with it.
- **Measure the noise floor first.** Repeated scoring of an *unchanged* subject sets it; a candidate
  delta inside the floor is not an improvement.
- **Require distinct answers.** Two tasks with different inputs that received an identical answer stop
  the run with a named refusal before the rest of its budget goes.
- **Declare spend as arithmetic**, on two axes: a call ceiling derived from the task count and the
  declared generations, and a wall-clock ceiling beside it.

## Limits

- The approval queue and the per-spec watermarks are in-memory. A restart loses pending candidates, and
  the next iteration reprocesses the window — detection is a pure function of the window plus the pack's
  current state, so reprocessing is idempotent.
- Lifecycle state is advisory except `retired`, which the runtime refuses to ingest.
- A failure while refining, gating or publishing one spec aborts the pass; that spec's watermark does
  not advance, and the specs later in the pass wait for the next interval.
- The trace window is the most recent 200 traces per spec; the writer does no retention itself.
- Recursion is only a claim across generations, with every generation kept — including the ones that
  scored below their parent.

## If … then …

- **A pass publishes nothing and the candidates stay pending** — read the refusal: an empty
  `improve-source` or a `git:` source with pushing off both leave the queue intact and say which
  setting they want.
- **Nothing is detected at all** — no traces exist for the source yet, or every failure is a trust-tier
  block, which detection filters out as a policy outcome rather than a spec defect.
- **A pack at 1.0 never queues** — expected. It can only improve by fixing behaviour the eval does not
  cover; the documented failure-fix fallback covers that ceiling case.
- **The loop refuses at boot over a missing source** — an installed binary has no checkout to read.
  Run from a checkout or name `EMBABEL_SMITH_STUDIO_IMPROVE_SOURCE`.
