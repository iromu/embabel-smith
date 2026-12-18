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
<pack>/
  manifest.yml          AgentSpecManifest
  goal.yml              GoalStepSpec   (export: true — the callable goal)
  a2ui.yml              Presentation   OPTIONAL — how the surface presents the run
  steps/
    <name>.yml          ActionStepSpec (one file per action)
  types/
    <name>.yml          DynamicTypeDef (intermediate pure-data types)
  references.yml        OPTIONAL — references the pack carries that are not skills,
                        each entry declaring `name`, `kind` and `path`
  tool-groups.yml       OPTIONAL — tool groups the pack declares for the runtime,
                        mirroring upstream's `embabel.agent.platform.tools` properties
  mcp.json              OPTIONAL — MCP servers the pack declares for the runtime, in the
                        community's universal MCP configuration shape
  skills/               OPTIONAL — Agent Skills the pack carries (pure data, no code)
    <name>/SKILL.md     front matter declares `name` and `description`
```

- `types/` may be empty; a `.gitkeep` is written to keep the directory.
- The pack exposes **exactly one** callable goal, and that goal *is* the exported goal.
- `skills/` is optional and adds no requirement elsewhere: a pack carrying none is a complete agent spec.
  Where several agent definitions sit side by side in one folder, a `skills/` directory *beside* them is
  shared by every agent in that folder — the **immediate parent only**, never a chain of ancestors (the
  parent is also the source root when a source points at a folder of packs, so a stray `skills/` higher up
  would be global to every pack under it). Where an agent carries a name the shared folder also carries,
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
| 6 | Every declared reference resolves to something the pack carries — a skill under its own `skills/` (or the folder sharing it), or an entry its `references.yml` declares. |
| 7 | The manifest declares runtime defaults: `name` and `version` required, planner and model optional. |
| 8 | A reference declared in `references.yml` has a kind the runtime can construct, its backing path is present in the pack, its `scripts` and `unfolding` switches appear only on kinds that hand out what they switch, and its name is unique once the platform sanitizes it into a tool prefix — two names collapsing to one prefix is a silent overwrite of one reference's tools, and a name resolving to nothing is a silent skip; neither is discoverable at run time. |
| 9 | A step file carries only keys the format implements. The reader does not fail on an unknown key, so an invented key (a per-step approval, a retry count) reads as a control that was configured while doing nothing. |
| 10 | The optional `tool-groups.yml` carries only keys the format implements, and every group it declares names a role and lists at least one tool — a group that declares nothing registers a role that answers nothing, and an unimplemented key reads as a control that was configured while doing nothing. |
| 11 | The optional `mcp.json` carries only keys the format implements, and every server it declares has a name, a transport the format connects, and that transport's required field — `command` for `stdio`, `url` for `http` — with keys of the other transport refused: a server the runtime cannot build a transport for is a control configured while doing nothing. |

## `manifest.yml` — `AgentSpecManifest`

```yaml
name: explainer
version: 1.0.0
defaultPlanner: GOAP        # optional; per-run planner override still wins
defaultModel: my-model      # optional
sampleInput: "..."          # optional; a realistic sample UserInput text
```

`name` and `version` are required; `defaultPlanner`, `defaultModel` and `sampleInput` are optional.

`sampleInput` is a realistic sample of the `UserInput` text a run of this pack expects — derived from
what the steps consuming `UserInput` ask their prompts. It changes no runtime behaviour; the studio
shows it as the ghost example in the entry point's text box, and the builder generates one whenever a
step consumes `UserInput`.

## `goal.yml` — `GoalStepSpec`

```yaml
stepType: goal
name: explainerComplete
description: "A complete explainer has been produced for the user"
outputTypeName: com.embabel.agent.spec.model.BackgroundMessage
export: true                # REQUIRED — this is what makes the goal callable
```

A goal that is not exported is not callable and is invalid as an agent spec goal. `outputTypeName` is the
type the runtime returns for a run (the "goal output"). A `presentation:` key written here is not a format
key — the declaration lives in the pack's `a2ui.yml` — and is refused as `UNKNOWN_STEP_KEY`. A
`references:` key written here is inert — upstream's `GoalSpec` carries no such field and a goal
contributes no model call of its own — so the declaration is ignored, the pack validates, and
`REFERENCES_INERT_ON_GOAL` is recorded. Only action steps reference.

## `a2ui.yml` — `Presentation` (optional)

```yaml
flow: form                 # one of the flows the system owns: detail, list, compare, form, timeline
bindings:                   # optional — binding name to a type the flow presents
  topic: TopicBrief
```

The pack's presentation declaration: the flow that renders its run, and the bindings naming the pack's
data the flow presents. The file is optional — a pack without it is valid, and the surface renders it
through its own default, the `detail` flow. The full schema, with every field, its allowed values and the
codes that refuse it, is in [`presentation-declaration.md`](../concepts/presentation-declaration.md).

## `tool-groups.yml` — `PackToolGroups` (optional)

```yaml
includes:
  search-tools:                     # the role the group answers
    description: "Web search for the pack's steps"
    provider: "brave"               # optional; defaults to embabel
    tools:                          # tool-name suffixes, matched by endsWith
      - search_web
      - fetch_page
excludes:                           # optional — suffixes withheld from every declared group
  - dangerous_tool
version: "0.1.0"                    # optional
lazyInit: false                     # optional
```

The pack's tool-group declaration, mirroring upstream's own `embabel.agent.platform.tools`
properties (`ToolGroupsProperties`): one MCP-backed group per declared role, its tools the boot's
MCP clients' names ending in a declared suffix. The file is optional — a pack without it declares
nothing, and a pack with it adds its groups to whatever the boot already resolves: the runtime
registers the declared groups at boot (`PackToolGroupsAutoConfiguration`) through the platform
resolver's provider channel, the same channel upstream's properties travel. Where a boot has no
MCP clients configured, a declared group still answers its role, offering nothing.

- `excludes` withholds suffixes from every group the file declares — upstream declares the key
  and never applies it, so honoring it is the runtime's own reading.
- `AgentSpecValidator` reads the file straight off disk, and `AgentSpecWriter` does not emit it
  (check 13 — advisory): a studio save or builder repair ships the pack with its declared groups
  gone, as with `references.yml`.

## `mcp.json` — `PackMcpServers` (optional)

```json
{
  "mcpServers": {
    "search-web": {
      "type": "stdio",
      "command": "npx",
      "args": ["-y", "@modelcontextprotocol/server-search"],
      "env": { "SEARCH_TOKEN": "tok" },
      "enabled": true
    },
    "remote-server": {
      "type": "http",
      "url": "https://mcp.example.com/mcp",
      "headers": { "Authorization": "Bearer token" }
    }
  }
}
```

The pack's MCP server declaration, in the shape of the community's universal MCP configuration
proposal: a root `mcpServers` mapping — the key the majority of MCP clients already use — to one
declaration per server. A server declares a transport, `stdio` running a command or `http`
connecting to a URL, with that transport's fields (`command`, `args`, `env` or `url`, `headers`)
and `enabled`, absent of which means enabled. The file is optional — a pack without it declares
nothing, and a pack with it brings its servers up at boot (`PackMcpServersAutoConfiguration`) as
transports on the same channel the starter's own transport auto-configurations feed, so every
client the boot builds from them is initialized, closed and consumed exactly like a
property-configured one. Where a boot's properties already wire a server, the declaration adds a
second client rather than displacing it; a server declared `enabled: false` is left alone.

- It is the format's one JSON file: `Json` owns its single `ObjectMapper`, as `Yaml` does for the
  YAML files.
- `cwd`, which the community proposal carries, is refused: the runtime's stdio transport takes
  command, args and env and has no working-directory knob, so the key would read as a control
  configured while doing nothing — the one failure mode the format's invariants exist to prevent.
- An http server's `url` is the endpoint the client connects to; a URL carrying its own path is
  honoured as written, a bare host taking the streamable-HTTP default `/mcp`.
- `AgentSpecValidator` reads the file straight off disk, and `AgentSpecWriter` does not emit it
  (check 15 — advisory): a studio save or builder repair ships the pack with its declared servers
  gone, as with `references.yml` and `tool-groups.yml`.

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
| `pre`, `post` | names must resolve | lists of condition names |
| `cost`, `value` | none | |
| `canRerun`, `nullable` | none | |
| `toolGroups` | none | roles this step names for itself |
| `references` | names must resolve | `DANGLING_REFERENCE`; see below |

### References

`references` is Embabel's own step-spec key. Each entry is the **declared name** of something the pack
carries — a skill under its own `skills/` (or the folder sharing it), or an entry of its `references.yml`.

- It is a *request* for that capability, not a grant of reach: it adds no trust claim, and it is **not** a
  tool group — the tier gate still applies to whatever the step may call.
- A step declaring none is offered nothing from the pack's skills, whatever the pack carries.

```yaml
references:             # OPTIONAL — what this step asks to be in play
  - repo-notes
```

A carried reference that is not a skill folder is declared in `references.yml` and named by the same key:

```yaml
# references.yml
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
| `brief` | a document's content held in memory rather than read at call time | refused | refused |

- Only those four kinds are accepted. Each names a platform reference type, so neither a property nor this
  file can nominate a class.
- `scripts: true` offers the folder's scripts as callable tools. Absent means `false` — the reading shape:
  `activate`, `listResources`, `readResource`, no script tool. One pack wanting a step that reads a skill and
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
- `AgentSpecValidator` reads `references.yml` straight off disk, and `AgentSpecWriter` does not emit it (see
  check 10).
- A deploy constructs all four kinds: `PackReferences` switches over the four literals and each arm calls a
  platform constructor — `skills` becomes a `Skills` container by the route `PackSkills` takes for the pack's
  own `skills/`, `directory` a `LocalDirectory` whose tools are offered under the declared name, `document` a
  `SpringResource` over the file, `brief` a `LiteralText`.

### Prompt references

The `prompt` is a Jinja2 template. A reference `{{var}}` or `{{var.prop}}` must be **bound by one of that
action's declared `inputTypeNames`**, where `var` is the decapitalized short name of the input type:

- input type `UserInput` → `{{userInput}}` or `{{userInput.content}}`
- input type `TopicBrief` → `{{topicBrief.topic}}`, `{{topicBrief.audience}}`, …

If `var.prop` is used and the input type is a declared dynamic type, `prop` must be one of that type's
`ownProperties`. Framework I/O types (`UserInput`, `SystemInput`, `BackgroundMessage`, `AssistantMessage`)
are always available and need not be declared in `types/`.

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

## Validation (the group-1 checks)

`AgentSpecValidator` checks, in order:

| # | Check |
| --- | --- |
| 1 | **Layout** — `manifest.yml`, `goal.yml`, a non-empty `steps/`, a `types/` directory all present. |
| 2 | **Exported goal** — exactly one goal, and it is `export: true`. |
| 3 | **Prompt references resolve** — every `{{var}}`/`{{var.prop}}` in a step's prompt is bound by one of that step's declared input types, and `prop` exists when the type is a dynamic type. |
| 4 | **Type references resolve** — every input/output type name used by the goal or any step is framework-provided or declared in `types/`. |
| 5 | **A declared input reaches the prompt** — a prompt renders as a literal template, so an input the prompt never names is only a blackboard binding: never sent to the model, and the step answers every distinct request with the same call. Fires only when *none* of the declared inputs is named, so a step ignoring one of several validates and a step declaring none is out of scope; a step with no prompt is already check 3. |
| 6 | **Skill folders are skills** — nothing fires when `skills/` is absent; beneath it, a folder with no `SKILL.md` is reported *by name* as a skill the pack does not carry, not skipped. The skill a reference names is the name its `SKILL.md` front matter declares; the folder name answers only when the file declares none. |
| 7 | **Declared references resolve** — every `references` entry names a skill the pack's own `skills/` or the immediate parent's `skills/` carries, or a reference its `references.yml` declares; one issue per declaring step. Upstream resolves an unmatched name with a silent `map.get`/null skip, so the name is offered to no model and the run answers as though the capability never existed. |
| 8 | **A declared reference is buildable** — the kind is one of `skills`, `directory`, `document`, `brief`; a path-backed kind has a path, and that path exists in the pack in the shape the kind needs (a `document` a file, the others a directory); and a name is usable as a tool prefix and unique, once sanitized, among the other declared names and the skill names the pack already answers to. A name written on a goal rather than a step is *advisory* (`GoalSpec` has no references field). |
| 9 | **Step keys are keys the format has** — each step file and `goal.yml` is also read as written, since the runtime stages them verbatim and the reader ignores what it does not know. A key nothing in the format implements is named and refuses the pack. A key upstream implements but `AgentSpecWriter` never emits (`llm`, `tools`, `export`) is *advisory*: it honors at deploy and is lost at the next save. An action-only key in `goal.yml` is *advisory* too, under its own code, for the reason in check 8. |
| 10 | **A references file survives a deploy, not a rewrite** — *advisory*, and it fires on every pack carrying the file. The writer emits `manifest.yml`, `goal.yml`, the optional `a2ui.yml`, `steps/` and `types/` and has no representation for `references.yml`, so a studio save or builder repair ships the pack with that file and the references it declares gone. The format deliberately gives the writer no passthrough, so the loss is said out loud instead of prevented. |
| 11 | **A presentation declaration is the system's** — the pack's `a2ui.yml` names a flow the system owns (`PRESENTATION_UNKNOWN_FLOW`), every binding resolves like a prompt variable (`PRESENTATION_DANGLING_BINDING`), and the file carries `flow` and `bindings` only (`PRESENTATION_UNKNOWN_KEY` — an unknown key would be databound away in silence while the declaration still took effect). The file *is* the declaration — one per pack, no count to check — and a `presentation` key written anywhere else is a key the format does not implement, refused as `UNKNOWN_STEP_KEY` under check 9. |
| 12 | **A tool-group declaration is what the runtime registers** — the optional `tool-groups.yml` carries only the keys the format implements (`TOOL_GROUPS_UNKNOWN_KEY`), every declared group names a role (`TOOL_GROUPS_GROUP_UNNAMED`) and lists at least one tool (`TOOL_GROUPS_NO_TOOLS`), and every value has the shape the runtime registers groups from (`TOOL_GROUPS_MALFORMED`). A group that declares nothing would answer its role with nothing for a step to call, the failure mode checks 8 and 9 exist to prevent. |
| 13 | **A tool-groups file survives a deploy, not a rewrite** — *advisory*, and it fires on every pack carrying the file, exactly as check 10 does for `references.yml`: the writer has no representation for it, so a studio save or builder repair ships the pack with its declared groups gone. |
| 14 | **An MCP declaration is what the runtime connects** — the optional `mcp.json` carries only the keys the format implements (`MCP_SERVERS_UNKNOWN_KEY`), every declared server has a name (`MCP_SERVERS_SERVER_UNNAMED`), a transport the format connects (`MCP_SERVERS_UNKNOWN_TYPE`) and that transport's required field — `command` for `stdio` (`MCP_SERVERS_NO_COMMAND`), `url` for `http` (`MCP_SERVERS_NO_URL`) — with keys of the other transport refused and every value shaped as the runtime builds transports from (`MCP_SERVERS_MALFORMED`). A server the runtime cannot build a transport for is a control configured while doing nothing, the failure mode checks 8 and 9 exist to prevent. |
| 15 | **An MCP file survives a deploy, not a rewrite** — *advisory*, and it fires on every pack carrying the file, exactly as check 13 does for `tool-groups.yml`: the writer has no representation for it, so a studio save or builder repair ships the pack with its declared servers gone. |

Issue codes — every one is a refusal, making the pack undeployable, except the six marked *advisory*:
`LAYOUT_MISSING_MANIFEST`, `LAYOUT_MISSING_GOAL`, `LAYOUT_MISSING_STEPS`, `LAYOUT_EMPTY_STEPS`,
`LAYOUT_MISSING_TYPES`, `SKILL_MISSING_DEFINITION`, `GOAL_MISSING`, `GOAL_NOT_EXPORTED`, `DANGLING_TYPE_REF`,
`DANGLING_REFERENCE`, `PROMPT_MISSING`, `PROMPT_UNDECLARED_INPUT`, `PROMPT_UNKNOWN_PROPERTY`,
`PROMPT_IGNORES_DECLARED_INPUT`, `REFERENCE_UNKNOWN_KIND`, `REFERENCE_MISSING_PATH`,
`REFERENCE_SCRIPTS_UNSUPPORTED`, `REFERENCE_UNFOLDING_UNSUPPORTED`, `REFERENCE_UNUSABLE_NAME`,
`REFERENCE_PREFIX_COLLISION`, `REFERENCE_UNNAMED`, `UNKNOWN_STEP_KEY`, `PRESENTATION_UNKNOWN_FLOW`,
`PRESENTATION_UNKNOWN_KEY`, `PRESENTATION_DANGLING_BINDING`, `TOOL_GROUPS_UNKNOWN_KEY`,
`TOOL_GROUPS_MALFORMED`, `TOOL_GROUPS_GROUP_UNNAMED`, `TOOL_GROUPS_NO_TOOLS`,
`MCP_SERVERS_UNKNOWN_KEY`, `MCP_SERVERS_MALFORMED`, `MCP_SERVERS_UNKNOWN_TYPE`,
`MCP_SERVERS_NO_COMMAND`, `MCP_SERVERS_NO_URL`, `MCP_SERVERS_SERVER_UNNAMED`,
`PARSE_ERROR`. Advisory —
`REFERENCES_INERT_ON_GOAL`, `KEY_INERT_ON_GOAL`, `KEY_NOT_PRESERVED_ON_REWRITE`,
`REFERENCES_FILE_NOT_PRESERVED_ON_REWRITE`, `TOOL_GROUPS_FILE_NOT_PRESERVED_ON_REWRITE`,
`MCP_FILE_NOT_PRESERVED_ON_REWRITE`.

`isValid()` means *no error finding*, not *no finding*: a pack carrying an advisory code validates and deploys,
and the advisory is where a declaration that will be ignored — or lost at the next rewrite — is recorded. A
report that a pack is valid still shows its advisories.

## Mapping to Embabel (the runtime seam)

- `DynamicTypeDef` → Embabel `DynamicType` (own-properties → `ValuePropertyDefinition`).
- `ActionStepSpec` / `GoalStepSpec` → Embabel `PromptedActionSpec` / `GoalSpec`, ingested via
  `YmlStepSpecRepository` + `StepSpecAgentScopeBuilder.deploy()` (no compilation).
- `PackToolGroups` → one `McpToolGroup` per declared role, registered at boot by
  `PackToolGroupsAutoConfiguration` through the platform resolver's `List<ToolGroup>` provider
  channel — the same channel upstream's `ToolGroupsProperties` travels.
- `PackMcpServers` → one transport per declared server (`StdioClientTransport` for `stdio`,
  `HttpClientStreamableHttpTransport` for `http`), registered at boot by
  `PackMcpServersAutoConfiguration` as a `List<NamedClientMcpTransport>` bean — the same channel
  the starter's own transport auto-configurations feed, so the boot's client pipeline builds,
  initializes and closes clients for them exactly as it does for property-configured servers.
- The exported goal's `outputTypeName` is the type the runtime returns for a run.

Ingestion path: `poc-1-no-code-runtime`. Emission path: `poc-3-builder-agent`.

## Process specs (agents-pack)

An **agents-pack** is a manifest over several agent specs, written in the *process spec* format:
`AgentsPack` is an `AgentsPackManifest` plus a list of `AgentSpec`s. It is written as `process.yml` beside its
member packs, and the reader locates the manifest and then every immediate subdirectory carrying a
`manifest.yml`.

```
<process>/
  process.yml           AgentsPackManifest — keys `process`, `version`, `agents` (member pack names in run order)
  <member-a>/           a complete agent spec, format unchanged
  <member-b>/           a complete agent spec
```

The manifest records the **run order explicitly**: pack directories sort alphabetically, so an order inferred
from the filesystem would not be the order the model produced — an agents-pack whose members are named
`analysis` and `zeta` would run backwards.

`AgentsPackValidator` checks the hand-offs no single pack can see — input producer coverage across the whole
pack, goal uniqueness across members, connectivity from `UserInput` to the final goal, cycle detection — and
re-checks per-member basics (each member exports a goal, has steps, produces its own goal output). An
agents-pack that fails is never stored; a stored one is something someone could ingest. The builder's
repair pass is reorder-only: [`builder.md`](../architecture/builder.md) §Agents-pack output.

## What the format cannot express

A spec step is one prompt turning its declared input types into one output type. A capability
outside that shape has no key, and inventing one refuses the pack (`UNKNOWN_STEP_KEY`, check 9), so
the gap is recorded outside the pack rather than papered over inside it. Converting the
[`embabel-agent-examples`](https://github.com/embabel/embabel-agent-examples) corpus
(`examples/embabel/embabel-examples/`) into packs exercised every one of these limits on real code.

| Construct in annotated code | Why there is no form |
| --- | --- |
| A deterministic action — a service call, an HTTP request, a computed value | Every step is prompt-backed. Folding the lookup into a neighbouring prompt substitutes a model's guess for the service's answer, which is a different capability, not a loss. |
| `Subagent.ofClass(…)` / `Subagent.byName(…)` | Composition lives in the planner and in `OperationContext`, not in a step. `toolGroups` names a registered *role*, and `tools:` is never emitted, so an agent cannot become another's tool. |
| `@Condition`, and conditions a builder computes | `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()`. Writing the name into `pre` is worse than omitting it: `pre` holds names nothing resolves here, so the pack looks gated and is not. |
| A planner choice | The spec model carries no planner field. `manifest.defaultPlanner` is resolved by `PlannerType.valueOf`, so all four upstream names parse — and `DefaultPlannerFactory` maps `SUPERVISOR` to `AStarGoapPlanner`, so naming one changes nothing. `UTILITY` is declared `needsGoals = false`, while a pack's whole callable surface is its exported goal. |
| Fan-out and stopping rules — `aggregate`, `parallelMap`, `ConsensusBuilder`, `withMaxIterations`, `withScoreThreshold` | One prompt per step, and no key for an iteration bound or a score threshold. `canRerun` makes a step re-runnable; it neither bounds the loop nor keeps the best attempt. |
| `@Export(remote = true)`, its tool name, and its starting input types | The emitted `GoalSpec` exports locally from `UserInput`. A goal that took a domain argument has no equivalent entry point. |
| `@SecureAgentTool("hasAuthority(…)")` | An authorization predicate has nowhere to go, so a converted pack is the unsecured version of the agent. |
| `@Tool` / `@LlmTool` methods, `withToolObject(…)` | A tool is code. A role cannot stand in for a method — the core roles are `web`, `math`, `maps`, `github`, `browser_automation` — and no key binds an instance to a call. |
| Per-step `LlmOptions`, and `@ConfigurationProperties` values interpolated into prompts | `manifest.defaultModel` is pack-wide and the step-level `llm` key is inert (check 9), so per-call models, effort, temperature and settings become literals. |
| A second `@AchievesGoal` on one agent class | Check 2 allows one exported goal per pack. |
| A record property whose type is another record | The generated schema supports flat own-properties, so the nested value flattens to a `string`. |

**A valid pack can have no plan.** The checks above are well-formedness: layout, export, resolution,
prompt binding. Nothing in `AgentSpecValidator` asks whether the pack's own steps can carry
`UserInput` to the goal's output — connectivity from `UserInput` to the final goal is an
`AgentsPackValidator` check, and it runs across an agents-pack's members, not inside a single pack.
So a pack that dropped a deterministic producer validates, deploys, and then has no path to plan:
the failure surfaces at plan time, not as a finding. This is the most common reason a converted pack
does not run, and it always traces to a type that enters from outside the pack — a domain-typed
exported goal, a repository lookup, or an HTTP call — which is the entry-type row above.

`examples/embabel/embabel-examples/check-specs.sh` closes the gap for the converted corpus: it
runs the validator and adds a forward reachability pass, per pack and per folder. The folder pass
matters because planning is source-wide — a folder of definitions plans as a unit even when no
member plans alone, which is how `agent-specs/skill-first-agent` is designed.

## Evidence

- Layout, goal export, prompt/type resolution, declared-input check — `AgentSpecValidatorTest`,
  `AgentSpecRoundTripTest`, `CheckedInAgentSpecsValidateTest`.
- `references.yml` kinds, `scripts`/`unfolding` refusals, name and prefix rules — `AgentSpecPackReferenceTest`.
- Skill-folder and skill-name resolution — `AgentSpecSkillReferenceTest`.
- Unknown step keys and inert keys — `AgentSpecStepKeyTest`.
- The presentation declaration — `AgentSpecPresentationTest`, and the schema page it pins —
  [`presentation-declaration.md`](../concepts/presentation-declaration.md).
- `tool-groups.yml` declaration checks — `AgentSpecToolGroupsTest`; boot registration of a declared
  group — `ResolvedToolGroupsIT`.
- `mcp.json` declaration checks — `AgentSpecMcpJsonTest`; boot wiring of a declared server —
  `DeclaredMcpServersIT`.
- Agents-pack checks and round-trip — `AgentsPackValidatorTest`, `AgentsPackRoundTripTest`.
- Check 5's motivation — POC 27's outer loop: its `detect` step interpolated no input, so six frozen tasks sent
  six byte-identical requests and no score could separate two candidates —
  [`../research/04-poc-run-results.md`](../research/04-poc-run-results.md) §7.5.
- Ingestion with zero compilation — `poc-1-no-code-runtime`; emission — `poc-3-builder-agent`; format itself —
  `poc-4-agent-spec-format`.
- What the format cannot express — the 15 packs under `examples/embabel/embabel-examples/`,
  converted from `embabel-agent-examples` at `311ec52`, each with a blueprint listing its losses by
  source line.
  Upstream claims in that section: the exported goal's `local`/`UserInput` starting type and
  `conditions = emptySet()` are upstream `GoalSpec.emit` and `StepSpecAgentScopeBuilder`
  (embabel-agent-spec); `SUPERVISOR` → `AStarGoapPlanner` is upstream `DefaultPlannerFactory`; the
  core tool-group role names are upstream `CoreToolGroups`.
- Connectivity from `UserInput` to the final goal is checked for agents-packs only —
  `AgentsPackValidatorTest`. No single-pack check exists in this repository;
  `examples/embabel/embabel-examples/check-specs.sh` is an example-tree script, not a build gate.
