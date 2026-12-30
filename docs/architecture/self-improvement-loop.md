# Self-improvement loop

A trace-driven loop: detect specs that are failing or drifting, refine them from the failure evidence,
gate the candidate, and publish it with a lifecycle transition. The engine lives in
`modules/builder/builder-common` (`builder/improve`); the scheduler and wiring live in
`modules/studio` (`studio/loop`) — building agents is the builder's concern and the studio is a
frontend, so `studio/improve` does not exist. The evidence consumed is the runtime's trace record.
Commands: [`../guides/operate-the-studio.md`](../guides/operate-the-studio.md) (the `/improve` route); measured numbers: `docs/evidence/`.

The classes are plain objects with injected collaborators — `TraceWindowReader`, `Detector`, `Refiner` over
a `PromptRewriter`, `GateChain` over an `InvokerFactory` and the eval tasks, a `Publisher` — with no Spring
and no web layer, so the whole loop is unit-testable offline with fakes.

```mermaid
graph LR
    traces("runtime trace records\nruns.jsonl — or JpaTraceStore")

    subgraph engine["engine — builder-common, builder/improve"]
        window("TraceWindowReader\nrolling window per spec")
        detect("Detector\nfailures below baseline — or drift")
        refine("Refiner\nrewrites only the implicated prompts")

        subgraph gates["GateChain — cheap deterministic checks"]
            g1("1 structural validation")
            g2("2 static security scan")
            g3("3 re-evaluation")
            g4("4 baseline comparison\nstrict > — equal is not progress")
            g1 --> g2 --> g3 --> g4
        end

        publish("Publisher\nreuses the builder's publishers")
        window --> detect --> refine --> g1
    end

    subgraph studio["studio wiring — studio/loop"]
        sched("LoopScheduler\noff by default")
        approval("ApprovalQueue\ncandidates hold by default")
    end

    src("spec source\nfile:/git:")

    traces --> window
    g4 --> approval
    approval --> publish
    publish --> src
    sched -.->|runOnce| detect

    life("lifecycle: incubating → active → degraded → retired")
    publish -.-> life
    refuse("git publish — explicit or refused")
    publish -.-> refuse
    keep("records candidate one patch above")
    publish -.-> keep
    reject("rejected — never published")
    approval -.-> reject

    classDef engineN fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef gate fill:#3b2809,stroke:#f5a524,color:#e8edf6
    classDef published fill:#0b3221,stroke:#2fd08a,color:#e8edf6
    classDef control fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef refused fill:#3d161c,stroke:#ff5d73,color:#e8edf6
    classDef note fill:#141a35,stroke:#6f7f97,color:#a6b2c6
    class traces,window,detect,refine engineN
    class g1,g2,g3,g4 gate
    class publish published
    class sched,approval,src control
    class refuse,reject refused
    class life,keep note
```

## Detect

`Detector` triggers on three things: failed traces that are *not* tier blocks (refining prompts against a
policy outcome is noise, so the detector filters on the failure reason recorded in the trace —
[`trust-and-lifecycle.md`](trust-and-lifecycle.md)); a re-evaluated pass-rate below the recorded baseline;
content-hash drift. Detection is a pure function of the trace window plus the spec's current state.

## Refine

`Refiner` rewrites only the steps implicated by the traces, using the trace evidence as input. It does not
regenerate the whole spec.

- **The improvement object is exactly the step prompts of a spec.** `Refiner.withPrompt` rebuilds an
  `ActionStepSpec` passing every field through from the step it was given except the sixth, the prompt, so
  the mutable surface is drawn by that signature rather than by a list in a document. A candidate's reach
  is its parent spec's, because those same fourteen components are copied.
- **A multi-agent specification's agent order is unreachable.** The operator is handed a spec, and a spec has no agent
  order to reorder: `MultiAgentSpec.withAgents` has one main-code caller, `core/MultiAgentSpecRepair` on the build
  path, and nothing under `improve/` imports `MultiAgentSpec`.
- **A step's `pre`/`post` condition names are unreachable, and the reason is a failure mode rather than a
  rule.** The spec validator never inspects either field and the spec source resolves no conditions, so an
  edited condition name surfaces at **deploy**, after the candidate was built and published.
- **Reach is decided partly in spec text.** A step's `toolGroups` entry names a role the platform resolves
  against the registered `ToolGroup` beans, and `builder/tools/ValidationToolGroup` registers the
  `validate` role the builder's specs declare, so what a spec's agent is *offered* is not wholly set by the
  driver. A declaration naming a role the platform cannot resolve is refused at the agentic deploy
  (`eval/AgenticAgentSpecGenerator#refuse`) rather than deploying verbatim and resolving to nothing at
  prompt time. The builder's specs, their declared roles and the flows that run them:
  [`builder.md`](builder.md).
- **The script-authoring half of `generate_skill.jinja` is mutable text.** That prompt carries the
  instructions deciding whether a published skill ships `scripts/*.js` — when to emit one, the globals it
  may use, and the no-network/no-host promise it must be written against — so the prose that chooses what
  code a reader ends up running sits on the same surface as the other generation prompts, and a candidate
  can rewrite it while leaving the sentences perfectly fluent.
- **The scorer is not mutable.** `grade_eval`, `agent_baseline` and `agent_with_skill` stay classpath
  resources, which is the settled wording of [`builder.md`](builder.md); the boundary is a test,
  `skill/ScorerPromptBoundaryTest`, not a convention.
- **Pointing the loop at the builder's own specs changes the target, not the surface.** One of the
  builder's six specs under `modules/builder/builder-common/src/main/resources/specs/` is a valid subject
  because its step prompts are a transcription of the instructions the builder's generators read off the
  classpath. The default flow still calls the Java generators, so no such candidate alters what an
  ordinary `embabel-smith build` does.

## Gate

`GateChain` runs checks in a deliberate order: **cheap deterministic checks before model calls.**
Structural validation and the static security scan are free; the re-evaluation costs model calls, so a
broken or unsafe candidate never spends eval budget. The baseline comparison comes last because it needs
the re-eval score.

**"Beat the baseline" is strict (`>`).** Equal is not progress, and accepting equal would let noise churn
the source. Consequence: a spec already at 1.0 can only improve by fixing behaviour the eval does not
cover, and in practice never gets queued at all — no failed traces, no drift. A documented failure-fix
fallback covers that ceiling case.

## Preconditions before a spend

Five checks decide whether a measured improvement means anything, and each runs *before* the spend rather
than being explained after it.

- **Headroom is proven first.** A paid run is refused, with the score that caused the refusal and no call
  made, when the unmodified subject already passes every task in the frozen set — a saturated benchmark
  yields a flat derivative whatever the loop tries. The check must also have been *able* to say no, so an
  all-correct answer set is run through it: a headroom check that has only ever seen failures is not
  proven.
- **Judge disagreement removes its own authority.** The deciding deterministic arm and an independent
  human-labelled arm are both recorded per task; a task where they disagree is excluded from the deciding
  score, reported by identifier, with the smaller denominator stated beside it. Agreement is then a count
  in the report rather than an assumption.
- **The noise floor precedes the derivative.** Repeated scoring of an *unchanged* subject sets the floor,
  reported at its measured value rather than raised for safety. A candidate delta inside the floor is not
  an improvement.
- **Distinct tasks must produce distinct answers.** Two tasks with different inputs that received an
  identical answer stop the run with a named refusal and a recorded reason before the rest of its budget
  goes. The check is proven able to pass — a varying stand-in clears it, a constant-returning one trips it —
  because a guard nobody showed firing is decoration. The format also refuses the spec shape that hid it: a
  step declaring inputs whose prompt interpolates none of them is invalid (`PROMPT_IGNORES_DECLARED_INPUT`,
  see the spec format's validation rules).
- **Spend is declared as arithmetic, on two axes.** The call ceiling is derived from the task count and the
  declared generations, the reason for the spend is stated beside the number, and a *wall-clock* ceiling
  applies as well as the call ceiling — a call budget alone can still take hours. The frozen task count is
  an input to that arithmetic, so headroom tasks live beside the frozen set rather than inside it.

**Recursion is measured across generations, and every generation is kept.** A per-generation derivative is
reported with the frozen task set untouched throughout and *every* generation retained — including variants
that scored below their parent, because an archive that keeps only winners is a greedy search wearing a
recursion costume. A detection policy is judged the same way: offline, against labelled traces, reporting
precision and recall together rather than whichever of the two a change improved.

## Publish

Publication reuses the builder's publishers and moves the lifecycle state through
`incubating → active → degraded → retired` via `LifecycleTransitions`
([`trust-and-lifecycle.md`](trust-and-lifecycle.md)). `retired` is excluded from automatic refinement; a
human revives it with an explicit rebuild.

- **The loop pushes only when configured; a git source with pushing off is refused.** The documented
  invariant is that a `git:` publish pushes or is refused ([`modules.md`](modules.md),
  [`spec-sources.md`](../reference/spec-sources.md)), and the loop matches it: `embabel-smith.studio.loop.push` decides whether
  a published candidate is pushed — its value and why it cannot be changed at runtime are in
  [`studio.md`](studio.md) §Loop settings — so an unattended loop cannot write to a shared remote.
- **A `git:` improve source with pushing off is refused rather than published.** `GitPublisher` commits
  inside a temporary clone that `close()` deletes, so a commit made there would vanish silently and the
  publish is not attempted. The refusal names `embabel-smith.studio.loop.push`, the candidate stays in the
  `ApprovalQueue`, and an auto-publishing iteration records that it published nothing
  (`IterationInfo.errorCode` = `PUSH_DISABLED`). A `folder:` source is unaffected — a local write is already
  durable and the folder publisher ignores the flag. Both write paths (`ImprovementLoop.publishCandidate`,
  `LoopService.publish`) share the one `LoopPublishPolicy`, and git-ness is decided by parsing the URI with
  `PublishTarget.parse` rather than by `publisher instanceof GitPublisher`, which would couple loop policy
  to a bean type the loop has no reason to know.
- **The destination directory is replaced on every publish** — the loop passes the collision flag, because
  the directory is named by the spec alone and clearing it would make the second publish collide rather
  than improve.
- **Four further designs are closed.** Keeping the forced push and documenting the loop as exempt keeps the
  worst property of the status quo — the only person who can stop a write to a shared remote is whoever
  edits Java. Removing pushing from the loop leaves an operator who deliberately points it at a `git:`
  source with no way to say so. Publishing anyway and reporting `pushed: false` reports a field that reads
  as "committed locally, not yet pushed", which for this publisher means committed nowhere. Keeping the
  clone alive so the commit survives invents a durable publish state machine to serve a configuration that
  should simply be refused.
- **The improvement survives elsewhere regardless.** A successful publish also records the candidate in the
  studio store, whose `specs` table is keyed by `(name, version)`, and the candidate carries one patch
  version above the spec it improved (`improve/Refiner`); reading a spec back by bare name returns the
  improved one, because a bare name means its highest version
  ([`spec-sources.md`](../reference/spec-sources.md) §Publishing).

## What is advisory in v1

- **Retirement is enforced; the other states are advisory.** The runtime refuses to ingest a spec whose
  sidecar says `retired`, and a run asking for that spec's goal is a named lifecycle block the detector
  filters out exactly as it filters a tier block. `INCUBATING` and `DEGRADED` remain advisory by choice —
  gating them would be a policy nobody has written down.
- **The agentic flow moves where the checks run, not what is mutable.** `--flow agentic` deploys
  `builder-agentic-blueprint` through `eval/AgenticAgentSpecGenerator` instead of a Java generator, and
  differs from `java` and `spec` in one respect: the deterministic checks run in Java *between* model calls
  — the driver validates and scans each draft itself and re-invokes the same step with the findings
  appended, at most twice — because on one measured run the drafting step was *offered* `validateSpec` and
  declined it, and eval then found sixteen dangling type references. `--flow harness` inherits that forcing
  (`eval/HarnessAgentSpecGenerator` extends the same driver and swaps the spec it deploys). Three things
  follow for anyone pointing the loop at those specs: the reachable set is unchanged, for the
  `Refiner.withPrompt` reason above; a pass-rate comparison across flows is not like-for-like on
  model-call cost, because the agentic route structurally spends up to two extra invocations per build on
  top of the tool calls the step itself makes; and the spec's prompts name tools and their arguments
  (`validateSpec` and `scan_spec` take `specJson`, set to the document the step is about to return), which
  is text a rewrite can break while leaving the prose fluent, and no gate reads it.

## Human control

Candidates **hold for approval by default**. `ApprovalQueue` holds `PendingCandidate` records;
`ImproveController` exposes approve, reject, and an explicit auto-publish mode. A rejected candidate is
never published.

## Scheduling and idempotency

`LoopScheduler` is a `@Scheduled` task on `embabel-smith.studio.loop.interval` (default 60 s) that acts only when
`LoopSchedulerState` says the interval is running — **off by default**, started and stopped from the UI. An
on-demand trigger calls `runOnce()` directly and does not touch the schedule. Two properties make repeated
runs safe: a **watermark** advances over the trace window, so an iteration does not re-read history; and
**one active improvement per spec**, via `InFlightSet`, checked at detect time.

**Trace retention is a read-side concern.** `TraceWindowReader` applies a rolling window of the most recent
traces per spec, default 200 (`DEFAULT_WINDOW`), and skips corrupt lines with a warning. The writer itself
does no retention.

## Accepted v1 limitations

The approval queue and the watermarks are **in-memory**: a restart loses them. That is tolerable because the
on-disk traces let the loop rebuild the queue on the next iteration and detection is a pure function of the
window plus the spec's current state, so reprocessing is idempotent. A file-backed queue is a future change
if the UI needs durability across restarts.

## Evidence

- Detection triggers, gate order, strict comparison, publish path, refusal, scheduling, watermark and
  `InFlightSet` — offline unit tests with fakes; the classes carry no Spring or web dependency.
- Sidecar timestamps — **not pinned by tests**: time is not a collaborator, `Instant.now()` is inline in
  `LifecycleTransitions` and `ImprovementLoop`, and the eval scorer is constructed inside `GateChain`
  rather than injected.
- Scoring prompts outside the mutable surface — `skill/ScorerPromptBoundaryTest`.
- Skill-script mutability is narrow in practice: the in-JVM engine is raised for a build only behind
  `embabel-smith.builder.skill-scripts.enabled`, and for the runtime only behind `embabel-smith.tools.scripts.engine=graaljs`
  (unset means `none`), so an ordinary build offers no script tool at all; and the two `Skills` the builder
  raises sit behind the builder switch — `skill/SkillScriptHost` for the skill under build,
  `skill/PublishedSkillHost` built from the folder `publish` wrote, which `embabel-smith skill-run` is the only route
  that attaches. An ordinary build and a runtime left at the default stay instruction-only.
- Comparability — **caveat**: a lift measured with `embabel-smith.builder.skill-scripts.enabled` on is not
  comparable with one measured with it off.
- Agentic-route build success and per-arm numbers, the POC 27 verdict, its noise floor, judge disagreement,
  headroom arithmetic and generation counts — **live-only, in `docs/evidence/` and
  [`../research/04-poc-run-results.md`](../research/04-poc-run-results.md) §7.5**; the registry assertions
  in the agentic change say nothing about model behaviour.
- Agentic route, measured twice on `parcel-claims` with identical counters: **0 of 3** built against the
  java arm's 2-of-3 bar — `surveyBlueprint` answered in 40 s, then 41 draft-call timeouts until the 2700 s
  cutoff, the steps making 124 to 179 tool calls rather than declining them. Tool use answered yes, built
  count no, on that endpoint; the cause is throughput meeting Embabel's 60 s interaction ceiling rather
  than routing, which is in [`builder.md`](builder.md). **Live-only.**
- Edited `pre`/`post` condition names failing only at deploy, and the matching output-envelope-prose gap in
  the other builder specs — **open gaps, in `docs/evidence/`**. The sentence lives in
  `builder-spec-one-shot/steps/draftAgentSpec.yml` since `e5e3b04`, and the tool's argument became
  `specJson` — checked by the same in-memory `AgentSpecValidator.validate(AgentSpec)` overload that
  `core/BuilderAgent.validateDraft` runs — in `99f9cc0`. Latent only because each spec flow deploys one
  spec alone (`--flow spec` `builder-spec-one-shot`, `--flow agentic` `builder-agentic-blueprint`,
  `--flow harness` `builder-harness`), each of which carries the sentence.
