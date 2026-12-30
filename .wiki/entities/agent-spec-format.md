---
title: "The agent spec format"
type: "entity"
status: "active"
language: "default"
source_paths:
  - "docs/reference/spec-format.md"
  - "docs/concepts/presentation-declaration.md"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/AgentSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/ActionStepSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/LlmSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/SubagentSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/FormStepSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/ReferenceSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/GuardrailSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/io/SpecPaths.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/Presentation.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/ResponseWidget.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/AgentSpecToolGroups.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/AgentSpecMcpServers.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/io/Json.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/AgentSpecValidator.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/AgentSpecToolGroupsAutoConfiguration.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/AgentSpecMcpServersAutoConfiguration.java"
  - "agent-specs/explainer/manifest.yml"
  - "agent-specs/explainer/goal.yml"
  - "agent-specs/topic-brief/goal.yml"
  - "agent-specs/topic-brief/a2ui.yml"
  - "agent-specs/auto-ontology/a2ui.yml"
  - "agent-specs/auto-ontology/tool-groups.yml"
  - "agent-specs/auto-ontology/mcp.json"
updated_at: "2026-12-30"
---

# The agent spec format

An **agent spec** is the on-disk unit of capability. It is a *directory*, not a single file, and it
is **pure data** — YAML, plus one optional JSON file (`mcp.json`) — no compiled code, no build step. The builder emits one; the no-code
runtime ingests one with zero compilation. A specification exposes **exactly one** callable spec, and that
spec *is* the exported goal. The format's settled statement — layout, per-file contract, validation
codes, and the mapping to Embabel — is `docs/reference/spec-format.md`; this page is the orientation
around it. See [[exported-goal-as-spec]].

## Layout

```
<specification>/
  manifest.yml          AgentSpecManifest
  goal.yml              GoalStepSpec   (export: true — the callable spec)
  a2ui.yml              Presentation   OPTIONAL — how the surface presents the run
  steps/
    <name>.yml          ActionStepSpec (one file per action)
  types/
    <name>.yml          DynamicTypeDef (intermediate pure-data types)
  tool-groups.yml       OPTIONAL — tool groups the specification declares for the runtime
  mcp.json              OPTIONAL — MCP servers the specification declares for the runtime (the format's one JSON file)
  skills/               OPTIONAL — Agent Skills the specification carries (pure data, no code)
```

`types/` may be empty (`AgentSpecWriter` writes a `.gitkeep` so the layout still validates), and a specification
carrying no `skills/` is a complete agent spec. The reader lists every `.yml` file under `steps/` and
`types/` and trusts the `name` inside each — the `<name>.yml` filename is the convention the writer
follows, not a lookup key — but the name is what becomes a directory entry on disk, so it is governed
by `UNSAFE_NAME`: a name must be a single safe segment, no path separator, not `.` or `..`. The
format is owned by `spec-format` (`org.iromu.embabel.smith.specformat.model` for the data model, `.io` for
YAML and JSON I/O, `.validation` for the checks). See [[agent-spec-model]].

## `manifest.yml`

Declares `name` and `version` (required), plus optional `defaultPlanner` (e.g. `GOAP`),
`defaultModel`, `sampleInput` — a realistic sample `UserInput` text the studio shows as the ghost
example in the entry point's text box — and `guardrails` (see below). The runtime honours
`defaultPlanner` as a per-spec default a run may override; `defaultModel` is **carried as metadata
only** — no runtime component reads it, so the run's model is the host's pin (or a step's `llm`),
never this key. The manifest carries only the keys the format writes: a key it does not own — a
misspelled `guardrail:` reads as configured while doing nothing — is refused as
`MANIFEST_UNKNOWN_KEY`. See [[runtime-run]] for how the planner default is resolved.

## `goal.yml` — the exported goal

```yaml
stepType: goal
name: explainerComplete
description: "A complete explainer has been produced for the user"
outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
export: true        # REQUIRED — this is what makes the goal a callable spec
```

This is the sample specification's own file (`agent-specs/explainer/goal.yml`). `export: true` is what exposes
the goal as a callable spec; a goal that is not exported does not expose a spec and is **invalid** as
an agent spec goal (the validator flags it as `GOAL_NOT_EXPORTED`). `outputTypeName` is the type the
runtime returns for a run.

### `a2ui.yml` — how the result is shown to a person

The specification may also carry an optional `a2ui.yml` beside `goal.yml`: the flow that renders the run, the
bindings that name the specification's data the flow presents, and the `response` mapping that turns the goal
output's properties into widgets. One file per specification, and the file is the whole declaration — there
is no count check. A declaration is a property of the specification, not a new step kind — a submission starts
a new run, so presentation never enters the planner's search space. A declaration has the shape the
contract's own examples show — a form flow binding the explainer's `TopicBrief` type, and the
auto-ontology specification mapping its answer's eight properties:

```yaml
# a2ui.yml
flow: form              # one of detail, list, compare, form, timeline — the set the surface renders
bindings:
  topic: TopicBrief      # binding name to a type reference, framework-provided or in types/
```

```yaml
# a2ui.yml (agent-specs/auto-ontology)
flow: detail
response:
  answer: text            # widget: text, code or graph
  sql: {widget: code, collapsible: true}
  rows: {widget: graph, kind: auto}   # kind: auto, bar, line or pie — inferred when auto
```

Two specifications declare: `agent-specs/topic-brief` declares the bare minimum — `flow: detail` and no
bindings — and `agent-specs/auto-ontology` maps all eight `OntologyAnswer` attributes to widgets,
the catalog's first response declaration ([[a2ui-surface]]).

`spec-format` owns it: `Presentation` is the record and `AgentSpec` carries it as a component — the
canonical three-arg form `(flow, bindings, response)`, with a two-arg convenience constructor that
keeps every pre-response call site compiling; the response map is a `LinkedHashMap` copy so the
surface renders the widgets in the order the file declares them. `AgentSpecReader` reads the optional
file; `AgentSpecWriter` owns it the way it owns `steps/`: it writes the file when the specification carries a
declaration and deletes it when the specification carries none, so a rewrite never resurrects a dropped
declaration. A specification without the file is valid, and the surface renders it through its own default,
the `detail` flow — the goal, the executed steps and the output. The accepted flow set is the whole
set `{detail, list, compare, form, timeline}` — all five have emitter templates and goldens — and a
specification naming a flow outside it is refused at validation (`PRESENTATION_UNKNOWN_FLOW`), as is any
top-level key beyond `flow`, `bindings` and `response` (`PRESENTATION_UNKNOWN_KEY` — `a2ui.yml` is
read as written, because the databind layer would otherwise drop keys in silence), a binding that
resolves nowhere (`PRESENTATION_DANGLING_BINDING`), a widget or chart kind outside the owned sets
(`PRESENTATION_UNKNOWN_WIDGET`, `PRESENTATION_UNKNOWN_CHART_KIND`), or a response key that is not a
property of the goal's output type (`PRESENTATION_DANGLING_RESPONSE_FIELD`). A `presentation` key
written in `goal.yml` or in any step file is refused as `UNKNOWN_STEP_KEY` — the format has no
presentation key anywhere. The full contract is `docs/concepts/presentation-declaration.md`; the
codes are in [[validation-codes]]; the surfaces that render the declaration are [[a2ui-surface]] and
[[tui-surface]].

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
that resolves nowhere (`DANGLING_TYPE_REF`), a declared reference that names nothing the specification carries
(`DANGLING_REFERENCE`).

`pre` and `post` are condition-name lists the deploy does **not** wire — `StepSpecAgentScopeBuilder`
deploys `conditions = emptySet()`, so a name here resolves to nothing; they are carried, inert.
`cost`, `value`, `canRerun` and `nullable` carry no check of their own. `guardrails` is the step's
output-guard list (see below). A non-empty `toolGroups` list (e.g. `[shell]`) marks the action as tool-backed rather than
LLM-only — the role may come from the addon, the boot's properties, or the specification's own
`tool-groups.yml` above — see [[runtime-adapter]], [[trust-tiers]] and [[coding-tool-addon]]. `references` names what the step asks to be in
play for its model call — a request for a capability, not a grant of reach and not a tool group. Each
entry is a bare name, asking for a skill the specification carries, or an inline declaration carrying `name`,
`kind`, `path` and the two switches. See `docs/reference/spec-format.md` §References.

Three keys sat between implemented and refused — `llm`, `tools` and `export`, upstream's own
`PromptedActionSpec` fields the runtime stages verbatim but the writer dropped on rewrite. The
handoff-gap wave moved two of them **into the model**: `llm` is now `LlmSpec` (the scalar subset of
upstream's options — model, role, temperature, the penalty family, maxTokens, topK/topP,
reasoningEffort; the composite `thinking` object and the criteria-typed selection have no YAML scalar
form and are not carried), `tools` a plain name list, and beside them `subagents` (`SubagentSpec`:
the name the deploy resolves an agent by, plus an optional `consuming` input type). All three are
`ActionStepSpec` components the writer emits now, so only `export` still fires the advisory
`KEY_NOT_PRESERVED_ON_REWRITE` (`AgentSpecValidator.java:1069`). Within `llm`, `model` names a model
directly while `role` names a **work kind**, never a model — the deployment maps the role onto a
model through its `embabel.models.*` properties ([[llm-role-ontology]]); a run's pinned model wins
over a step-declared one, and the run's report names the model each declaring step actually runs
with, so the override is never silent. A subagent or tool name no agent the
deploy answers is a refusal (`DANGLING_SUBAGENT`, `DANGLING_TOOL`), silent where a single-agent spec
names neither vocabulary ([[validation-codes]]).

### Form steps — `steps/<name>.yml` with `stepType: form`

A specification may also carry **form steps** in `steps/`: `FormStepSpec` carries `stepType: form`, `name`,
`description`, `instruction` and `outputTypeName`. A form step is a smith kind the upstream reader
does not know, so its declared key set is also its upstream set — the writer emits every component and
no other key is honored (an action key written on a form step is `UNKNOWN_STEP_KEY`). It declares an
**instruction**, not a prompt, so the prompt-reference checks do not run for it; its output type must
resolve like any other (`FORM_OUTPUT_TYPE_MISSING` when absent, `DANGLING_TYPE_REF` when nothing
declares it). `AgentSpec` carries the list as `formSteps` beside `steps`, and the writer emits the
directory the same way.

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
validates. See `docs/reference/spec-format.md` §Validation (the group-1 checks) for the POC 27 failure it exists to catch.

## `references` — the step key that carries the declarations

A specification's references other than its own skills are declared inline, in the same `references` key of
the step that asks for them. Each entry has a `name`, a `kind` — one of `skills`, `directory`,
`document`, `brief` — and, for the path-backed kinds, a `path`. Two switches sit on the entry:
`scripts: true` asks for the reference's script tools and is honored only on a `skills` folder;
`unfolding: true` asks for a single facade tool in place of the tools the reference would list, and
is honored only on a kind that lists tools at all (`skills`, `directory`). Asking either of a kind
that cannot deliver it is a refusal — `REFERENCE_SCRIPTS_UNSUPPORTED`, `REFERENCE_UNFOLDING_UNSUPPORTED`.
`brief` is the one kind that is **not** path-backed: its text is held in memory as a `LiteralText`,
read from the entry's `path` at deploy rather than streamed on every call, and no `path` — or one the
specification does not carry — is valid but contributes no text (a run note says so). A declared path that
traverses or names an absolute path outside the specification root is no longer accepted as a backing path
merely because something exists there.
A name two steps declare differently is a refusal too (`REFERENCE_CONFLICT`), and the name and prefix
rules, and the refusal of a step `references` entry that names nothing the specification carries, are in
[[validation-codes]].

The declarations are **part of the parsed model** — `ReferenceSpec` is a component of
`ActionStepSpec` — so the writer emits the key it parses, a studio save or a builder repair carries
every reference forward, and a name-only entry serializes back as the bare name, byte-identically.
An earlier shape of the format kept them in a `references.yml` sidecar outside the model, dropped by
the first rewrite; that file is retired. The declaration rule: every reference the specification does not
carry automatically — a non-skill kind, or a skills folder outside the specification's own `skills/` — is
declared; a skill under the specification's own `skills/` needs no declaration, the bare name alone asking
for it. And a step declaring none is offered nothing from the specification's skills — but not nothing at
all: the runtime's own skills folder rides every step, a step with no `references:` at all included
([[spec-references]], [[embabel-smith-runtime]]). The specification-level content hash sees the declarations
through the step files they ride in — see [[spec-sources]].

## `guardrails` — output checks at two scopes

A specification declares **output guardrails** — checks on what its runs produce — at two scopes that compose
as a union: an agent-level `guardrails` list in `manifest.yml` and a per-step `guardrails` list in
each `steps/<name>.yml`. Each entry is a `GuardrailSpec` naming `kind` (`deterministic`,
`model-based`), `target` (`reply`, `side-effect`, `typed-object`), `concern` (`secrets`, `policy`,
`hallucination`, `permissions`, `calculation`, `other`), optionally `pattern`, `prompt`,
`expression` and `severity` (default `WARNING`, matched case-sensitively). The three required fields
are required — an entry missing one is a `PARSE_ERROR`, not a guardrail read as off — and a value
outside any field's domain is refused (`GUARDRAIL_UNKNOWN_KIND/TARGET/CONCERN/SEVERITY`). The runtime
collects both lists in declaration order and applies the union at the run-level seams; the seams,
the severity ladder and what is enforced today are in [[output-guardrails]]. The example specification is
`agent-specs/guardrails` — the catalog's only manifest carrying `guardrails:`.

## `tool-groups.yml` and `mcp.json` — optional runtime wiring

A specification can declare the runtime wiring its steps run over, in two optional files beside `goal.yml`:

- **`tool-groups.yml`** (`AgentSpecToolGroups`) registers the tool groups the specification's steps name, mirroring
  upstream's `embabel.agent.platform.tools` properties: an `includes` mapping of role to
  `description` / `provider` / `tools` — the tools being the boot's MCP clients' names ending in a
  declared suffix — plus optional `excludes`, and `version` and `lazyInit` which mirror upstream but
  are carried, inert: the runtime registers groups from `includes` and `excludes` and never reads
  the specification's value for either. At boot
  `core/AgentSpecToolGroupsAutoConfiguration` registers each declared role on the platform resolver's
  `List<ToolGroup>` provider channel — the same channel upstream's properties travel. The declaration
  adds to what the boot already resolves; it never displaces, and a boot with no MCP clients still
  answers the role, offering nothing.
- **`mcp.json`** (`AgentSpecMcpServers`) brings the specification's MCP servers up as transports on the boot's own
  client channel, in the community's universal MCP configuration shape: a root `mcpServers` mapping to
  one declaration per server — `type` `stdio` (with `command`, `args`, `env`) or `http` (with `url`,
  `headers`), plus `enabled`. The string fields — `command`, `args`, the values of `env` and
  `headers`, `url` — carry `${VAR}` and `${VAR:-default}` references in the universal
  configuration's own syntax, resolved from the boot's `Environment` at connect time
  (`core/McpDeclarationExpander`): an OS environment variable or a Spring property through the one
  lookup, an unset variable takes its default, an unset reference without a default goes as written
  and is warned about, and an empty value counts as set; map keys are not references.
  `core/AgentSpecMcpServersAutoConfiguration` registers them as a
  `List<NamedClientMcpTransport>` bean, the channel the starter's transport auto-configurations feed,
  so the boot's clients are initialized, closed and consumed exactly like a property-configured one.

Neither file has a representation in the parsed model, and the writer emits neither — a studio save or
builder repair ships the specification with its declared groups and servers gone, which the validator records as
the advisories `TOOL_GROUPS_FILE_NOT_PRESERVED_ON_REWRITE` and `MCP_FILE_NOT_PRESERVED_ON_REWRITE`
([[validation-codes]]). `io/Json` is the format's second mapper, `mcp.json`'s alone; the specification-level
content hash counts both files ([[spec-sources]]). `agent-specs/auto-ontology` carries both — the
`auto-ontology` role over the nine read-only tools of an Auto Ontology MCP server, and the
streamable-http server behind it — so the specification is fully self-describing and a boot over the catalog
needs no property wiring.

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
another type name). `parents` is carried but inert — the deploy registers the type with no platform
parents whatever it declares — and `creationPermitted` defaults to `true` when the key is absent.

## Validation

`AgentSpecValidator` runs the check groups: layout; skill folders; exactly-one exported goal; prompt
references resolve; type references resolve; declared references resolve and are buildable (a known
kind, a present path, a name usable as a tool prefix, declared one way across the specification); that each
step file carries only keys the format has; that the optional `tool-groups.yml` and `mcp.json` are
each flagged as files the writer will drop; the `tool-groups.yml` and `mcp.json` declarations
themselves — keys the
format implements, every group named with at least one tool, every server named with a transport the
runtime connects and that transport's required field; that a declared input actually reaches its
step's prompt; that every `guardrails` entry at both scopes names owned values and the manifest
carries only owned keys (check 16); and that every name the specification gives itself — manifest, step, form
or type — is a single safe segment (`UNSAFE_NAME`), because the name becomes a file or directory
name on disk and a spec-declared name is model output or an unauthenticated HTTP body. It also checks the specification's optional `a2ui.yml` declaration — the flow must be one the
system owns, every binding must resolve like a prompt variable, and a `presentation` key written in
`goal.yml` or a step file is refused as `UNKNOWN_STEP_KEY`; the class javadoc is one line, and
`docs/reference/spec-format.md` §Validation is where every check is written down. Some codes are
*advisory* — recorded against a specification that still validates and deploys — so `isValid()` means no error
finding, not no finding. The full issue-code list, with which codes block and which only report, is in
[[validation-codes]].

**Well-formed is not the same as runnable.** `docs/reference/spec-format.md` §What the format
cannot express lists eleven constructs that have a form in annotated Embabel code and none in a spec —
deterministic actions, subagents, `@Condition`, a planner choice, fan-out and stopping rules
(`aggregate` / `parallelMap` / consensus, iteration and score bounds), remote `@Export`,
`@SecureAgentTool`, `@Tool` / `@LlmTool`, per-step `LlmOptions` and interpolated configuration values,
a second goal, nested record properties. None of them is a validator finding; the gap is recorded
outside the specification rather than papered over inside it. See [[exported-goal-as-spec]] for the one
consequence that is not a wording problem. The sample `agent-specs/explainer/` is a worked example —
see [[sample-explainer]].
