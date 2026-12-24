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
    steps/<name>.yml  one file per action or form step
    types/<name>.yml  one file per intermediate type
```

The format itself is [`docs/reference/spec-format.md`](../../../docs/reference/spec-format.md); the upstream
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

The goal's `export: true` is required. It may also carry the optional export declarations `remote`,
`exportName` and `startingInputTypeNames` — the goal file's keys beyond those are in
[`spec-format.md`](../../../docs/reference/spec-format.md) §`goal.yml`. A goal that took a domain
argument as its entry declares it under `startingInputTypeNames`; the run supplies a
class-resolvable declared starting type from its input (a dynamic declaration stays for the
validator — its run supply is a named residual).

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

Optional keys: `pre`, `post`, `cost`, `value`, `canRerun`, `nullable`, `toolGroups`, `references`,
`llm`, `tools`, `subagents`. Nothing else. `llm:` carries the step's scalar model options, `tools:` a
list of tool names, and `subagents:` the agents this step delegates to; a run-pinned model overrides
a step-declared one, and the report names the override.

An action that interrupts for a human — one carrying `WaitFor.formSubmission(…)` — becomes a `form`
step instead, not a prompt-backed one:

```yaml
stepType: form
name: <camelCaseOfTheMethodName>
description: "<one line>"
instruction: "<what the person is asked>"
outputTypeName: <the type the interruption produced>
```

The run parks at the step and the operator's submission supplies the output type, one control per
property of it. The key set is exactly those five: no `prompt`, no `inputTypeNames`, no `llm`, no
`cost` — an action key written on a form step is refused (`UNKNOWN_STEP_KEY`). What the form does not
carry — a presented choice list, a sibling fallback interruption, the action's `cost` — is recorded
under **Not expressible**.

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
  step a run executes without parking is prompt-backed (invariant 3, scoped to action steps — the
  `form` step excepted), so a `NewsFeedService.fetch()` with no prompt has no form. Say what the
  pack does instead (usually: fold the lookup into the consuming step's prompt).
- **`Subagent.ofClass` against a class outside the source** — composition by name is now carried:
  the step's `subagents:` key names the agent (a pack of the source, by pack name then goal name)
  and its optional `consuming:` type, and the deploy builds the tool and registers the target. What
  still has no form is composition against an @Agent-annotated class the source does not carry — the
  key names a pack, not a class — so record that case under not expressible.
- **`WaitFor.formSubmission`** — a human-in-the-loop interruption, now carried: the pack converts the
  interrupted action into a `form` step (see **Step files**), and the run parks for the operator's
  submission. Record what the form does not carry — a presented choice list, a sibling fallback
  interruption, the action's `cost` — under not expressible.
- **`@Condition`** — `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()`, so a named
  condition has no YAML counterpart. `pre`/`post` take *names*, and nothing resolves them here, so
  writing one is a silent no-op — do not write one.
- **`@Export(remote = true)`** — the goal's `remote`, `exportName` and `startingInputTypeNames` keys
  now carry the declaration, and a class-resolvable declared starting type is supplied by the run.
  But declaring
  `remote` publishes nothing by itself in this runtime — the pack emits the declared scope and name;
  actually serving a remote goal is a host-side leg, not part of the format. Record the declaration
  the source carries and note that serving it is out of scope.
- **`@Tool` / `@LlmTool` methods** — a tool is code. `toolGroups` can name a role the deployment
  registers; it cannot hand the run a method.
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
  `UserInput`, a declared starting type, or a `form` step's output.
- Report, per example: agents found, packs written, and the not-expressible list — the tracking
  table is built from that, not from the folders.
