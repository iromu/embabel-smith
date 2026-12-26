---
title: "The agent-spec data model"
type: "entity"
status: "active"
language: "default"
source_paths:
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/AgentSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/AgentsPack.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/AgentsPackManifest.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/io/AgentSpecReader.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/io/AgentSpecWriter.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/io/SpecFolders.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/io/AgentsPackReader.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/io/AgentsPackWriter.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/AgentsPackValidator.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/AgentSpecValidator.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/ValidationIssue.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/validation/ValidationResult.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/ActionStepSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/LlmSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/SubagentSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/FormStepSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/Presentation.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/ResponseWidget.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/GoalStepSpec.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/PackToolGroups.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/ToolGroupDeclaration.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/PackMcpServers.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/McpServerDeclaration.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/io/Json.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/samples/SampleAgentSpecs.java"
  - "modules/spec/spec-format/src/test/java/org/iromu/embabel/smith/specformat/io/AgentSpecWriterGoldenTest.java"
  - "modules/spec/spec-format/src/test/resources/golden/full/manifest.yml"
  - "modules/spec/spec-format/src/test/resources/golden/minimal/manifest.yml"
updated_at: "2026-12-25"
---

# The agent-spec data model

`spec-format` is the **format owner** (design D3). It holds the agent spec data model, the YAML
I/O, and validation — and it is **framework-free** (no Embabel or Spring imports), so it is fully
offline-testable. Both the builder (producer) and the runtime (consumer) depend on it, so the
format has exactly one owner and both sides are checked against the same schema. The on-disk shape
is documented in [[agent-spec-format]].

## The model records (`org.iromu.embabel.smith.specformat.model`)

All are Java `record`s annotated for Jackson YAML (de)serialization:

- **`AgentSpec`** — the aggregate: `manifest` + `goal` + `presentation` + `steps` + `formSteps` +
  `types`. `presentation` is the pack's optional `a2ui.yml` declaration, `null` when the pack declares
  none; `formSteps` is the pack's optional list of form steps (below); a convenience constructor keeps
  call sites that declare neither compiling. This is the *in-memory* form of the directory; it is not
  itself serialized to one YAML file. Convenience accessors: `name()`, `version()`,
  `goalOutputType()` (the exported goal's output type), `step(name)`, `type(name)`.
- **`Presentation`** — the `a2ui.yml` declaration itself: `flow`, `bindings` and `response`
  (a `ResponseWidget` per declared output field, kept in declaration order); a two-argument
  convenience constructor keeps call sites that declare no response mapping compiling
  (`Presentation.java:21,29`). **`ResponseWidget`** — `widget` (required), chart `kind`,
  `collapsible` (`ResponseWidget.java:31`); a bare YAML string names the widget alone, the object
  form adds the other two, and an unknown key fails the parse rather than dropping the declaration.
- **`AgentSpecManifest`** — `name`, `version`, optional `defaultPlanner`, `defaultModel`,
  `sampleInput` (a realistic sample `UserInput` text; a studio ghost example, not runtime behaviour).
- **`GoalStepSpec`** — `stepType` (always `"goal"`), `name`, `description`, `outputTypeName`,
  `export`, plus the smith export declarations `remote`, `exportName` and `startingInputTypeNames`
  (upstream's own `GoalSpec` carries the first five and nothing else; the three declarations are
  implemented by the runtime's smith goal step type, so a goal carrying one of them stages under it).
  `isExported()` is `true` only when `export` is `Boolean.TRUE`, and it is `@JsonIgnore` — a derived
  getter, so the YAML carries `export` alone and the getter never appears as a second field in a
  written pack.
- **`ActionStepSpec`** — `stepType` (always `"action"`), `name`, `description`,
  `inputTypeNames`, `outputTypeName`, `prompt`, plus nullable `pre`, `post`, `cost`, `value`,
  `canRerun`, `nullable`, `toolGroups`, `references`, `llm`, `tools` and `subagents`. The last three
  arrived with the handoff-gap wave: `llm` is an `LlmSpec` (the scalar subset of upstream's options —
  model, role, temperature, the penalty family, maxTokens, topK/topP, reasoningEffort), `tools` a list
  of names the deploy must offer under, `subagents` a list of `SubagentSpec` (`name`, optional
  `consuming`). `tools` and `subagents` stay null when undeclared so the writer omits them and a pack
  without the keys round-trips byte-identically. A fourteen-argument constructor is retained for call
  sites predating the references component.
- **`FormStepSpec`** — `stepType` (always `"form"`), `name`, `description`, `instruction`,
  `outputTypeName`: a smith kind the upstream reader does not know, so its declared key set is also
  its upstream set. It declares an instruction, not a prompt, and rides in `steps/` beside the action
  steps ([[agent-spec-format]] §Form steps).
- **`DynamicTypeDef`** — `name`, `description`, `ownProperties`, `parents`, `creationPermitted`.
  `isCreationPermitted()` defaults to `true`; `hasProperty(name)` checks `ownProperties`.
- **`PropertyDef`** — a named, typed own-property: `name`, `type`, `description`.

A compact constructor in each record normalizes null lists to empty immutable lists, so downstream
code never sees null collections.

Four records sit **beside** the aggregate rather than in it: `PackToolGroups` (`includes` — a map of
role to `ToolGroupDeclaration` (`description`, `provider`, `tools`), plus `excludes`, `version`,
`lazyInit`) and `PackMcpServers` (a map of server name to `McpServerDeclaration` (`type`, `command`,
`args`, `env`, `url`, `headers`, `enabled`)) — the optional `tool-groups.yml` and `mcp.json`
declarations ([[agent-spec-format]]). Neither has a home in `AgentSpec`: the validator and the boot's
autoconfigurations read them straight off disk, and the writer never emits them.

## YAML I/O (`org.iromu.embabel.smith.specformat.io`)

- **`AgentSpecReader.read(Path)`** — reads `manifest.yml`, `goal.yml`, the optional `a2ui.yml`,
  every `steps/*.yml`, and every `types/*.yml` into a `AgentSpec`. Non-YAML files (e.g. the
  `.gitkeep` in an empty `types/`) are ignored. Files are read in sorted order for determinism.
- **`AgentSpecWriter.write(AgentSpec, Path)`** — writes the directory back out, one file per step
  and type, and the pack's `a2ui.yml` when it carries a presentation declaration — deleting that
  file when it carries none, so a rewrite never resurrects a dropped declaration. It is
  **idempotent**: before writing it clears stale files from `steps/` and `types/`,
  so re-writing the same directory never leaves a leftover file (this fixed a `FileAlreadyExists`
  on `types/.gitkeep` across re-writes). If `types/` is empty it still creates the directory with a
  `.gitkeep` so the layout is complete. The writer's own output is a pinned contract:
  `AgentSpecWriterGoldenTest` compares its bytes against the `golden/full` and `golden/minimal`
  fixtures under the test resources, so any drift in quoting, key order, inclusion policy or layout
  fails the build.
- **`Yaml.mapper()`** — the single shared `ObjectMapper` (Jackson YAML). Configured to **omit null
  fields on write** and to **tolerate unknown fields on read**, so the reader can also ingest
  richer Embabel-emitted step files that carry extra fields the pure model doesn't retain.
- **`Json.mapper()`** — the same configured `ObjectMapper` for the format's one JSON file,
  `mcp.json`. The validator reads the declaration files as plain maps (the unknown-key check needs
  keys the databind layer would drop), while the boot's autoconfigurations bind them to the records.
- **`SpecFolders.classpath(resourcePath)`** — turns a pack that ships as a classpath directory (e.g.
  `specs/builder-single-spec`) into a listable `Path`, which is what `AgentSpecReader.read(Path)`
  needs: the class directory itself when classes are exploded, a cached temporary copy when they sit
  inside a jar. A native image cannot list a classpath directory, so there the lookup falls back to a
  directory named by `embabel-smith.specs.dir` / `EMBABEL_SMITH_SPECS_DIR` and then to the `specs/` folder beside the
  running program — in that order, so a run that can list its own classpath never consults either.
  `AgentSpecReader.readResource(String)` is the reader's use of it.

## The agents-pack aggregate (`AgentsPack`)

Added for the builder's second candidate, and still format-only — the composition semantics live in
the runtime ([[spec-composer]]), the build-time use in [[two-candidate-build]].

- **`AgentsPack`** — `manifest` + `agents` (a `List<AgentSpec>` **in run order**). Accessors:
  `process()`, `version()`, `totalSteps()`, `finalOutputType()`, and `withAgents(reordered)` for the
  cycle repair's reordered copy. `AgentsPack.single(name, agent)` wraps one pack.
- **`AgentsPackManifest`** — `process`, `version`, and the agents' **pack names in run order**. The
  ordered names are the point: packs live one per directory and a directory listing is alphabetical,
  so the order that wires the agents together has to be recorded, not inferred.
- **`AgentsPackWriter.write(process, dir)`** — writes `process.yml` (the manifest) plus one
  agent-spec directory per agent, via the shared `AgentSpecWriter`. That layout is what makes a
  published agents-pack directly ingestible: a source scanning for packs finds every agent of it.
- **`AgentsPackReader.read(dir)`** — reads `process.yml` and every immediate subdirectory holding a
  `manifest.yml`, returning the agents in the manifest's run order rather than the listing's.
- **`AgentsPackValidator`** — the cross-agent check no single-pack validator can make (exported goal,
  goal produced by the agent's own steps, connected from `UserInput` to the final goal, every step
  input fed, unique goal names, no cycle), matching type names by **short name**. Its
  `AgentsPackValidationResult` also carries `sharedTypes`, `connected` and the `cycle` the repair has to
  break.

## Validation severity and the reference checks

`AgentSpecValidator` is the single-pack validator, and its issues now carry a `Severity` — `ERROR` or
`ADVISORY` (`validation/ValidationIssue.java:18`, the `advisory` factory at `:59`, `isError()` at
`:67`). `ValidationResult` follows: an advisory is reported without failing the pack, so a check that
names a smell rather than a break no longer blocks a build.

Several of its check families cover the pack's carried surface: `checkSkillFolders`
(`AgentSpecValidator.java:357`) on the skills the pack ships, `checkPackReferences` (`:457`) with
`checkReferenceDeclaration` (`:499`) on the inline `references:` declarations the steps carry —
including that each names a kind the runtime can actually construct from a path, which is `skills`,
`directory`, `document` or `brief` (`REFERENCE_UNKNOWN_KIND`, `:515`) — and `checkStepFileKeys`
(`:895`) on the step files' own keys. A family validates the optional `a2ui.yml` declaration
itself — file keys (`:195`), flow (`:171`), widget (`:179`) and chart kind (`:187`). Two more
families cover the declaration files: `checkPackToolGroups` (`:627`) and `checkPackMcpJson` (`:756`)
on their contents, each paired with a preservation advisory (`:734`, `:883`). These are the checks a
runtime that silently served nothing would never surface, which is why they sit on the format side.

## Canonical samples (`SampleAgentSpecs`)

`SampleAgentSpecs` is part of the shared contract, used by `spec-format`'s own tests and by the
POCs as well-formed fixtures, so every module is checked against the same sample:

- `explainer()` — the two-step spec:
  `UserInput → extractTopic → TopicBrief → writeExplainer → BackgroundMessage`. This is the same
  pack as `agent-specs/explainer/` — see [[sample-explainer]].
- `singleStep()` — a one-step spec with **no** intermediate types, used to test the empty
  `types/` round-trip.

The round-trip guarantee (write then read back losslessly) is covered by
`modules/spec/spec-format/src/test/java/org/iromu/embabel/smith/specformat/io/AgentSpecRoundTripTest.java`.
