---
title: "The agent spec format"
type: "entity"
status: "active"
language: "default"
source_paths:
  - "docs/architecture/spec-format.md"
  - "docs/architecture/presentation-declaration.md"
  - "embabel-smith-common/src/main/java/org/iromu/embabel/smith/common/model/AgentSpec.java"
  - "embabel-smith-common/src/main/java/org/iromu/embabel/smith/common/model/ActionStepSpec.java"
  - "embabel-smith-common/src/main/java/org/iromu/embabel/smith/common/model/Presentation.java"
  - "embabel-smith-common/src/main/java/org/iromu/embabel/smith/common/validation/AgentSpecValidator.java"
  - "agent-specs/explainer/manifest.yml"
  - "agent-specs/explainer/goal.yml"
  - "agent-specs/topic-brief/goal.yml"
  - "agent-specs/topic-brief/a2ui.yml"
updated_at: "2026-12-09"
---

# The agent spec format

An **agent spec** is the on-disk unit of capability. It is a *directory*, not a single file, and it
is **pure data** (YAML) — no compiled code, no build step. The builder emits one; the no-code
runtime ingests one with zero compilation. A pack exposes **exactly one** callable spec, and that
spec *is* the exported goal. The format's settled statement — layout, per-file contract, validation
codes, and the mapping to Embabel — is `docs/architecture/spec-format.md`; this page is the orientation
around it. See [[exported-goal-as-spec]].

## Layout

```
<pack>/
  manifest.yml          AgentSpecManifest
  goal.yml              GoalStepSpec   (export: true — the callable spec)
  a2ui.yml              Presentation   OPTIONAL — how the surface presents the run
  steps/
    <name>.yml          ActionStepSpec (one file per action)
  types/
    <name>.yml          DynamicTypeDef (intermediate pure-data types)
  references.yml        OPTIONAL — non-skill references the pack carries
  skills/               OPTIONAL — Agent Skills the pack carries (pure data, no code)
```

`types/` may be empty (`AgentSpecWriter` writes a `.gitkeep` so the layout still validates), and a pack
carrying no `skills/` is a complete agent spec. The
format is owned by `embabel-smith-common` (`org.iromu.embabel.smith.common.model` for the data model, `.io` for
YAML I/O, `.validation` for the checks). See [[agent-spec-model]].

## `manifest.yml`

Declares `name` and `version` (required), plus optional `defaultPlanner` (e.g. `GOAP`),
`defaultModel`, and `sampleInput` — a realistic sample `UserInput` text the studio shows as the ghost
example in the entry point's text box; it changes no runtime behaviour. The runtime honours planner
and model as per-pack defaults that a run may override. See [[runtime-run]] for how the planner
default is resolved.

## `goal.yml` — the exported goal

```yaml
stepType: goal
name: explainerComplete
description: "A complete explainer has been produced for the user"
outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
export: true        # REQUIRED — this is what makes the goal a callable spec
```

This is the sample pack's own file (`agent-specs/explainer/goal.yml`). `export: true` is what exposes
the goal as a callable spec; a goal that is not exported does not expose a spec and is **invalid** as
an agent spec goal (the validator flags it as `GOAL_NOT_EXPORTED`). `outputTypeName` is the type the
runtime returns for a run.

### `a2ui.yml` — how the result is shown to a person

The pack may also carry an optional `a2ui.yml` beside `goal.yml`: the flow that renders the run, and
the bindings that name the pack's data the flow presents. One file per pack, and the file is the
whole declaration — there is no count check. A declaration is a property of the pack, not a new step
kind — a submission starts a new run, so presentation never enters the planner's search space. A
declaration has the shape the contract's own example shows — a form flow binding the explainer's
`TopicBrief` type:

```yaml
# a2ui.yml
flow: form              # one of detail, list, compare, form, timeline — the set the surface renders
bindings:
  topic: TopicBrief      # binding name to a type reference, framework-provided or in types/
```

The catalog's one declaring pack is `agent-specs/topic-brief`, and it declares the bare minimum —
`flow: detail` and no bindings: the surface renders the brief from the run's own trace
([[a2ui-surface]]).

`embabel-smith-common` owns it: `Presentation` is the record and `AgentSpec` carries it as a component — the
canonical five-arg form, with a four-arg convenience constructor that keeps callers that declare
nothing compiling. `AgentSpecReader` reads the optional file; `AgentSpecWriter` owns it the way it
owns `steps/`: it writes the file when the pack carries a declaration and deletes it when the pack
carries none, so a rewrite never resurrects a dropped declaration. A pack without the file is
valid, and the surface renders it through its own default, the `detail` flow — the goal, the
executed steps and the output; a pack that declares `compare` or `timeline` — flows the system contemplated and POC 28 named
but never rendered, which re-enter the set when the emitter implements them — is refused at
validation (`PRESENTATION_UNKNOWN_FLOW`), as is any top-level key beyond `flow` and `bindings`
(`PRESENTATION_UNKNOWN_KEY` — `a2ui.yml` is read as written, because the databind layer would
otherwise drop keys in silence), and a binding that resolves nowhere is refused
(`PRESENTATION_DANGLING_BINDING`). A `presentation` key written in `goal.yml` or in any step file is
refused as `UNKNOWN_STEP_KEY` — the format has no presentation key anywhere. The full contract is
`docs/architecture/presentation-declaration.md`; the codes are in [[validation-codes]]; the surface
that renders the declaration is [[a2ui-surface]].

## `steps/<name>.yml` — an action

```yaml
stepType: action
name: extractTopic
inputTypeNames:
  - com.embabel.agent.domain.io.UserInput
outputTypeName: TopicBrief
prompt: |
  ... User request: {{userInput.content}}
```

Every field of `ActionStepSpec` is nullable, so what the format constrains is the **key set** rather
than the presence of values: a key the format does not implement is refused (`UNKNOWN_STEP_KEY`), and
the value checks are the named ones — a blank `prompt` (`PROMPT_MISSING`), an input or output type
that resolves nowhere (`DANGLING_TYPE_REF`), a declared reference that names nothing the pack carries
(`DANGLING_REFERENCE`).

`pre` and `post` are condition-name lists; `cost`, `value`, `canRerun` and `nullable` carry no check of
their own. A non-empty `toolGroups` list (e.g. `[shell]`) marks the action as tool-backed rather than
LLM-only — see [[runtime-adapter]] and [[trust-tiers]]. `references` names what the step asks to be in
play for its model call — a request for a capability, not a grant of reach and not a tool group. See
`docs/architecture/spec-format.md` §References.

Three keys sit between implemented and refused: `llm`, `tools` and `export` are upstream's own
`PromptedActionSpec` fields. The runtime stages step YAML verbatim, so all three reach the upstream
reader and are **honored at deploy**; the writer serializes `ActionStepSpec`, so they are **dropped on
rewrite**. The validator says precisely that, as the advisory `KEY_NOT_PRESERVED_ON_REWRITE`
(`AgentSpecValidator.java:679`, the key sets at `:118-136`). It is a report about a pack that deploys,
not a refusal.

### Prompt references

The `prompt` is a **Jinja2** template. A reference `{{var}}` or `{{var.prop}}` must be **bound by
one of that action's declared `inputTypeNames`**, where `var` is the decapitalized short name of
the input type:

- input type `UserInput` → `{{userInput}}` or `{{userInput.content}}`
- input type `TopicBrief` → `{{topicBrief.topic}}`, `{{topicBrief.audience}}`, …

If `var.prop` is used and the input is a declared dynamic type, `prop` must be one of that type's
`ownProperties`. Framework I/O types (`UserInput`, `SystemInput`, `BackgroundMessage`,
`AssistantMessage`) are always available and need not be declared in `types/`.

The converse also binds: a prompt is a literal template, so a step that declares an input its prompt
never names is refused (`PROMPT_IGNORES_DECLARED_INPUT`) — the binding would be a blackboard write
the model never sees, and the step would answer every distinct request with the same call. The check
fires only when *none* of the declared inputs is named, so a step ignoring one of several still
validates. See `docs/architecture/spec-format.md` §Validation (the group-1 checks) for the POC 27 failure it exists to catch.

## `references.yml` — optional, and outside the model

A pack that carries references other than Agent Skills declares them in `references.yml`. Each entry
has a `name`, a `kind` — one of `skills`, `directory`, `document`, `brief` — and, for the path-backed
kinds, a `path`. Two switches sit on the entry: `scripts: true` asks for the reference's script tools
and is honored only on a `skills` folder; `unfolding: true` asks for a single facade tool in place of
the tools the reference would list, and is honored only on a kind that lists tools at all (`skills`,
`directory`). Asking either of a kind that cannot deliver it is a refusal —
`REFERENCE_SCRIPTS_UNSUPPORTED`, `REFERENCE_UNFOLDING_UNSUPPORTED`. The name and prefix rules, and the
refusal of a step `references` entry that names nothing the pack carries, are in [[validation-codes]].

The file has **no representation in the parsed model**: the runtime reads it at run time, so nothing
ever reaches an `AgentSpec`. The consequence is that a pack carrying it survives a deploy but not a
save — a studio save or a builder repair rewrites the pack from the model, and `references.yml` goes
with it, taking the references it declares. The validator states this once per pack as the advisory
`REFERENCES_FILE_NOT_PRESERVED_ON_REWRITE` (`AgentSpecValidator.java:578-586`), and it fires on the
file being there rather than on a step using it, because the drop happens either way. The pack-level
content hash does include the file, which is the only drift detector that can see an edit confined to
it — see [[spec-sources]].

## `types/<name>.yml` — a pure-data type

```yaml
name: TopicBrief
ownProperties:
  - name: topic
    type: string
parents: []
creationPermitted: true
```

A `DynamicTypeDef` is a **pure-data** intermediate type: a name, a description, and named, typed
own-properties. No compiled JVM class is required — this is what makes an agent spec portable and
ingestible without a build. `type` is a plain scalar (`string`, `integer`, `number`, `boolean`, or
another type name).

## Validation

`AgentSpecValidator` runs nine check groups: layout; skill folders; exactly-one exported goal; prompt
references resolve; type references resolve; declared references resolve and are buildable (a known
kind, a present path, a name usable as a tool prefix); that each step file carries only keys the
format has; that a `references.yml` is flagged as one the writer will drop; and that a declared input
actually reaches its step's prompt. It also checks the pack's optional `a2ui.yml` declaration — the
flow must be one the system owns, every binding must resolve like a prompt variable, and a
`presentation` key written in `goal.yml` or a step file is refused as `UNKNOWN_STEP_KEY` — though the
class javadoc's nine-group list does not name it; `docs/architecture/spec-format.md` §Validation is
where the group is written down. Some codes are *advisory* — recorded against a pack that still
validates and deploys — so `isValid()` means no error finding, not no finding. The full issue-code
list, with which codes block and which only report, is in [[validation-codes]].

**Well-formed is not the same as runnable.** `docs/architecture/spec-format.md` §What the format
cannot express lists twelve constructs that have a form in annotated Embabel code and none in a spec —
deterministic actions, subagents, `@Condition`, a planner choice, `aggregate` / `parallelMap` /
consensus, `WaitFor.formSubmission`, remote `@Export`, `@SecureAgentTool`, `@Tool`, per-step
`LlmOptions`, a second goal, nested records. None of them is a validator finding; the gap is recorded
outside the pack rather than papered over inside it. See [[exported-goal-as-spec]] for the one
consequence that is not a wording problem. The sample `agent-specs/explainer/` is a worked example —
see [[sample-explainer]].
