# Agent spec format

An **agent spec** is the on-disk unit of capability: a directory of YAML — plus one optional JSON file,
`mcp.json` — no compiled code, no build step. The builder emits one; the no-code runtime ingests one with
zero compilation.

`spec-format` owns the format — `org.iromu.embabel.smith.specformat.model` (data model), `org.iromu.embabel.smith.specformat.io`
(YAML and JSON I/O), `org.iromu.embabel.smith.specformat.validation` (checks). The POC modules map the format onto Embabel's
runtime types; the format itself is framework-free. Ingest and run behaviour is in
[`runtime.md`](../architecture/runtime.md), generation in [`builder.md`](../architecture/builder.md); the run commands live in `docs/guides/`.

## Layout

```
<spec>/
  manifest.yml          AgentSpecManifest
  goal.yml              GoalStepSpec   (export: true — the callable goal)
  a2ui.yml              Presentation   OPTIONAL — how the surface presents the run
  steps/
    <name>.yml          ActionStepSpec (one file per action)
  types/
    <name>.yml          DynamicTypeDef (intermediate pure-data types)
  tool-groups.yml       OPTIONAL — tool groups the spec declares for the runtime,
                        mirroring upstream's `embabel.agent.platform.tools` properties
  mcp.json              OPTIONAL — MCP servers the spec declares for the runtime, in the
                        community's universal MCP configuration shape
  skills/               OPTIONAL — Agent Skills the spec carries (pure data, no code)
    <name>/SKILL.md     front matter declares `name` and `description`
```

- `types/` may be empty; a `.gitkeep` is written to keep the directory.
- The reader lists every `.yml` file under `steps/` and `types/` and trusts the `name` inside each;
  the `<name>.yml` filename is the convention the writer follows, not a lookup key. The name itself
  is still governed by `UNSAFE_NAME`, because it is what becomes a directory entry on disk.
- The spec exposes **exactly one** callable goal, and that goal *is* the exported goal.
- `skills/` is optional and adds no requirement elsewhere: a spec carrying none is a complete agent spec.
  Where several agent definitions sit side by side in one folder, a `skills/` directory *beside* them is
  shared by every agent in that folder — the **immediate parent only**, never a chain of ancestors (the
  parent is also the source root when a source points at a folder of specs, so a stray `skills/` higher up
  would be global to every spec under it). Where an agent carries a name the shared folder also carries,
  the agent's own copy serves the reference.

## The contract

Eleven invariants define the format. Both sides check against one schema, and field names follow Embabel's
own spec YAML (`stepType`, `export`, `inputTypeNames`, `outputTypeName`, `ownProperties`) — independent
parsing by producer and consumer is how the two drift apart.

| # | Invariant |
| --- | --- |
| 1 | The layout above is complete: `manifest.yml`, `goal.yml`, a non-empty `steps/`, a `types/` directory. `skills/` is optional; where it exists, every entry is a skill folder. |
| 2 | Exactly one goal, marked `export: true`, with an output type. |
| 3 | Every action step is prompt-backed: declared input types, one output type, and a prompt referencing only names those inputs bind. |
| 4 | Intermediate types are pure data — name, description, named typed own-properties. No compiled JVM class, which is what makes a spec ingestible without a build. |
| 5 | Every type reference resolves: framework-provided or declared in `types/`. |
| 6 | Every declared reference resolves to something the spec carries — a skill under its own `skills/` (or the folder sharing it), or a reference one of the spec's steps declares inline. |
| 7 | The manifest carries the spec's identity and defaults: `name` and `version` required; `defaultPlanner` is a runtime default the planner resolver reads, while `defaultModel` is carried as metadata only — the run's model is the host's pin, never this key. |
| 8 | An inline reference declaration has a kind the runtime can construct, its backing path is present in the spec, its `scripts` and `unfolding` switches appear only on kinds that hand out what they switch, and its name is unique once the platform sanitizes it into a tool prefix and declared one way across the spec — two names collapsing to one prefix is a silent overwrite of one reference's tools, one name declared two ways would have the runtime construct one reference and let the other overwrite it in silence, and a name resolving to nothing is a silent skip; none of these is discoverable at run time. |
| 9 | A step file carries only keys the format implements. The reader does not fail on an unknown key, so an invented key (a per-step approval, a retry count) reads as a control that was configured while doing nothing. |
| 10 | The optional `tool-groups.yml` carries only keys the format implements, and every group it declares names a role and lists at least one tool — a group that declares nothing registers a role that answers nothing, and an unimplemented key reads as a control that was configured while doing nothing. |
| 11 | The optional `mcp.json` carries only keys the format implements, and every server it declares has a name, a transport the format connects, and that transport's required field — `command` for `stdio`, `url` for `http` — with keys of the other transport refused: a server the runtime cannot build a transport for is a control configured while doing nothing. |

## `manifest.yml` — `AgentSpecManifest`

```yaml
name: explainer
version: 1.0.0
defaultPlanner: GOAP        # optional; per-run planner override still wins
defaultModel: my-model      # optional; metadata only — the run's model is the host's pin, not this
sampleInput: "..."          # optional; a realistic sample UserInput text
```

`name` and `version` are required; `defaultPlanner`, `defaultModel` and `sampleInput` are optional.
`defaultPlanner` is a runtime default — the planner resolver reads it; `defaultModel` is carried as
metadata only, no runtime component reads it, so the run's model is the host's pin (or a step's `llm`),
never this key.

`sampleInput` is a realistic sample of the `UserInput` text a run of this spec expects — derived from
what the steps consuming `UserInput` ask their prompts. It changes no runtime behaviour; the studio
shows it as the ghost example in the entry point's text box, and the builder generates one whenever a
step consumes `UserInput`.

`guardrails` is an optional agent-level list of output guardrails — checks on what the spec's runs
produce — composing with any step-level `guardrails` as a union; the grammar is
[Guardrails](#guardrails).

## `goal.yml` — `GoalStepSpec`

```yaml
stepType: goal
name: explainerComplete
description: "A complete explainer has been produced for the user"
outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
export: true                # REQUIRED — this is what makes the goal callable
```

Optional export declarations:

```yaml
remote: true                # the goal is published remotely, not locally
exportName: researchTool    # the name the exported goal answers by
startingInputTypeNames:     # the types a run may start from
  - com.embabel.agent.domain.io.UserInput
  - ResearchSubject
```

A goal carrying none of the three stages under upstream's goal step type byte-identically; a goal
carrying one stages under the runtime's smith goal step type, whose emit builds the platform's
`Export` from the declarations. The goal's input binding stays the output-derived entry whatever
starting types are declared — the platform turns every input binding into a goal precondition, so
binding a declared starting type there would make the plan require it at the goal's end. The
declared types ride the `Export`'s starting input types instead — only those that resolve to a
class — and the run path supplies each non-`UserInput` type from the run's input, keyed by the
variable name the platform derives for it. A declared name must resolve like any other type
reference (check 4); a run supplies any class-resolvable declared starting type, so a domain-typed
entry the planner cannot produce internally is reachable from the run. A declaration that resolves
to no class (a dynamic type in the spec's `types/`) stays in the spec's YAML for the validator —
run supply for those is a named residual, not a refusal. Declaring `remote` publishes nothing by
itself in this runtime — the runtime emits the declared scope and name; serving a remote goal is a
host-side leg (an MCP server), not part of the format.

A goal that is not exported is not callable and is invalid as an agent spec goal. `outputTypeName` is the
type the runtime returns for a run (the "goal output"). A `presentation:` key written here is not a format
key — the declaration lives in the spec's `a2ui.yml` — and is refused as `UNKNOWN_STEP_KEY`. A
`references:` key written here is inert — upstream's `GoalSpec` carries no such field and a goal
contributes no model call of its own — so the declaration is ignored, the spec validates, and
`REFERENCES_INERT_ON_GOAL` is recorded. Only action steps reference.

## `a2ui.yml` — `Presentation` (optional)

```yaml
flow: detail                # required when the file is present — one of the five flows the system owns
bindings:                   # optional — free-form binding name to a type the flow presents
  topic: TopicBrief
response:                   # optional — how the goal's output fields render, on the detail flow only
  topic: text
  script:
    widget: code
    collapsible: true
  trend:
    widget: graph
    kind: auto
```

The spec's presentation declaration: the flow that renders its run, the bindings naming the spec's
data the flow presents, and an optional `response` declaring the widgets the surface draws. The file is
optional — a spec without it is valid, and the surface renders it through its own default, the
`detail` flow. A file that is present carries `flow`, `bindings` and `response` and nothing else
(`PRESENTATION_UNKNOWN_KEY` — an unknown key would be databound away in silence while the declaration
still took effect), and it must declare its `flow` — a present file without one is refused
(`PRESENTATION_UNKNOWN_FLOW`). The writer owns the file: a rewrite writes it when the spec carries a
declaration and deletes it when the spec carries none.

| Field | Shape | Allowed values | Refused by |
| --- | --- | --- | --- |
| `flow` | string, required when the file is present | `detail`, `list`, `compare`, `form`, `timeline` — the patterns the system owns; a spec names one and never defines one | `PRESENTATION_UNKNOWN_FLOW` |
| `bindings` | map of free-form name to type reference | the value resolves like a prompt variable: framework-provided or declared in `types/`; the check never opens a binding name | `PRESENTATION_DANGLING_BINDING` |
| `response` | map of field name to widget declaration | each key must be a property of the goal's `outputTypeName` — checked only when that type is declared in `types/`, a framework type having no own-property list | `PRESENTATION_DANGLING_RESPONSE_FIELD` |

What each flow renders: `detail` — the compact run report, the goal, the asked-for input, the steps
with their status and duration, and the output; `list` — one row per goal-output entry, columns from
the bindings; `compare` — the bindings as rows against the goal-output entries as columns; `form` —
one text field per binding with a required check and a submit button; `timeline` — the run as a
sequence of step cards, each carrying the step's output excerpt. `list` and `compare` need the goal
output to be an array.

A `response` entry is either the bare widget name — `text`, `code` or `graph`, the closed set the
format owns (`PRESENTATION_UNKNOWN_WIDGET`) — or an object carrying `widget` (required), `kind` and
`collapsible` (boolean) and nothing else; an unknown key or a missing `widget` is a parse failure,
not a validation code. `kind` is the chart kind — `auto`, `bar`, `line`, `pie` — and rides a `graph`
widget only (`PRESENTATION_UNKNOWN_CHART_KIND`); `auto` asks the surface to infer the chart from the
data. The mapping renders through the `detail` flow and nowhere else — the emitter refuses the
pairing with any other flow — and on `detail` each declared field becomes a label and a widget bound
through the data model, in declaration order, replacing the flow's output section. A declaration
grants no capability: it is not a tool group, and the trust tier and the lifecycle gates apply
unchanged to whatever a run may reach.

The rendering internals — how `auto` infers a chart from the rows, how a run that produced no
structured output degrades, and the version floor that keeps a declaring spec portable — are in
[`presentation-declaration.md`](../concepts/presentation-declaration.md).

## `tool-groups.yml` — `AgentSpecToolGroups` (optional)

```yaml
includes:
  search-tools:                     # the role the group answers
    description: "Web search for the spec's steps"
    provider: "brave"               # optional; defaults to embabel
    tools:                          # tool-name suffixes, matched by endsWith
      - search_web
      - fetch_page
excludes:                           # optional — suffixes withheld from every declared group
  - dangerous_tool
version: "0.1.0"                    # optional
lazyInit: false                     # optional
```

The spec's tool-group declaration, mirroring upstream's own `embabel.agent.platform.tools`
properties (`ToolGroupsProperties`): one MCP-backed group per declared role, its tools the boot's
MCP clients' names ending in a declared suffix. The file is optional — a spec without it declares
nothing, and a spec with it adds its groups to whatever the boot already resolves: the runtime
registers the declared groups at boot (`AgentSpecToolGroupsAutoConfiguration`) through the platform
resolver's provider channel, the same channel upstream's properties travel. Where a boot has no
MCP clients configured, a declared group still answers its role, offering nothing.

- `excludes` withholds suffixes from every group the file declares — upstream declares the key
  and never applies it, so honoring it is the runtime's own reading.
- `version` and `lazyInit` mirror upstream's `ToolGroupsProperties` but are carried, inert — the
  runtime registers groups from `includes` and `excludes` and never reads the spec's value for
  either.
- `AgentSpecValidator` reads the file straight off disk, and `AgentSpecWriter` does not emit it
  (check 12 — advisory): a studio save or builder repair ships the spec with its declared groups
  gone.

## `mcp.json` — `AgentSpecMcpServers` (optional)

```json
{
  "mcpServers": {
    "search-web": {
      "type": "stdio",
      "command": "npx",
      "args": ["-y", "@modelcontextprotocol/server-search"],
      "env": { "SEARCH_TOKEN": "${SEARCH_TOKEN}" },
      "enabled": true
    },
    "remote-server": {
      "type": "http",
      "url": "${MCP_BASE_URL:-https://mcp.example.com}/mcp",
      "headers": { "Authorization": "Bearer ${MCP_TOKEN}" }
    }
  }
}
```

The spec's MCP server declaration, in the shape of the community's universal MCP configuration
proposal: a root `mcpServers` mapping — the key the majority of MCP clients already use — to one
declaration per server. A server declares a transport, `stdio` running a command or `http`
connecting to a URL, with that transport's fields (`command`, `args`, `env` or `url`, `headers`)
and `enabled`, absent of which means enabled. The file is optional — a spec without it declares
nothing, and a spec with it brings its servers up at boot (`AgentSpecMcpServersAutoConfiguration`) as
transports on the same channel the starter's own transport auto-configurations feed, so every
client the boot builds from them is initialized, closed and consumed exactly like a
property-configured one. Where a boot's properties already wire a server, the declaration adds a
second client rather than displacing it; a server declared `enabled: false` is left alone.

The string fields — `command`, `args`, the values of `env` and `headers`, `url` — carry
`${VAR}` and `${VAR:-default}` references, in the universal configuration's own syntax. The boot
resolves them from its `Environment` at connect time: an OS environment variable or a Spring
property, through the one lookup. An unset variable takes its default — the Spring `${VAR:default}`
spelling reads the same — an unset variable with no default goes as written and is warned about,
and an empty value counts as set. Map keys are not references; only values are.

- It is the format's one JSON file: `Json` owns its single `ObjectMapper`, as `Yaml` does for the
  YAML files.
- `cwd`, which the community proposal carries, is refused: the runtime's stdio transport takes
  command, args and env and has no working-directory knob, so the key would read as a control
  configured while doing nothing — the one failure mode the format's invariants exist to prevent.
- An http server's `url` is the endpoint the client connects to; a URL carrying its own path is
  honoured as written, a bare host taking the streamable-HTTP default `/mcp`.
- `AgentSpecValidator` reads the file straight off disk, and `AgentSpecWriter` does not emit it
  (check 14 — advisory): a studio save or builder repair ships the spec with its declared servers
  gone, as with `tool-groups.yml`.

## `steps/<name>.yml` — `ActionStepSpec`

```yaml
stepType: action
name: extractTopic
description: "Extract the topic, audience and tone from the user's request"
inputTypeNames:
  - com.embabel.agent.domain.io.UserInput
outputTypeName: TopicBrief
prompt: |
  From the user request below, extract three things: ...
  User request: {{userInput.content}}
```

Every field of `ActionStepSpec` is nullable, so the format constrains the key set rather than the
presence of values: a key outside the declared set is refused (`UNKNOWN_STEP_KEY`), and the value checks
are the named ones below.

| Field | Check | Notes |
| --- | --- | --- |
| `stepType` | discriminator | the value is `action`; it selects the record |
| `name`, `description` | none | `name` is what a message locates the step by (`steps/<name>.yml`) |
| `inputTypeNames` | entries must resolve | `DANGLING_TYPE_REF` otherwise; these types bind the prompt variables |
| `outputTypeName` | one output type | |
| `prompt` | non-blank | `PROMPT_MISSING`; a Jinja2 template |
| `pre`, `post` | carried, inert | lists of condition names the deploy does not wire — `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()`, so a name here resolves to nothing; see [What the format cannot express](#what-the-format-cannot-express) |
| `cost`, `value` | none | |
| `canRerun`, `nullable` | none | |
| `toolGroups` | none | the roles whose registered tool groups offer tools to this step — each names a `tool-groups.yml` `includes` key or a role the platform already resolves; one nothing answers is reported, not refused |
| `references` | names must resolve | `DANGLING_REFERENCE`; see below |
| `llm` | none | scalar model options for this step's model call; see below |
| `tools` | none | tool names offered to this step's model call; see below |
| `subagents` | name required, `consuming` resolves | `SUBAGENT_UNNAMED`, `DANGLING_TYPE_REF`; the agents this step delegates to; see below |
| `guardrails` | entries carry `kind`, `target`, `concern` | output guardrails for this step's result, composing with the agent-level list in `manifest.yml`; an entry missing a required field is a `PARSE_ERROR`; see [Guardrails](#guardrails) |

### Model options and tools (`llm`, `tools`)

```yaml
llm:                        # OPTIONAL — the scalar model options for this step's call
  model: gpt-4o-mini        # or: role: best — the role the deployment resolves
  temperature: 0.2
  maxTokens: 512
tools:                      # OPTIONAL — tool names this step's model call is offered
  - search_web
```

- `llm` carries the scalar options upstream's `LlmOptions` holds as plain YAML values: `model`,
  `role`, `temperature`, `frequencyPenalty`, `maxTokens`, `presencePenalty`, `topK`, `topP` and
  `reasoningEffort`. The composite `thinking` object, the `timeout` duration and the
  auto-selection criteria have no scalar form and are not carried — a spec needing them records
  the gap in its `BLUEPRINT.md`.
- `model` names a model directly; `role` names a work kind, never a model — the deployment maps the
  role onto a model through its `embabel.models.*` properties. The role vocabulary and what each
  role stands for are in [`llm-role-ontology.md`](llm-role-ontology.md).
- A run's pinned model wins over a step-declared one — the pin is the operator's knob — and the
  run's report names the model each declaring step actually runs with, so the override is never
  silent.
- `tools` names tools for the step's model call. The deploy resolves the names against the scope's
  tool list — which the step's `subagents` declarations populate — and where the validation can see
  the deploy's vocabulary, a name it offers no tool under is refused (`DANGLING_TOOL`) rather than
  dropped at emission the way upstream drops it.

### Subagent composition (`subagents`)

A step delegates to another agent by naming it. Each entry is the agent's name and, optionally, the
input type the call consumes:

```yaml
subagents:                  # OPTIONAL — agents this step delegates to
  - name: researchAssistant # a spec of the source, by spec name then by goal name
    consuming: ResearchSubject
```

- `name` answers to a spec of the source — by spec name, then by the goal it exports — and that spec
  deploys as a named agent so the call resolves through the platform. The source agent stays the
  planning surface: the named agent exists for resolution, not for planning. A name no spec carries
  leaves a report line rather than a refusal.
- `consuming` binds the type the call carries. A framework type or a classpath class binds directly;
  a declared dynamic type has no class, so the runtime builds a delegating tool in its place — the
  type's properties are presented to the calling model as the tool's argument schema, and a call
  carries a value of that shape. Absent, the call consumes `UserInput`.
- The declaration reaches the model call without the author naming a tool: the runtime merges each
  declared name into the step's `tools` list, because upstream offers a step only the tools its own
  list names. A spec declaring no subagents stages byte-identically.

**Posture:** a subagent is a nested process — available but discouraged (research 01/03). The form
lands the mechanism; prefer composing goals and steps unless a handoff genuinely needs one agent to
drive another.

### References

`references` is Embabel's own step-spec key. Each entry is either the **declared name** of something the
spec carries — a skill under its own `skills/` (or the folder sharing it), or a reference the spec declares
inline — or the declaration itself, an object carrying `name`, `kind`, `path` and the two switches.

- It is a *request* for that capability, not a grant of reach: it adds no trust claim, and it is **not** a
  tool group — the tier gate still applies to whatever the step may call.
- A step declaring none is offered nothing from the spec's skills, whatever the spec carries.
- That "nothing" is not "nothing at all": the runtime's own skills folder is offered to every step of
  every agent, declared or not, so a step with no `references:` at all still reaches every skill the
  runtime carries. The rule and its location forms live in [`runtime.md`](../architecture/runtime.md).

```yaml
references:             # OPTIONAL — what this step asks to be in play
  - repo-notes
```

A reference the spec does not carry automatically is declared inline, in the same `references` key — every
non-skill kind, and a skills folder outside the spec's own `skills/` (or the folder sharing it). The spec's
own skills need no declaration: a name-form entry alone asks for one, and it is answered by any declaration
the spec's steps carry:

```yaml
references:
  - name: domain-guide
    kind: directory         # skills | directory | document | brief
    path: references
```

| Kind | What the model receives | `scripts` | `unfolding` |
| --- | --- | --- | --- |
| `skills` | the skill's disclosure surface | allowed — the script-bearing shape of the same folder under the same name | allowed |
| `directory` | its description and notes, plus prefixed tools for reading parts of it — the form a prompt meaning "load only what you need" wants | refused | allowed |
| `document` | its whole text on every call | refused | refused |
| `brief` | a document's text held in memory as a `LiteralText`, read from the entry's `path` at deploy rather than streamed on every call; not path-backed — no `path`, or one the spec does not carry, is valid but contributes no text (a run note says so) | refused | refused |

- Only those four kinds are accepted. Each names a platform reference type, so neither a property nor the
  step file can nominate a class.
- The entry's shape is strict at parse time: a bare name, or an object carrying only `name`, `kind`, `path`,
  `scripts` and `unfolding` — a key outside those, or a switch written as a string, is a parse failure
  rather than a declaration read as off.
- `scripts: true` offers the folder's scripts as callable tools. Absent means `false` — the reading shape:
  `activate`, `listResources`, `readResource`, no script tool. One spec wanting a step that reads a skill and
  a step that runs its script therefore declares the folder twice, once plain and once with the switch, under
  two names — legal under invariant 8 while the names sanitize to different prefixes.
- `unfolding: true` asks for the reference behind the platform's unfolding facade: one listed tool standing in
  for its whole surface, inner tools revealed when it is called. Absent means `false`, listed directly. The
  switch exists for Embabel's roughly sixty-second interaction ceiling, which counts the tool round-trips a
  step spends, so a wide surface listed beside a step's other work can spend that step's whole budget on the
  reference; it is not a general view about how many tools a prompt should show.
- A switch on a kind that hands out nothing to switch is refused, and an entry that cannot be constructed is
  left out and stated in the run's notes rather than dropped — so a step naming it reads as an unresolved
  reference, not as a typo in the step.
- The declaration travels in the step file the writer emits, so it survives a studio save or builder repair;
  a name-only entry serializes back as the bare name, byte-identically.
- A deploy constructs all four kinds: `AgentSpecReferences` switches over the four literals and each arm calls a
  platform constructor — `skills` becomes a `Skills` container by the route `AgentSpecSkills` takes for the spec's
  own `skills/`, `directory` a `LocalDirectory` whose tools are offered under the declared name, `document` a
  `SpringResource` over the file, `brief` a `LiteralText`.

### Prompt references

The `prompt` is a Jinja2 template. A reference `{{var}}` or `{{var.prop}}` must be **bound by one of that
action's declared `inputTypeNames`**, where `var` is the decapitalized short name of the input type —
the segment after the last `.` (the simple class name), its first letter lowercased and the rest
untouched:

- input type `UserInput` → `{{userInput}}` or `{{userInput.content}}`
- input type `TopicBrief` → `{{topicBrief.topic}}`, `{{topicBrief.audience}}`, …

If `var.prop` is used and the input type is a declared dynamic type, `prop` must be one of that type's
`ownProperties`. Framework I/O types (`UserInput`, `SystemInput`, `BackgroundMessage`, `AssistantMessage`)
are always available and need not be declared in `types/`.

## `steps/<name>.yml` — `FormStepSpec`

A form step is a human-in-the-loop gate: the run parks at it, a surface renders a form for the
operator to fill, and the submission resumes the run with the declared output type. It is the
format's form for an approval gate.

```yaml
stepType: form
name: approveSetpoints
description: "Approve the setpoints"
instruction: "Approve the setpoints before the change ships"
outputTypeName: SetpointApproval
```

Every field of `FormStepSpec` is nullable, so the format constrains the key set rather than the
presence of values: a key outside the declared set is refused (`UNKNOWN_STEP_KEY`).

| Field | Check | Notes |
| --- | --- | --- |
| `stepType` | discriminator | the value is `form`; it selects the record |
| `name`, `description` | none | `name` is what a message locates the step by (`steps/<name>.yml`) |
| `instruction` | none | the text shown to the operator beside the form |
| `outputTypeName` | present and resolves | `FORM_OUTPUT_TYPE_MISSING`, `DANGLING_TYPE_REF`; the type the submission binds |

A form step is **not prompt-backed** — invariant 3 is scoped to action steps. There is no `prompt`,
no `inputTypeNames` and no model call: the step renders one control per property of the declared
output type — a text field for a string or number property, a checkbox for a boolean, plus a submit
button — and binds the operator's submission as a value of that type. An action step's key
(`prompt`, `inputTypeNames`, `llm`, `tools`, …) written on a form step is refused
(`UNKNOWN_STEP_KEY`).

The reader and the validator both dispatch `steps/` files by peeking at `stepType`: a `form` file
deserializes as `FormStepSpec`, an `action` file as `ActionStepSpec`. A spec's `AgentSpec` carries
the two step lists side by side, so a spec with no form step validates and stages byte-identically
to one the format knew only action steps.

## `types/<name>.yml` — `DynamicTypeDef`

```yaml
name: TopicBrief
description: "The extracted topic, audience and tone for the explainer"
ownProperties:
  - name: topic
    type: string
    description: "What to explain"
  - name: audience
    type: string
    description: "Who it is for"
parents: []
creationPermitted: true
```

A `DynamicTypeDef` is a **pure-data** intermediate type: a name, a description, and named, typed
own-properties — no compiled JVM class, which is what makes an agent spec portable and ingestible without a
build. `type` is a plain scalar: `string`, `integer`, `number`, `boolean`, or another type name.
`parents` is carried but inert — the deploy registers the type with no platform parents whatever it
declares — and `creationPermitted` defaults to `true` when the key is absent.

## Guardrails

A spec declares **output guardrails** — checks on what its runs produce — at two scopes that compose
as a union: an agent-level `guardrails` list in `manifest.yml`, and a per-step `guardrails` list in
each action `steps/<name>.yml`. The runtime collects both lists in declaration order and applies
the union at the run-level seams: the platform exposes only the final result after the tool loop,
so a step-level declaration applies to the run's delivered output, the run's post-conversion
objects, and the spec's script calls, beside the agent-level ones.

```yaml
# manifest.yml — agent-level guardrails apply to the output of every step in the spec
guardrails:
  - kind: deterministic              # deterministic (a built-in check) or model-based (a judge prompt)
    target: reply                    # reply (the delivered text), side-effect (a tool call), or typed-object
    concern: secrets                 # secrets, policy, hallucination, permissions, calculation, other
    pattern: "sk-[a-zA-Z0-9]{20,}"   # a declared deterministic check; a model-based rail declares `prompt`
    severity: CRITICAL               # INFO, WARNING, ERROR or CRITICAL; the run halts only at CRITICAL — see the enforcement note below
                                     # (at the reply and typed-object seams — a side-effect detection is
                                     # disclosed in the log and never refused)
```

Each entry is a `GuardrailSpec`. `kind`, `target` and `concern` are required — an entry missing one
is a parse failure (`PARSE_ERROR`), not a guardrail read as off — and `severity` defaults to
`WARNING`. A value outside any field's domain is refused at validation (`GUARDRAIL_UNKNOWN_KIND`,
`GUARDRAIL_UNKNOWN_TARGET`, `GUARDRAIL_UNKNOWN_CONCERN`, `GUARDRAIL_UNKNOWN_SEVERITY`), not
resolved to a rail that enforces nothing:

| Field | Values | Role |
| --- | --- | --- |
| `kind` | `deterministic`, `model-based` | the mechanism — a built-in check, or a question put to a judge model |
| `target` | `reply`, `side-effect`, `typed-object` | the output checked — the delivered reply, a tool call, or a converted object |
| `concern` | `secrets`, `policy`, `hallucination`, `permissions`, `calculation`, `other` | what the guardrail looks for; it picks the check the rail runs |
| `pattern` | a regular expression | a deterministic check a reply or side-effect guardrail declares |
| `prompt` | an instruction | the question a model-based guardrail declares for the judge |
| `expression` | an expression | a deterministic check a typed-object guardrail declares |
| `severity` | `INFO`, `WARNING`, `ERROR`, `CRITICAL` | the treatment a violation receives; the run halts only at a CRITICAL detection, at the reply and typed-object seams (today's enforcement state is in the note below) |

The runtime enforces the deterministic rails at the seam each `target` names — the delivered reply,
the tool-call boundary, or the post-conversion blackboard. At the reply and typed-object seams a
CRITICAL detection halts the run before the offending output is delivered; at the tool-call
boundary the call has already run and is irreversible, so a detection is disclosed in the log at
its severity and never refused. The `concern` selects the rail; today only the `secrets` rail
carries a built-in detection — the other concerns' rails pass rather than guess until their checks
are implemented. The declared `pattern`, `expression`, `prompt` and `severity` — and the
model-based (judge) rails — are carried by the format but their enforcement wiring is pending. The
seams, the per-kind behaviour and the current enforcement state are in
[`output-guardrails.md`](../concepts/output-guardrails.md).

## Validation (the group-1 checks)

`AgentSpecValidator` checks, in order:

| # | Check |
| --- | --- |
| 1 | **Layout** — `manifest.yml`, `goal.yml`, a non-empty `steps/`, a `types/` directory all present. |
| 2 | **Exported goal** — exactly one goal, and it is `export: true`. |
| 3 | **Prompt references resolve** — every `{{var}}`/`{{var.prop}}` in a step's prompt is bound by one of that step's declared input types, and `prop` exists when the type is a dynamic type. |
| 4 | **Type references resolve** — every input/output type name used by the goal or any step, including the goal's `startingInputTypeNames`, is framework-provided or declared in `types/`. |
| 5 | **A declared input reaches the prompt** — a prompt renders as a literal template, so an input the prompt never names is only a blackboard binding: never sent to the model, and the step answers every distinct request with the same call. Fires only when *none* of the declared inputs is named, so a step ignoring one of several validates and a step declaring none is out of scope; a step with no prompt is already check 3. |
| 6 | **Skill folders are skills** — nothing fires when `skills/` is absent; beneath it, a folder with no `SKILL.md` is reported *by name* as a skill the spec does not carry, not skipped. The skill a reference names is the name its `SKILL.md` front matter declares; the folder name answers only when the file declares none. |
| 7 | **Declared references resolve** — every name-form `references` entry names a skill the spec's own `skills/` or the immediate parent's `skills/` carries, or a reference some step of the spec declares inline; one issue per declaring step. Upstream resolves an unmatched name with a silent `map.get`/null skip, so the name is offered to no model and the run answers as though the capability never existed. |
| 8 | **A declared reference is buildable** — the kind is one of `skills`, `directory`, `document`, `brief`; a path-backed kind has a path, and that path exists in the spec in the shape the kind needs (a `document` a file, the others a directory); and a name is usable as a tool prefix and unique, once sanitized, among the other declared names and the skill names the spec already answers to. One name declared two ways — two steps carrying different `kind`, `path`, `scripts` or `unfolding` for it — is refused too (`REFERENCE_CONFLICT`): the runtime would construct one reference and let the other overwrite it in silence. A name written on a goal rather than a step is *advisory* (`GoalSpec` has no references field). |
| 9 | **Step keys are keys the format has** — each step file and `goal.yml` is also read as written, since the runtime stages them verbatim and the reader ignores what it does not know. A key nothing in the format implements is named and refuses the spec. A key upstream implements but `AgentSpecWriter` never emits (`export`) is *advisory*: it honors at deploy and is lost at the next save. An action-only key in `goal.yml` is *advisory* too, under its own code, for the reason in check 8. |
| 10 | **A presentation declaration is the system's** — the spec's `a2ui.yml` names a flow the system owns (`PRESENTATION_UNKNOWN_FLOW`), every binding resolves like a prompt variable (`PRESENTATION_DANGLING_BINDING`), and the file carries `flow`, `bindings` and `response` only (`PRESENTATION_UNKNOWN_KEY` — an unknown key would be databound away in silence while the declaration still took effect). The file *is* the declaration — one per spec, no count to check — and a `presentation` key written anywhere else is a key the format does not implement, refused as `UNKNOWN_STEP_KEY` under check 9. |
| 11 | **A tool-group declaration is what the runtime registers** — the optional `tool-groups.yml` carries only the keys the format implements (`TOOL_GROUPS_UNKNOWN_KEY`), every declared group names a role (`TOOL_GROUPS_GROUP_UNNAMED`) and lists at least one tool (`TOOL_GROUPS_NO_TOOLS`), and every value has the shape the runtime registers groups from (`TOOL_GROUPS_MALFORMED`). A group that declares nothing would answer its role with nothing for a step to call, the failure mode checks 8 and 9 exist to prevent. |
| 12 | **A tool-groups file survives a deploy, not a rewrite** — *advisory*, and it fires on every spec carrying the file: the writer has no representation for it, so a studio save or builder repair ships the spec with its declared groups gone. |
| 13 | **An MCP declaration is what the runtime connects** — the optional `mcp.json` carries only the keys the format implements (`MCP_SERVERS_UNKNOWN_KEY`), every declared server has a name (`MCP_SERVERS_SERVER_UNNAMED`), a transport the format connects (`MCP_SERVERS_UNKNOWN_TYPE`) and that transport's required field — `command` for `stdio` (`MCP_SERVERS_NO_COMMAND`), `url` for `http` (`MCP_SERVERS_NO_URL`) — with keys of the other transport refused and every value shaped as the runtime builds transports from (`MCP_SERVERS_MALFORMED`). A server the runtime cannot build a transport for is a control configured while doing nothing, the failure mode checks 8 and 9 exist to prevent. |
| 14 | **An MCP file survives a deploy, not a rewrite** — *advisory*, and it fires on every spec carrying the file, exactly as check 12 does for `tool-groups.yml`: the writer has no representation for it, so a studio save or builder repair ships the spec with its declared servers gone. |
| 15 | **A subagent declaration resolves** — every subagent a step names has a name (`SUBAGENT_UNNAMED`), and its optional `consuming` type is framework-provided or declared in `types/` (`DANGLING_TYPE_REF`). Where the validation can see the agents and tools the deploy answers, a subagent name no deployed agent answers (`DANGLING_SUBAGENT`) and a `tools` name the deploy offers no tool under (`DANGLING_TOOL`) are refused too, where upstream drops both in silence. |
| 16 | **A guardrail declaration names owned values, and the manifest's keys are owned** — every `guardrails` entry's `kind`, `target`, `concern` and, when declared, `severity` is one the format owns (`GUARDRAIL_UNKNOWN_KIND`, `GUARDRAIL_UNKNOWN_TARGET`, `GUARDRAIL_UNKNOWN_CONCERN`, `GUARDRAIL_UNKNOWN_SEVERITY` — severities matched case-sensitively, so a lowercase `critical` is refused rather than read as non-blocking), at both scopes. And `manifest.yml` carries only the keys the format writes (`MANIFEST_UNKNOWN_KEY` — a misspelled `guardrail:` would be databound away in silence while reading as configured), the way checks 10, 11 and 13 own the other declaration files. |

A name the spec gives itself — the manifest `name`, a step, form or type `name` — becomes a file or directory name on disk (`steps/<name>.yml`, `types/<name>.yml`, the spec directory itself), so the validator refuses any that is not a single safe segment: it must carry no path separator and not be `.` or `..` (`UNSAFE_NAME`).

Issue codes — every one is a refusal, making the spec undeployable, except the five marked *advisory*:
`LAYOUT_MISSING_MANIFEST`, `LAYOUT_MISSING_GOAL`, `LAYOUT_MISSING_STEPS`, `LAYOUT_EMPTY_STEPS`,
`LAYOUT_MISSING_TYPES`, `SKILL_MISSING_DEFINITION`, `GOAL_MISSING`, `GOAL_NOT_EXPORTED`, `FORM_OUTPUT_TYPE_MISSING`, `DANGLING_TYPE_REF`,
`DANGLING_REFERENCE`, `SUBAGENT_UNNAMED`, `DANGLING_SUBAGENT`, `DANGLING_TOOL`, `PROMPT_MISSING`, `PROMPT_UNDECLARED_INPUT`, `PROMPT_UNKNOWN_PROPERTY`,
`PROMPT_IGNORES_DECLARED_INPUT`, `REFERENCE_UNKNOWN_KIND`, `REFERENCE_MISSING_PATH`,
`REFERENCE_SCRIPTS_UNSUPPORTED`, `REFERENCE_UNFOLDING_UNSUPPORTED`, `REFERENCE_UNUSABLE_NAME`,
`REFERENCE_PREFIX_COLLISION`, `REFERENCE_UNNAMED`, `REFERENCE_CONFLICT`, `UNKNOWN_STEP_KEY`,
`PRESENTATION_UNKNOWN_FLOW`,
`PRESENTATION_UNKNOWN_KEY`, `PRESENTATION_DANGLING_BINDING`,
`PRESENTATION_UNKNOWN_WIDGET`, `PRESENTATION_UNKNOWN_CHART_KIND`, `PRESENTATION_DANGLING_RESPONSE_FIELD`,
`TOOL_GROUPS_UNKNOWN_KEY`,
`TOOL_GROUPS_MALFORMED`, `TOOL_GROUPS_GROUP_UNNAMED`, `TOOL_GROUPS_NO_TOOLS`,
`MCP_SERVERS_UNKNOWN_KEY`, `MCP_SERVERS_MALFORMED`, `MCP_SERVERS_UNKNOWN_TYPE`,
`MCP_SERVERS_NO_COMMAND`, `MCP_SERVERS_NO_URL`, `MCP_SERVERS_SERVER_UNNAMED`,
`GUARDRAIL_UNKNOWN_KIND`, `GUARDRAIL_UNKNOWN_TARGET`, `GUARDRAIL_UNKNOWN_CONCERN`,
`GUARDRAIL_UNKNOWN_SEVERITY`, `MANIFEST_UNKNOWN_KEY`,
`UNSAFE_NAME`, `PARSE_ERROR`. Advisory —
`REFERENCES_INERT_ON_GOAL`, `KEY_INERT_ON_GOAL`, `KEY_NOT_PRESERVED_ON_REWRITE`,
`TOOL_GROUPS_FILE_NOT_PRESERVED_ON_REWRITE`, `MCP_FILE_NOT_PRESERVED_ON_REWRITE`.

`isValid()` means *no error finding*, not *no finding*: a spec carrying an advisory code validates and deploys,
and the advisory is where a declaration that will be ignored — or lost at the next rewrite — is recorded. A
report that a spec is valid still shows its advisories.

## Mapping to Embabel (the runtime seam)

- `DynamicTypeDef` → Embabel `DynamicType` (own-properties → `ValuePropertyDefinition`).
- `ActionStepSpec` / `GoalStepSpec` → Embabel `PromptedActionSpec` / `GoalSpec`, ingested via
  `YmlStepSpecRepository` + `StepSpecAgentScopeBuilder.deploy()` (no compilation). A goal carrying an
  export declaration (`remote`, `exportName` or `startingInputTypeNames`) stages under the runtime's
  smith goal step type rather than upstream's, so its emitted `Goal`'s `Export` carries the declared
  scope, name and starting input types; a plain goal stages under upstream's `GoalSpec` byte-identically.
- `ActionStepSpec.subagents` → one tool per declared name in the scope builder's tools slot:
  `Subagent.byName(...).consuming(...)` where the consuming type binds a class, a smith-built
  delegating tool presenting the declared dynamic type's properties as the argument schema where it
  does not. The declared name's target spec deploys as a named agent for the call to resolve, while
  the source agent stays the planning surface.
- `FormStepSpec` → the runtime's smith form step type, `SmithFormStepSpec`, registered through
  `YmlStepSpecRepository`'s `additionalSubtypes` beside the smith goal step type. Its `emit`
  resolves the declared output type from the data dictionary and builds a `FormAwaitable` — one
  control per declared property — and a `FormParkAction` that throws the awaitable through
  `ActionRunner`'s type-agnostic catch, parking the run at `WAITING`. A submission binds the
  declared output type as a `_typeName`-tagged carrier and resumes the run; the parked run
  checkpoints under the platform lifecycle policy through a `BlackboardEntrySerializer` seam, and a
  host restart restores it resumable (`FormStepIT`). The a2ui surface's inbound leg — render the
  parked form and post the submission — calls the runtime's `resume` seam.
- `AgentSpecToolGroups` → one `McpToolGroup` per declared role, registered at boot by
  `AgentSpecToolGroupsAutoConfiguration` through the platform resolver's `List<ToolGroup>` provider
  channel — the same channel upstream's `ToolGroupsProperties` travels.
- `AgentSpecMcpServers` → one transport per declared server (`StdioClientTransport` for `stdio`,
  `HttpClientStreamableHttpTransport` for `http`), registered at boot by
  `AgentSpecMcpServersAutoConfiguration` as a `List<NamedClientMcpTransport>` bean — the same channel
  the starter's own transport auto-configurations feed, so the boot's client pipeline builds,
  initializes and closes clients for them exactly as it does for property-configured servers.
- The exported goal's `outputTypeName` is the type the runtime returns for a run.

Ingestion path: `poc-1-no-code-runtime`. Emission path: `poc-3-builder-agent`.

## Process specs (multi-agent specification)

A **multi-agent specification** is a manifest over several agent specs, written in the *process spec* format:
`MultiAgentSpec` is an `MultiAgentSpecManifest` plus a list of `AgentSpec`s. It is written as `agents.yml` beside its
member specs, and the reader locates the manifest and then every immediate subdirectory carrying a
`manifest.yml`.

```
<process>/
  agents.yml            MultiAgentSpecManifest — keys `process`, `version`, `agents` (member specs in run order)
  <member-a>/           a complete agent spec, format unchanged
  <member-b>/           a complete agent spec
```

The manifest records the **run order explicitly**: spec directories sort alphabetically, so an order inferred
from the filesystem would not be the order the model produced — a multi-agent specification whose members are named
`analysis` and `zeta` would run backwards.

`agents` names each member spec by the `name` its own `manifest.yml` declares. An entry is that bare name, or an
object carrying the member's provenance beside it — `name` plus the optional `computedHash`, `version`, `createdAt`
and `updatedAt` — and an entry carrying nothing but its name writes back as the bare name.

`MultiAgentSpecValidator` checks the hand-offs no single spec can see — input producer coverage across the whole
specification, goal uniqueness across members, connectivity from `UserInput` to the final goal, cycle detection — and
re-checks per-member basics (each member exports a goal, has steps, produces its own goal output). A
multi-agent specification that fails is never stored; a stored one is something someone could ingest. The builder's
repair pass is reorder-only: [`builder.md`](../architecture/builder.md) §Multi-agent specification output.

## What the format cannot express

A spec step is one prompt turning its declared input types into one output type. A capability
outside that shape has no key, and inventing one refuses the spec (`UNKNOWN_STEP_KEY`, check 9), so
the gap is recorded outside the spec rather than papered over inside it. Converting the
[`embabel-agent-examples`](https://github.com/embabel/embabel-agent-examples) corpus
(`examples/embabel/embabel-examples/`) into specs exercised every one of these limits on real code.

| Construct in annotated code | Why there is no form |
| --- | --- |
| A deterministic action — a service call, an HTTP request, a computed value | Every step is prompt-backed. Folding the lookup into a neighbouring prompt substitutes a model's guess for the service's answer, which is a different capability, not a loss. |
| `Subagent.ofClass(…)` | The `subagents` key names a *spec* of the source — the deploy resolves the name against the source's agents and registers the target spec as the call's tool — so composition against an @Agent-annotated class the source does not carry still has no form. (`Subagent.byName(…)` is now carried by the same key.) |
| `@Condition`, and conditions a builder computes | `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()`. Writing the name into `pre` is worse than omitting it: `pre` holds names nothing resolves here, so the spec looks gated and is not. |
| A planner choice | The spec model carries no planner field. `manifest.defaultPlanner` is resolved by `PlannerType.valueOf`, so all four upstream names parse — and `DefaultPlannerFactory` maps `SUPERVISOR` to `AStarGoapPlanner`, so naming one changes nothing. `UTILITY` is declared `needsGoals = false`, while a spec's whole callable surface is its exported goal. |
| Fan-out and stopping rules — `aggregate`, `parallelMap`, `ConsensusBuilder`, `withMaxIterations`, `withScoreThreshold` | One prompt per step, and no key for an iteration bound or a score threshold. `canRerun` makes a step re-runnable; it neither bounds the loop nor keeps the best attempt. |
| `@Export(remote = true)`, its tool name, and its starting input types | The goal's `remote`, `exportName` and `startingInputTypeNames` keys carry the declarations and the run path supplies a class-resolvable declared starting type — but declaring `remote` publishes nothing by itself in this runtime; the runtime emits the declared scope and name, and serving a remote goal is a host-side leg (an MCP server), not part of the format. |
| `@SecureAgentTool("hasAuthority(…)")` | An authorization predicate has nowhere to go, so a converted spec is the unsecured version of the agent. |
| `@Tool` / `@LlmTool` methods, `withToolObject(…)` | A tool is code. A role cannot stand in for a method — the core roles are `web`, `math`, `maps`, `github`, `browser_automation` — and no key binds an instance to a call. |
| `@ConfigurationProperties` values interpolated into prompts | A prompt binds the step's declared input types, and no key brings a configuration value into one, so those values become literals. Per-step model options are no longer a gap — the step's `llm` key carries them. |
| A second `@AchievesGoal` on one agent class | Check 2 allows one exported goal per spec. |
| A record property whose type is another record | The generated schema supports flat own-properties, so the nested value flattens to a `string`. |

**A valid spec can have no plan.** The checks above are well-formedness: layout, export, resolution,
prompt binding. Nothing in `AgentSpecValidator` asks whether the spec's own steps can carry
`UserInput` to the goal's output — connectivity from `UserInput` to the final goal is an
`MultiAgentSpecValidator` check, and it runs across a multi-agent specification's members, not inside a single spec.
So a spec that dropped a deterministic producer validates, deploys, and then has no path to plan:
the failure surfaces at plan time, not as a finding. This is the most common reason a converted spec
does not run, and it always traces to a type that enters from outside the spec. A domain-typed entry
is now carryable — declare it under the goal's `startingInputTypeNames` and the run supplies it,
if the type resolves to a class (the entry-type row above) — but a deterministic producer the spec
dropped, a repository lookup or an HTTP call, is still the deterministic-action row above and has
no form.

`examples/embabel/embabel-examples/check-specs.sh` closes the gap for the converted corpus: it
runs the validator and adds a forward reachability pass, per spec and per folder. The folder pass
matters because planning is source-wide — a folder of definitions plans as a unit even when no
member plans alone, which is how `agent-specs/skill-first-agent` is designed.

## Evidence

- Layout, goal export, prompt/type resolution, declared-input check — `AgentSpecValidatorTest`,
  `AgentSpecRoundTripTest`, `CheckedInAgentSpecsValidateTest`.
- Inline-declaration kinds, `scripts`/`unfolding` refusals, name, prefix and conflict rules — `AgentSpecSpecReferenceTest`.
- Skill-folder and skill-name resolution — `AgentSpecSkillReferenceTest`.
- Unknown step keys and inert keys — `AgentSpecStepKeyTest`.
- Form-step declarations — the reader and validator dispatch `steps/` files by `stepType`, the writer
  emits form steps beside action steps, `outputTypeName` is present and resolves
  (`FORM_OUTPUT_TYPE_MISSING`, `DANGLING_TYPE_REF`), and an action key on a form step is refused
  (`AgentSpecFormStepTest`, `AgentSpecRoundTripTest`); the runtime park/resume seam — `FormStepIT`.
- Goal export declarations — the writer keeps `remote`, `exportName` and `startingInputTypeNames` and a
  declared starting type resolves like any type reference (`AgentSpecRoundTripTest`,
  `AgentSpecValidatorTest`, `AgentSpecStepKeyTest`); the smith goal step type emits the declared
  `Export` while the goal's input binding stays output-derived, the assembler rewrites only a goal
  carrying a declaration, and the run path supplies a class-resolvable declared starting type
  (`SmithGoalSpecTest`, `StepSpecAssemblerTest`, `RuntimeCoreIT`).
- The presentation declaration — `AgentSpecPresentationTest`, and the schema page it pins —
  [`presentation-declaration.md`](../concepts/presentation-declaration.md).
- `tool-groups.yml` declaration checks — `AgentSpecToolGroupsTest`; boot registration of a declared
  group — `ResolvedToolGroupsIT`.
- `mcp.json` declaration checks — `AgentSpecMcpJsonTest`; boot wiring of a declared server —
  `DeclaredMcpServersIT`.
- Output guardrails — the agent-level list round-trips on `manifest.yml` and the step-level list on
  `steps/<name>.yml`, and a spec declaring them validates (`AgentSpecRoundTripTest`,
  `AgentSpecValidatorTest`); the runtime's seams and severity ladder —
  [`../concepts/output-guardrails.md`](../concepts/output-guardrails.md).
- Multi-agent specification checks and round-trip — `MultiAgentSpecValidatorTest`, `MultiAgentSpecRoundTripTest`.
- Check 5's motivation — POC 27's outer loop: its `detect` step interpolated no input, so six frozen tasks sent
  six byte-identical requests and no score could separate two candidates —
  [`../research/04-poc-run-results.md`](../research/04-poc-run-results.md) §7.5.
- Ingestion with zero compilation — `poc-1-no-code-runtime`; emission — `poc-3-builder-agent`; format itself —
  `poc-4-agent-spec-format`.
- What the format cannot express — the 15 agent specifications under `examples/embabel/embabel-examples/`,
  converted from `embabel-agent-examples` at `311ec52`, each with a blueprint listing its losses by
  source line.
  Upstream claims in that section: the exported goal's `local`/`UserInput` starting type and
  `conditions = emptySet()` are upstream `GoalSpec.emit` and `StepSpecAgentScopeBuilder`
  (embabel-agent-spec); `SUPERVISOR` → `AStarGoapPlanner` is upstream `DefaultPlannerFactory`; the
  core tool-group role names are upstream `CoreToolGroups`.
- Connectivity from `UserInput` to the final goal is checked for multi-agent specifications only —
  `MultiAgentSpecValidatorTest`. No single-spec check exists in this repository;
  `examples/embabel/embabel-examples/check-specs.sh` is an example-tree script, not a build gate.
