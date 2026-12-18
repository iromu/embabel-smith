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
  a2ui.yml              optional presentation declaration (flow + bindings)
  steps/<name>.yml      one prompt-backed action step per file
  types/<name>.yml      one intermediate pure-data type per file
  references.yml        optional non-skill references the pack carries
  skills/<name>/        optional Agent Skills, each a folder holding a SKILL.md
```

| File | Record | Declares |
|---|---|---|
| `manifest.yml` | `AgentSpecManifest` | `name`, `version` (required); `defaultPlanner`, `defaultModel`, `sampleInput` (optional) |
| `goal.yml` | `GoalStepSpec` | the goal's `name`, `description`, `outputTypeName`, and `export: true` — what makes it callable |
| `steps/<name>.yml` | `ActionStepSpec` | `inputTypeNames`, `outputTypeName`, `prompt`, `pre`/`post`, `cost`/`value`, `canRerun`, `nullable`, `toolGroups`, `references` |
| `types/<name>.yml` | `DynamicTypeDef` | `name`, `description`, `ownProperties`, `parents`, `creationPermitted` — pure data, never a compiled JVM class |
| `a2ui.yml` | `Presentation` | the render `flow` (one of `detail`, `list`, `compare`, `form`, `timeline`) and the `bindings` naming the pack's data |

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
  on read, so the reader also ingests richer upstream-emitted step files (per-step `llm`,
  `tools`, `export`) that the model does not retain.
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
- **Carried capabilities** — every `skills/` entry is a folder with a `SKILL.md`; every
  `references.yml` entry has a kind the runtime can construct, a backing path where the kind
  needs one, `scripts`/`unfolding` only on kinds that offer them, and a tool prefix that
  collides with nothing; a step's declared reference resolves to something the pack carries.
- **Presentation** — `a2ui.yml` carries only `flow` and `bindings`, the flow is one the
  surfaces render, and every binding resolves like a type reference.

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
- It does not model `references.yml` or `skills/` — both are validated where they appear, but
  a rewrite states what the model carries, and `references.yml` has no representation in it
  (the writer drops it, with an advisory saying so).

## Detail

- [`docs/reference/spec-format.md`](../../../docs/reference/spec-format.md) — the full format reference: layout, the eleven invariants, per-file schemas, and every refusal code.
- [`docs/reference/spec-sources.md`](../../../docs/reference/spec-sources.md) — resolving packs from `file:` and `git:` sources.
- [`docs/architecture/modules.md`](../../../docs/architecture/modules.md) — where the module sits between builder, runtime and studio.
