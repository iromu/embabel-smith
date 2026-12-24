# spec-format

The agent-spec format contract: the on-disk YAML format the builder emits and the no-code
runtime ingests. A pack is a directory of pure YAML — no compiled code, no build step — and
this module owns every piece of it: the data model, YAML (de)serialization, structural
validation, and the sample specs the format's consumers check against.

It is framework-free: the only compile dependencies are Jackson's databind and YAML
dataformat, with no Embabel and no Spring. Both the producer (builder) and the consumer
(runtime) depend on this module, so the format has exactly one owner and one schema both
sides check against. Staying off the platform keeps the module fully offline-testable — its
tests boot nothing and call no model.

## The pack on disk

```
<pack>/
  manifest.yml          name, version, and optional planner/model/sample-input defaults
  goal.yml              the exported goal — the pack's one callable entry point
  a2ui.yml              optional presentation declaration (flow, bindings, response)
  steps/<name>.yml      one prompt-backed action step per file
  types/<name>.yml      one intermediate pure-data type per file
  tool-groups.yml       optional MCP-backed tool groups, keyed by role
  mcp.json              optional MCP server declarations — the format's one JSON file
  skills/<name>/        optional Agent Skills, each a folder holding a SKILL.md
```

## Format, key by key

Every key the format implements, whether the declaration needs it, the default when it is
absent, what it declares, and an example. ✓ marks a key a valid, functional pack carries;
— marks optional. The checks are well-formedness — type and reference resolution, the
exported goal, prompt binding — not presence, so the markers describe the shape and value
enforcement is the named checks in the reference, not these markers.

### `manifest.yml` — `AgentSpecManifest`

| Key | Req | Default | Declares | Example |
|---|---|---|---|---|
| `name` | ✓ | — | the pack's name | `explainer` |
| `version` | ✓ | — | the pack's version | `1.0.0` |
| `defaultPlanner` | — | runtime's | the pack's planner; a per-run override still wins | `GOAP` |
| `defaultModel` | — | deployment's | the pack-wide model | `my-model` |
| `sampleInput` | — | none | a sample `UserInput` text; the studio's ghost example, no runtime effect | `"Explain GOAP to me"` |

### `goal.yml` — `GoalStepSpec`

| Key | Req | Default | Declares | Example |
|---|---|---|---|---|
| `stepType` | ✓ | — | discriminator; always `goal` | `goal` |
| `name` | ✓ | — | the name a run targets | `explainerComplete` |
| `description` | ✓ | — | what a completed run means | `"A complete explainer has been produced"` |
| `outputTypeName` | ✓ | — | the type a run returns — the goal's output | `com.embabel.agent.spec.model.BackgroundMessage` |
| `export` | ✓ | — | must be `true` — what makes the goal callable | `true` |

### `steps/<name>.yml` — `ActionStepSpec`

Every field is nullable — the format constrains the key set, not the presence of values — so
the markers mark the shape a prompt-backed step carries; `prompt` is the one value check
(`PROMPT_MISSING`), and every type and reference must resolve.

| Key | Req | Default | Declares | Example |
|---|---|---|---|---|
| `stepType` | ✓ | — | discriminator; always `action` | `action` |
| `name` | ✓ | — | the step's name; matches its file `steps/<name>.yml` | `extractTopic` |
| `description` | ✓ | — | what the step does | `"Extract the topic"` |
| `inputTypeNames` | ✓ | `[]` | input types binding the prompt's `{{variables}}`; framework types or `types/` | `[com.embabel.agent.domain.io.UserInput]` |
| `outputTypeName` | ✓ | — | the type the step produces | `TopicBrief` |
| `prompt` | ✓ | — | the Jinja2 template; non-blank, naming at least one declared input | `{{userInput.content}}` |
| `pre` | — | `[]` | condition names gating the step | `[ready]` |
| `post` | — | `[]` | condition names gated after the step | `[verify]` |
| `cost` | — | unset | the step's cost signal to the planner | `100.0` |
| `value` | — | unset | the step's value signal to the planner | `50.0` |
| `canRerun` | — | unset | whether the step may be re-run | `true` |
| `nullable` | — | unset | whether the output may be null | `false` |
| `toolGroups` | — | `[]` | roles this step names for itself | `[math]` |
| `references` | — | `[]` | references the step asks to be in play — a bare name or an inline declaration object (below) | `[repo-notes]` |
| `llm` | — | none | scalar model options for this step's call (below) | `llm: {role: best}` |
| `tools` | — | not written | tool names offered to this step's call; the deploy's tool slot is empty until subagent composition | `[search_web]` |

`llm` carries the scalar subset of upstream's `LlmOptions`; each option is optional and
defaults to the deployment's. The composite `thinking`, the `timeout` duration and the
auto-selection criteria have no scalar form and are not carried.

| Option | Declares | Example |
|---|---|---|
| `model` | the model name | `gpt-4o-mini` |
| `role` | the role the deployment resolves | `best` |
| `temperature` | sampling temperature | `0.2` |
| `frequencyPenalty` | frequency penalty | `0.5` |
| `maxTokens` | the token ceiling | `512` |
| `presencePenalty` | presence penalty | `0.5` |
| `topK` | top-k sampling | `40` |
| `topP` | nucleus sampling | `0.9` |
| `reasoningEffort` | reasoning effort | `low` |

### `types/<name>.yml` — `DynamicTypeDef`

| Key | Req | Default | Declares | Example |
|---|---|---|---|---|
| `name` | ✓ | — | the type's name, referenced by steps and the goal | `TopicBrief` |
| `description` | ✓ | — | what the type carries | `"The extracted topic"` |
| `ownProperties` | ✓ | `[]` | named, typed properties (below) | — |
| `parents` | — | `[]` | parent type names | `[]` |
| `creationPermitted` | — | `true` | whether the platform may construct it; absent means yes | `true` |

Each `ownProperties` entry — `PropertyDef`:

| Key | Req | Default | Declares | Example |
|---|---|---|---|---|
| `name` | ✓ | — | the property's name | `topic` |
| `type` | ✓ | — | `string`, `integer`, `number`, `boolean`, or another type name | `string` |
| `description` | ✓ | — | what the property carries | `"What to explain"` |

### `a2ui.yml` — `Presentation` (optional file)

| Key | Req | Default | Declares | Example |
|---|---|---|---|---|
| `flow` | ✓* | — | the render flow — `detail`, `list`, `compare`, `form`, `timeline` | `form` |
| `bindings` | — | `{}` | binding name to the type the flow presents | `topic: TopicBrief` |
| `response` | — | none | output field to widget (below); the full widget schema is in [`presentation-declaration.md`](../../../docs/concepts/presentation-declaration.md) | `summary: text` |

\* The file is optional — a pack without it renders through the surface's own `detail`
default. When present, `flow` is required. Each `response` entry is a bare widget name —
`text`, `code` or `graph` — or an object adding `kind` (a chart kind, `graph` only: `auto`,
`bar`, `line`, `pie`) and `collapsible`.

### `references` (step key — declarations ride in the step file)

Each entry of a step's `references` is either a bare name — a request for a reference the
pack carries — or a declaration object (`ReferenceSpec`) the runtime constructs:

| Key | Req | Default | Declares | Example |
|---|---|---|---|---|
| `name` | ✓ | — | the name a step's `references` asks for; sanitizes to a tool prefix | `domain-guide` |
| `kind` | ✓ | — | `skills`, `directory`, `document`, `brief` | `directory` |
| `path` | † | — | the backing path; required for the path-backed kinds, absent for the literal `brief` | `references` |
| `scripts` | — | `false` | offer the folder's scripts as tools; `skills` only | `true` |
| `unfolding` | — | `false` | one unfolding-facade tool in place of the whole surface; `skills`/`directory` | `true` |

† required when the kind names a path — `skills`, `directory`, `document`.

The declaration form is needed for every reference the pack does not carry automatically — a
non-skill kind, or a skills folder outside the pack's own `skills/`. A skill under the pack's
own `skills/` needs no declaration; the bare name alone asks for it.

### `tool-groups.yml` (optional file — validated, not written)

| Key | Req | Default | Declares | Example |
|---|---|---|---|---|
| `includes` | — | `{}` | groups keyed by the role they answer (below) | — |
| `excludes` | — | `[]` | suffixes withheld from every declared group | `[dangerous_tool]` |
| `version` | — | `0.1.0` | mirrors upstream's `ToolGroupsProperties.version`; the platform stamps it | `"0.1.0"` |
| `lazyInit` | — | `false` | tools load on first use | `false` |

Each `includes` entry is keyed by the role it answers; the declaration — `ToolGroupDeclaration`:

| Key | Req | Default | Declares | Example |
|---|---|---|---|---|
| *(role)* | ✓ | — | the map key; the role a step names | `search-tools` |
| `description` | — | the role | what the group is for, shown to the model | `"Web search for the pack's steps"` |
| `provider` | — | `embabel` | who offers the group | `brave` |
| `tools` | ✓ | — | tool-name suffixes matched by `endsWith`; at least one | `[search_web]` |

### `mcp.json` (optional file — the format's one JSON; validated, not written)

The root `mcpServers` maps a server name to its declaration — `McpServerDeclaration`:

| Key | Req | Default | Declares | Example |
|---|---|---|---|---|
| *(name)* | ✓ | — | the map key; the name a client calls the server by | `search-web` |
| `type` | ✓ | — | `stdio` (runs a command) or `http` (connects to a URL) | `stdio` |
| `command` | stdio | — | the command to run; required for `stdio` | `npx` |
| `args` | — | `[]` | the command's arguments | `["-y", "..."]` |
| `env` | — | `{}` | environment variables | `{SEARCH_TOKEN: tok}` |
| `url` | http | — | the endpoint; a bare host takes `/mcp`; required for `http` | `https://mcp.example.com/mcp` |
| `headers` | — | `{}` | HTTP headers | `{Authorization: Bearer …}` |
| `enabled` | — | `true` | whether to connect; absent means enabled | `true` |

`cwd` is refused — the runtime's stdio transport has no working-directory knob.

### `skills/<name>/` — not modeled

A folder holding a `SKILL.md` whose front matter declares `name` and `description`. The
validator checks each folder carries a `SKILL.md` and that reference names resolve, but the
model carries no skill record and the writer does not emit the folder.

## Agents-packs

A multi-agent form composes several agent specs in run order: a `process.yml` manifest (the
process name, version, and the agents' names in run order — the filename is frozen on-disk
format) beside one directory per agent. `AgentsPackValidator` checks the cross-agent
hand-offs: goal-name collisions, connectivity from `UserInput`, inputs no agent produces,
and circular dependencies. `DraftQuality` separately classifies a compiled draft's goal
shape read-only — `HEALTHY`, or one of five degenerate verdicts (no goal, void, input echo,
scalar, orphan goal) with the reason.

## YAML I/O

- `AgentSpecWriter` is idempotent: a rewrite clears `steps/` and `types/` first, writes a
  `.gitkeep` when the pack declares no types, and owns `a2ui.yml` — writing it when the pack
  presents and deleting it when the pack does not.
- `AgentSpecReader` reads a directory, or a pack that ships on the classpath
  (`readResource`). The single YAML mapper omits nulls on write and tolerates unknown fields
  on read, so the reader also ingests richer upstream-emitted step files. The model now retains
  a step's `llm` and `tools`; a per-step `export` is honored at deploy but the writer never
  emits it, so a rewrite drops it (an advisory).
- A classpath read that cannot list a directory — a native binary's flat resource set — falls
  back to `embabel-smith.specs.dir` (system property) or `EMBABEL_SMITH_SPECS_DIR` (environment
  variable), then to the directory beside the running program.
- `SampleAgentSpecs` holds the canonical fixtures — the two-step `explainer` and a
  single-step pack — used as well-formed samples wherever the format is checked.

## Validation

`AgentSpecValidator` is the structural gate a source applies before deploying a pack.
`validate(Path)` checks the on-disk pack; `validate(AgentSpec)` runs the semantic checks on an
in-memory one. Coverage:

- **Layout** — `manifest.yml` and `goal.yml` present, `steps/` non-empty, `types/` present.
- **The exported goal** — a pack must expose a goal, and it must declare `export: true`; a
  goal that is not exported is not callable.
- **Type references** — every input, output and presentation binding resolves to a
  framework-provided type (`UserInput`, `SystemInput`, `BackgroundMessage`, `AssistantMessage`)
  or one declared in `types/`.
- **Prompts** — every `{{variable}}` is bound by a declared input, every `{{type.property}}`
  exists on that type, and a step whose prompt interpolates none of its declared inputs is
  refused: the input would never reach the model.
- **Step and goal keys** — an unknown key is an error (the reader ignores it, so it reads as
  configured while doing nothing); a key the upstream reader honors but the writer never emits
  is an advisory (it will not survive a rewrite); an action-only key written on the goal is an
  advisory (inert — a goal contributes no model call of its own).
- **Carried capabilities** — every `skills/` entry is a folder with a `SKILL.md`; every inline
  reference declaration has a kind the runtime can construct, a backing path where the kind
  needs one, `scripts`/`unfolding` only on kinds that offer them, a tool prefix that collides
  with nothing, and a name two steps do not declare differently; a step's declared reference
  resolves to something the pack carries.
- **Presentation** — `a2ui.yml` carries only `flow`, `bindings` and `response`, the flow is
  one the surfaces render, every binding resolves like a type reference, and every response
  field names a widget the surfaces render and a property of the goal's output type.

Findings carry a code, a message, a location and a severity: `ERROR` refuses the pack,
`ADVISORY` reports without refusing. `ValidationResult.isValid()` is the no-errors test, and
the codes are what consumers match on.

## Tests

`mvn -pl modules/spec/spec-format test` — fully offline, nothing booted: sample round-trips
(with and without intermediate types), the writer's directory layout, byte-for-byte golden
fixtures (`golden/full`, `golden/minimal`), classpath reads and the override fallback, each
validator family above, and the draft-quality verdicts.

## What this is not

- It deploys and runs nothing — ingestion, planning and execution are the runtime's, and
  generating a pack is the builder's.
- It maps onto no Embabel types — the consumer maps this pure data onto the platform's spec
  types at deploy time; the format stays independent of any host.
- It does not model `skills/` — it is validated where it appears, but a rewrite states what
  the model carries, and the skill folders have no representation in it. Reference declarations
  are part of the model: they ride in the step files and survive a rewrite.

## Detail

- [`docs/reference/spec-format.md`](../../../docs/reference/spec-format.md) — the full format reference: layout, the eleven invariants, per-file schemas, and every refusal code.
- [`docs/reference/spec-sources.md`](../../../docs/reference/spec-sources.md) — resolving packs from `file:` and `git:` sources.
- [`docs/architecture/modules.md`](../../../docs/architecture/modules.md) — where the module sits between builder, runtime and studio.
