# Authoring contract — upstream examples to agent specs

Every folder under this directory is derived from one example in
[`embabel/embabel-agent-examples`](https://github.com/embabel/embabel-agent-examples) at
`origin/main` (exported read-only at `.qwen/tmp/agent-examples`). Each folder carries:

```
<example>/
  BLUEPRINT.md        what the example's agent(s) do, written to seed generation
  <agent>/            one agent spec pack per distinct agent
    manifest.yml
    goal.yml
    steps/<name>.yml  one file per prompt-backed action
    types/<name>.yml  one file per intermediate type
```

The format itself is [`docs/architecture/spec-format.md`](../../../docs/architecture/spec-format.md); the upstream
model it maps onto is `embabel-agent-spec`
(`PromptedActionSpec`, `GoalSpec`, `StepSpecAgentScopeBuilder`). Rules below are the ones that bind
when converting real agent code; the format doc binds on everything else.

## One pack per distinct agent

Java and Kotlin sources of the same example are **one** agent, not two — the second language is a
presentation of the same declaration. Name the pack once and say in `BLUEPRINT.md` which sources it
came from. Two agents go in one folder only when they **collaborate** (one invokes or feeds the
other); independent agents in the same package get their own folders.

A pack exports **exactly one goal** (format invariant 2). When an agent class declares several
`@AchievesGoal` methods, pick the one the example's own README or shell command treats as the entry
point, and list the rest in `BLUEPRINT.md` under **Goals not carried** with the reason.

## Step files

One `steps/<name>.yml` per `@Action` that transforms an input type into an output type by prompting a
model. Keys are only those the format implements — an invented key is a refusal
(`UNKNOWN_STEP_KEY`), never a comment:

```yaml
stepType: action
name: <camelCaseOfTheMethodName>
description: "<one line; from the method's doc comment or name>"
inputTypeNames:
  - com.embabel.agent.domain.io.UserInput     # FQN for framework types, short name for types/ ones
outputTypeName: <ShortName>
prompt: |
  <the original prompt text, with {{var}} placeholders>
```

Optional keys: `pre`, `post`, `cost`, `value`, `canRerun`, `nullable`, `toolGroups`, `references`.
Nothing else. No `llm:` and no `tools:` — `AgentSpecWriter` does not emit them, so a pack that names
them loses them at the next save.

**Prompt text comes from the source.** Copy the literal prompt the action sends, converting the
language's interpolation into Jinja: Java `"%s".formatted(x)` → `{{x}}`, Kotlin string templates
`"${x.y}"` → `{{xType.y}}`. Keep the wording; do not summarise or improve it. Where an action sends
no prompt (a service call, a computed value), it is not a step — record it under **Not expressible**.

**A `{{var}}` is the decapitalized simple name of a declared input type**, never a chosen name.
`StarPerson` → `{{starPerson}}`, `com.embabel.agent.domain.io.UserInput` → `{{userInput}}`. A
declared input the prompt never names is an error
(`PROMPT_IGNORES_DECLARED_INPUT`), so drop the input from the declaration or name it.

## Types

Every input and output type that is not a framework I/O type is declared in `types/` as pure data:

```yaml
name: StarPerson
description: "<what it carries>"
ownProperties:
  - name: name
    type: string
    description: "<from the record component's comment or name>"
parents: []
creationPermitted: true
```

Framework types (`UserInput`, `SystemInput`, `BackgroundMessage`, `AssistantMessage`) are never
declared. A Java record or Kotlin data class maps to one `DynamicTypeDef` per record, its components
becoming `ownProperties` of `string`/`integer`/`number`/`boolean`. A property whose type is another
record is flattened to a `string` and flagged in `BLUEPRINT.md` — nested object properties are not
supported by the generated JSON schema. `types/` must exist even when empty (`.gitkeep`).

## What to record as not expressible

Each of these is a construct in the example that the spec format has no form for. Never invent a key
to cover it — state it in `BLUEPRINT.md` under **Not expressible in the spec format**, one bullet per
construct, each naming the source line and why the format cannot hold it:

- **Deterministic actions** — an action that calls a service or computes rather than prompts. Every
  spec step is prompt-backed (invariant 3), so a `NewsFeedService.fetch()` with no prompt has no
  form. Say what the pack does instead (usually: fold the lookup into the consuming step's prompt).
- **`Subagent.ofClass` / `Subagent.byName`** — one agent invoking another as a tool. Composition
  lives in the planner and in `operationContext`, not in a step. A step's `toolGroups` names a
  registered role, not a class, and `tools:` is not emitted.
- **`WaitFor.formSubmission`** — a human-in-the-loop interruption. There is no HITL step type; the
  pack derives the same type from the model instead, which changes what the run asks of a person.
- **`@Condition`** — `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()`, so a named
  condition has no YAML counterpart. `pre`/`post` take *names*, and nothing resolves them here, so
  writing one is a silent no-op — do not write one.
- **`@Export(remote = true)`** — `GoalSpec.emit` hardcodes `Export(local = true)`, so a goal
  published over MCP or A2A is local-only in the pack.
- **`@Tool` / `@LlmTool` methods** — a tool is code. `toolGroups` can name a role the deployment
  registers; it cannot hand the run a method.
- **Per-action LLM options** — `withLlm(LlmOptions…)`, `withLlmByRole("best")`, thinking effort,
  timeouts, temperature. The manifest's `defaultModel` is pack-wide and the step-level `llm` key is
  not preserved, so a per-step model choice is lost.
- **Programmatic agents** (`agent { flow { aggregate(…) } }`, `AgentScopeBuilder.fromInstance`) —
  the declaration itself is code. Fan-out (`aggregate`), a supervisor scope, and any non-GOAP
  planner have no form: the spec module names no planner at all, and the manifest's
  `defaultPlanner` is the embabel-smith format's, not upstream's.

## BLUEPRINT.md shape

`# <Example name>` — one paragraph on what the agent is for, in the example's own terms.
Then, per agent: **Entry point and goal** (what a run is asked for, what it returns);
**Steps** (table: step, in → out, what the prompt asks for); **Types** (the records, one line each);
**Not expressible in the spec format** (the bullets above); **Goals not carried** where applicable.
Name the source files it came from. No commentary about the conversion process, and no first person.

## Before reporting

- Every step file parses against the format — no key outside the list above.
- Every `{{var}}` matches a declared input's derived name; every declared input is named.
- Every type used by a step or the goal is a framework type or a file in `types/`.
- The goal is `export: true` with a resolvable `outputTypeName`.
- The chain connects: each step's output is a successor's input or the goal's, reachable from
  `UserInput`.
- Report, per example: agents found, packs written, and the not-expressible list — the tracking
  table is built from that, not from the folders.
