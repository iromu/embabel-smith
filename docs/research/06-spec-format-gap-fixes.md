# Spec-format gaps: the five handoff constructs and their fix paths
*Explored 2026-12-21 and re-verified 2026-12-22 on `poc/iteration-11`. Inquiry at exploration time; the OpenSpec change named in §Status has since carried and landed
the implementable plan. Every upstream claim anchors to a jar inspection against the version the build pins
(`embabel-agent-experimental.version` = `1.5.4-SNAPSHOT`) or to the 1.5.5 api jar; every smith
claim anchors to a line in `modules/`; where upstream hardcodes something, the hardcode is named
rather than smoothed over.*

---

## The question

[`handoff/BLUEPRINT.md`](../../examples/embabel/embabel-examples/handoff/BLUEPRINT.md) converts the
upstream `handoff` and `subagents` examples and names five constructs the spec format has no form
for: `Subagent.ofClass`/`byName`, `@Export(remote = true)`, per-action `LlmOptions`
(`withAutoLlm()`, `withLlm(...)`), the exported goal's `startingInputTypes`, and
`WaitFor.formSubmission`. None of them is handoff-specific — the corpus tracking table
([`embabel-examples/README.md`](../../examples/embabel/embabel-examples/README.md)) counts
`WaitFor` forms in five agents, `@Export(remote = true)` in nine, and the entry-type wall as the
sole cause of the three packs that validate and have no plan.
[`../reference/spec-format.md`](../reference/spec-format.md) §What the format cannot express lists
every one. The question this page answers: what would each construct's form look like, where does
the fix land, and what does each cost?

## What upstream carries

The spec module's jar — the version the build pins — holds exactly six classes (`StepSpec`,
`ActionSpec`, `PromptedActionSpec`, `GoalSpec`, `StepSpecContext`, `BackgroundMessage`): two step
kinds, nothing else. The platform around it carries more than the format uses:

| Construct | Upstream form today | What the spec module emits |
| --- | --- | --- |
| `Subagent.ofClass` / `byName` | `Subagent.Builder.consuming(Class<?>)`; `byName` resolves lazily through `resolveAgent(AgentPlatform)` at call time | none — no step kind, no key |
| `@Export(remote = true)` + tool name | core `Export` carries `name`, `remote`, `local` and `startingInputTypes` — all four fields exist | `GoalSpec.emit` hardcodes `Export(local = true)` |
| `startingInputTypes` | an `Export` field | the same hardcode fixes the start at `UserInput` |
| `withAutoLlm()` / `withLlm(...)` / `withLlmByRole` | `LlmOptions` fields `model` and `role`; `withAutoLlm()` is `AutoModelSelectionCriteria.INSTANCE` | `PromptedActionSpec` carries `llm` — the YAML key parses at deploy |
| `WaitFor.formSubmission` | `WaitFor.formSubmission(String, Class<T>)`; the hitl layer (`FormBindingRequest`, `Awaitable`, `WaitForCheckpointPolicy`) ships in the 1.5.5 api jar | none — no step kind |

Four of the five declarations already exist in the platform's model; the spec module is the wall,
and it has no YAML form for any of them either.

## What the runtime already does

```
ACTUAL IMPLEMENTATION (verified 2026-12-22)
=========================================================================
pack on disk                         | what the code does
-------------------------------------+----------------------------------
manifest.yml                         | read; planner/model defaults
goal.yml                             | copied VERBATIM -> goal-<i>.yml
                                     |   (StepSpecAssembler.assemble)
steps/<n>.yml                        | copied VERBATIM -> <i>-<n>.yml;
                                     |   llm.model merged in when a run
                                     |   model is pinned (writeWithModel)
types/<n>.yml                        | -> DynamicType on the dictionary
references.yml / tool-groups.yml /   | read off disk by the validator and
mcp.json / skills/                   | boot; the WRITER has no
                                     | representation for them
                                     | (checks 10/13/15, advisory)
                                     v
                     YmlStepSpecRepository(stepsDir, List.of())
                         additionalSubtypes EMPTY -> only action|goal
                                     v
                     ReferenceAwareStepSpecRepository
                         attaches the pack's references/skills per step
                                     v
                     StepSpecAgentScopeBuilder(platform, repo, types,
                                               toolGroups = List.of(),
                                               tools      = List.of())
                                                 ^ tools slot EMPTY
                                     v
                     upstream emit
                       PromptedActionSpec:  llm   -> honored (parsed
                                            tools -> resolved against
                                            StepSpecContext.tools; misses
                                            dropped silently)
                       GoalSpec:            Export(local = true,
                                            startingInputTypes = UserInput)
                                            ^ HARDCODED

AgentSpec (in memory) --> AgentSpecWriter --> manifest.yml, goal.yml,
                             a2ui.yml, steps/, types/
  ActionStepSpec: 14 components, no llm / tools / subagents
  GoalStepSpec:    5 components, no remote / exportName /
                   startingInputTypeNames
  => a hand-written llm: or remote: key works at deploy, then dies at
     the next studio save or builder repair — check 9 says so
```

Three facts from that spine decide the fix classes:

1. **The deploy path honors `llm:` already.** `StepSpecAssembler` stages each step file verbatim
   and, when a run pins a model, merges it into the staged step's `llm.model` (`writeWithModel`,
   overwriting a step-declared model); upstream parses `llm` from the staged YAML. The loss is
   writer-only: `ActionStepSpec` carries fourteen components and no `llm` or `tools`, so
   `AgentSpecWriter` never emits them and check 9 records the key as advisory — honored at deploy,
   lost at the next save.
2. **The tools slot is empty and unresolved names drop silently.** `RuntimeCore` builds the scope
   with `toolGroups = List.of(), tools = List.of()` (`RuntimeCore.java:165-166`), and
   `PromptedActionSpec.emit` resolves `tools` names against `StepSpecContext.tools`, dropping
   misses without failing emission. A format extension riding that seam must carry its own
   resolution check, or it reproduces the silent-drop failure mode the format's invariants exist
   to prevent.
3. **Goal emission is upstream's hardcode, and nothing reads `Export.remote`.** smith owns no goal
   emission today; the polymorphic `stepType` mechanism — an FQN, or a subtype registered through
   `YmlStepSpecRepository`'s `additionalSubtypes`, which `RuntimeCore` passes empty — is the
   sanctioned seam for a smith-owned one. On the consumer side, no line in `modules/` reads
   `Export.remote`: runtime-a2a serves goals through message metadata (`RunBackedA2ARequestHandler`'s
   `GOAL_KEY`) and the agent card is source-derived.

## The five gaps in three fix classes

| # | Gap (handoff) | Class | Actual at exploration | Proposed format | Proposed runtime | Ruling · landed |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | `withAutoLlm()` / `withLlm(...)` / `withLlmByRole` | 1 — writer closure | deploy honors `llm:` (verbatim staging + the assembler's pin); the writer cannot emit — no field on `ActionStepSpec` | `llm: {model, role, temperature, …}` on a step; `llm: {role: best}` covers `withLlmByRole` | none — the path already works | D1 — run-pinned model overrides step-declared; `llm`/`tools` land in wave 1 (the writer emits, check 9 promotes). `withAutoLlm()`'s auto-criteria stays a gap — no scalar form. |
| 2 | `@Export(remote = true)` + tool name | 2 — goal emission | `GoalSpec.emit` hardcodes `Export(local=true)`; nothing in `modules/` reads `Export.remote`; A2A serves via message metadata regardless | `remote: true`, `exportName` on goal.yml | custom goal emit through a registered subtype: `Export(name, remote, local, …)` | D2 — declare only; `remote`/`exportName` land in wave 2. Serving over MCP/A2A stays a host-side leg, not a pack key. |
| 3 | `startingInputTypes` | 2 — goal emission | every goal starts from `UserInput`; domain entries are the three no-plan packs | `startingInputTypeNames:` on goal.yml | the same emit binds the input from the declared type; the run path must supply it | Run-supply (wave 2) — the run supplies class-resolvable declared starting types, so the reachability check retires and `startingInputTypeNames` lands. A run-supplied domain entry plans; a service-produced entry stays a named finding. Run supply for a declaration that resolves to no class (a dynamic type) is a named residual — the declaration stays in the YAML for the validator; surfaced by the 2026-12-23 review cycle. |
| 4 | `Subagent.ofClass` / `byName` | 3 — new semantics | no form; `toolGroups` names roles; `tools:` names hit the empty slot and drop silently | `subagents: [{name, consuming: T}]` step key | `Subagent` tools into the builder's tools slot; **per-pack named-agent ingest**; `consuming` typing ruling | D3 — direct binding plus a delegating tool for dynamic consuming types; `subagents` lands in wave 3 (named-agent ingest, tools slot filled). Composition against a class outside the source stays a gap. |
| 5 | `WaitFor.formSubmission` | 3 — new semantics | zero HITL wiring in `modules/`; packs derive the type from the model | new step kind `stepType: form` (instruction + output type) | emit onto the upstream hitl layer; persistence + surface round-trip; the admin pin blocks the queue leg | D4 (2026-12-23) — `stepType: form` lands in wave 4: park/resume via the platform checkpoint policy. The surface's inbound submit leg and the admin approval queue stay follow-up. |

**Class 1 — writer closure (the per-action model).** Nearly free: the runtime half already exists,
so the fix is model fields, writer emission, the check-9 promotion and the docs. Two rulings it
owes: run-pinned versus step-declared model precedence (the assembler overwrites today), and the
YAML shape of `withAutoLlm()` — its criteria is an interface-typed object with no verified scalar
form, while `withLlmByRole` maps straight onto `LlmOptions.role`.

**Class 2 — goal emission (remote export, export name, starting inputs).** One seam closes all
three: a smith goal step type whose emit builds `Export(name, remote, local, startingInputTypes)`
and binds the goal's input from the declared type. The declaration is cheap; two rulings it owes:
whether smith *serves* remote goals (an MCP server for them) or only *declares* them, and the
supply of domain-typed entries — `RuntimeCore.run` supplies `userInput`, and the corpus README's
entry types (`ResearchSubject` for wikipedia, the repository-loaded `Customer` for bank-support,
the horoscope API's domain argument) are produced by nothing inside their packs. The validator
should turn their silent plan-time failure into a named finding: a declared starting input must be
produced by a step or supplied at run.

**Class 3 — new step semantics (subagents, HITL forms).** The two that change the shape, not the
wiring. Subagents force the one structural change on this page: `byName` resolves through the
platform, but smith deploys a whole source as one generated-name agent, so referenced packs must
become named agents at ingest; `consuming(Class<?>)` takes a JVM class while converted types are
`DynamicType`s, so argument typing needs a ruling (framework types only, a text-argument tool, or
an upstream extension); and the posture is already recorded — subagents are nested processes,
"available but discouraged" ([`01`](01-embabel-agent-builder-research.md),
[`03`](03-embabel-spec-agent-builder-design.md)). HITL forms are framed by
[`05`](05-scada-panel-exploration.md) §The format decision for approval gates and its scope C:
POC first, then the format ruling, the center of gravity upstream; smith wires zero HITL in
`modules/`, `WaitFor.formSubmission` takes a `Class<T>` against the same dynamic-type wall, and
the admin read-only pin blocks the approval-queue leg.

## The proposal on the same spine

```
PROPOSAL — same spine, deltas marked                      [FIX #]
=========================================================================
goal.yml    + remote: true, exportName                     [2]
            + startingInputTypeNames                       [3]
steps/*.yml + llm: {model, role, temperature, ...}         [1]
            + tools: [...],                                [1]
              subagents: [{name, consuming: T}]            [4]
            + stepType: form — a new kind, not an action   [5]
                                     v
StepSpecAssembler
    goal.yml rewritten when the export keys are present:
    stepType: goal -> SmithGoalSpec (FQN)                  [2,3]
                                     v
YmlStepSpecRepository(dir, additionalSubtypes =
    [SmithGoalSpec, FormStepSpec])                         [2,3,5]
                                     v
RuntimeCore ingest
    referenced packs deployed as NAMED agents
    (today: one generated-name agent per source)           [4, structural]
                                     v
ReferenceAwareStepSpecRepository
    + subagent names resolved -> Subagent tools built      [4]
                                     v
StepSpecAgentScopeBuilder(..., tools = [Subagent tools])   [4]
                                     v
emit
    SmithGoalSpec.emit -> Export(name, remote, local,
                       startingInputTypes = declared)      [2,3]
    FormStepSpec.emit  -> Action onto the upstream hitl
                       layer; the run parks, a surface
                       renders the a2ui form flow and
                       submits the response back           [5]
                                     v
AgentSpecWriter     the models grow the components above,
                    so every new key survives a save       [1,2,3,4]
AgentSpecValidator  check 9 promotes llm/tools/subagents
                    from advisory; new dangling-name and
                    reachability checks                    [all]
```

## Where each fix lands

| Landing spot | FIX 1 llm/tools | FIX 2+3 goal export | FIX 4 subagents | FIX 5 form |
| --- | --- | --- | --- | --- |
| specformat model | `ActionStepSpec` +`llm`, +`tools` | `GoalStepSpec` +3 components | `ActionStepSpec` +`subagents` | new `FormStepSpec` record |
| `AgentSpecWriter` | emits llm/tools | emits the goal keys | emits subagents | emits form files |
| `AgentSpecValidator` | check 9 promotes llm/tools (`tools` stays inert until FIX 4 fills the slot) | new keys implemented + reachability check | new dangling-name check (upstream drops silently) | kind check; invariant-3 exemption |
| runtime-common | — (already honored) | assembler rewrite + subtype emit | tools slot + named-agent ingest | hitl wiring + persistence |
| docs / examples | spec-format.md, AUTHORING.md key list | same; the gap table shrinks | same; the corpus table flips | page 05's ruling first |

Every construct lands in the same five places — specformat model, writer, validator, runtime,
docs — and the `references.yml` / `tool-groups.yml` / `mcp.json` waves are the template, advisory
writer-loss checks (10/13/15) included for declarations a rewrite cannot preserve.

## Cost order

`llm`/`tools` writer closure → goal export + entry declarations (one emit seam) → subagents
(ingest restructure) → HITL forms (POC first). The first is a docs-and-writer wave; the last is a
product decision wearing a format question.

## Status

The plan this page proposed has been implemented. The OpenSpec change `spec-format-gap-fixes`
landed all five fixes across four waves — the `llm`/`tools` writer closure (wave 1), the goal
export declarations and run-supply of declared starting types (wave 2), the `subagents` composition
key with named-agent ingest (wave 3), and the `form` step kind (wave 4, POC-first per page 05) —
with integration verification green (`make lint`, the spec-format and runtime-common suites,
`check-specs.sh` at 15 packs / 0 invalid / 2 no-plan). The change folded into these pages on
2026-12-24 and was purged per [`../evidence/backlog.md`](../evidence/backlog.md) §Re-creating a
planning change: its contracts landed wave by wave in
[`../reference/spec-format.md`](../reference/spec-format.md) — the key tables, the check list and
the Mapping section carry them — and the corpus tracking table, the blueprints' not-expressible
bullets and the reference page's own gap table carry the post-landing state. The four rulings the
change took are recorded here, each with the alternative it rejected; the outcome of each lives
where its key lives in the reference page:

- **D1 (2026-12-22 — model precedence): run-pin wins, and the override is report-visible.** The
  assembler keeps overwriting a step-declared `llm.model` with the run-pinned model — run-pin is the
  operator's knob — and the run report names the model each declaring step actually runs with, so
  the overwrite is never silent. Rejected: step-declared wins, where the pack's declaration would
  silently beat the operator's runtime knob. A raw-key writer passthrough was rejected with it —
  the writer states what the model carries, and a passthrough would preserve keys the validator
  refuses to understand. The `tools` dangling-name refusal moved to wave 3: wave 1 leaves the
  deploy's tools slot empty, so a name nothing resolves is every name, and the check needs the
  vocabulary wave 3's `Subagent` tools give it.
- **D2 (2026-12-22 — serve vs declare): declare only.** The runtime emits the declared scope and
  name and publishes nothing by itself — stated plainly in the docs — and serving remote goals means
  a host that publishes them (an MCP server leg), which a future serve ruling opens as a separate
  change. **Run supply (same day):** the raw-String `RuntimeCore.run` keeps its signature and
  supplies each class-resolvable declared starting type from the run's string under the platform's
  derived variable name; a typed run overload was rejected — it widens the run API for data nothing
  supplies today. The goal's input binding stays output-derived (the 2.3a correction): binding a
  declared starting type there made the platform turn every input binding into a goal precondition,
  so a `UserInput` declaration would satisfy the goal from the run's initial supply alone and skip
  every step. **Scoped 2026-12-23 by the review ruling:** the run path supplies class-resolvable
  declared types only; a dynamic declaration stays in the YAML for the validator — named residual,
  [`../evidence/backlog.md`](../evidence/backlog.md) §Pending right now.
- **D3 (2026-12-22 — consuming typing): direct binding plus a delegating tool for dynamic types.**
  `Subagent.consuming` takes a JVM `Class<?>`, so framework types and classpath classes bind
  directly; a declared dynamic consuming type has no class to carry and is presented to the calling
  model as the type's property schema through a smith-built delegating tool, with an upstream
  dynamic-consuming extension as the fallback if the delegating shape fights the platform. The
  recorded tension: per-pack named agents must not fragment the source-wide planning surface — the
  targets register for resolution while the source agent stays the planning surface.
- **D4 (2026-12-23 — approval gates): adopt the `form` step kind; poc-31's verdict (binds) is
  binding.** The POC proved the wiring on upstream 1.5.5 primitives with zero product code — a form
  awaitable over a declared `DynamicType` with no `Class` anywhere parks through `ActionRunner`'s
  type-agnostic catch, the parked run checkpoints under the platform's lifecycle policy and a fresh
  runtime restores it, and a submission resumes it to `COMPLETED` with the `_typeName`-tagged
  carrier. Both walls this page named are bridged: the `Class<T>` wall (`WaitFor.formSubmission`) by
  the declared-type plus tagged-map carrier, the resumption wall by the checkpoint policy plus the
  surface round-trip. The POC also settled the serialization seam: the Jackson fallback restores
  neither the custom awaitable nor upstream's `FormBindingRequest`, so form steps carry a custom
  `BlackboardEntrySerializer`. Scope stays at the runtime seam — the admin approval queue is out
  (blocked by the read-only pin, page 05) and serving remote goals is out (D2).

What remains outside the format is what each wave named and did not carry: the auto
model-selection criteria, serving a remote goal, composition against a class outside the source,
and the presentation around a form — a proposed list, a sibling fallback, the surface's inbound
submit leg. The two form-step residuals the POC and the resume seam exposed — checkpoint
serialization of a framework-typed form, and a malformed numeric submission throwing from `resume`
— are in [`../evidence/backlog.md`](../evidence/backlog.md) §Pending right now.
