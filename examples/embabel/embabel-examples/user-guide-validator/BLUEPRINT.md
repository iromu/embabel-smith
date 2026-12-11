# user-guide-validator

An agent that answers a question about the Embabel User Guide by locating the sections that cover the
topic and then judging the most relevant one PASS or FAIL. `UserGuideValidatorAgent` is one `@Agent`
(`UserGuideValidatorAgent.java:50`) declaring three `@Action`s (`:91`, `:194`, `:247`) and exactly one
`@AchievesGoal` (`:245`) — the class doc's data-flow diagram names `ValidationReport` as the single
goal (`:28-40`). There is no second agent and no `Subagent`, so one pack carries it.

Sources:
`examples-java/src/main/java/com/embabel/example/userguide/UserGuideValidatorAgent.java`,
`UserGuideQuery.java`, `GuideSection.java`, `GuideSections.java`, `ValidationReport.java`. Java-only —
there is no Kotlin twin. No README ships with the example; the class's own doc comment is the
description of the run.

## Agent `user-guide-validator`

**Entry point and goal.** Two doors, one chain. Over the shell or autonomy the run starts from
`UserInput`, which `extractQuery` distils into a `UserGuideQuery` — the javadoc says the shell puts
`UserInput` on the blackboard "but the rest of the chain requires a typed `UserGuideQuery`" (`:76-78`).
Over A2A, callers "supply a `UserGuideQuery` directly and the planner skips this action entirely"
(`:84-85`). The doc's shell usage (`:43-47`, e.g. `x "validate the Blackboard section of the user
guide"`) is the `UserInput` door, so the pack is written to start there, with `extractQuery` as the
first step.

The goal is the one `@AchievesGoal` the class declares: on `validateSection` (`:245`), "Validate the
most relevant Embabel User Guide section and return a structured report of findings.", exported as
`@Export(remote = true, name = "userGuideValidator", startingInputTypes = {UserGuideQuery.class})`
(`:246`). A pack exports exactly one goal, so `goal.yml` exports `validateSection` with
`outputTypeName: ValidationReport`; the other two methods are steps, not goals, so **Goals not
carried** is empty.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `extractQuery` | `UserInput` → `UserGuideQuery` | Two fields from the user's words: a concise `topic`, and `checkOnly` TRUE when the question is only whether a section exists (`:96-105`). |
| `findRelevantSections` | `UserGuideQuery` → `GuideSections` | Up to 10 sections of the embedded section list that genuinely cover the topic, each with title, anchor, a one-paragraph summary and `hasContent`, ordered most to least relevant (`:200-214`). |
| `validateSection` | `UserGuideQuery`, `GuideSections` → `ValidationReport` | A PASS/FAIL verdict on the top-ranked section — PASS unless the section has demonstrably wrong facts, non-existent API names or broken code — as `sectionTitle`, `passed` and a verdict-only `summary` (`:294-313`). |

The chain is linear and closes: `UserInput` → `UserGuideQuery` → `GuideSections` → `ValidationReport`,
which is the goal's output type. `validateSection` is both a step (its prompt) and the goal —
`GoalStepSpec` carries no prompt, so the prompt has to live in `steps/validateSection.yml`.

Three interpolations in the source are values rather than inputs, so they are written as literals:
`GUIDE_URL` (`:54`) appears in both prompts as `https://docs.embabel.com/`; `KNOWN_SECTIONS` (`:127`,
28 entries) is transcribed into `findRelevantSections` verbatim, which is the source's own design —
"embedded directly in the prompt so the scanner LLM can identify relevant entries without needing live
web access" (`:124-126`); and `maxSections` (`:56`, `@Value` default 10 at `:61`) appears as
"up to 10 sections". `query.topic()` becomes `{{userGuideQuery.topic}}` and `userInput.getContent()`
becomes `{{userInput.content}}`.

**Types.** `UserGuideQuery(String topic, boolean checkOnly)` (`UserGuideQuery.java:26-29`),
`GuideSection(String title, String anchor, String summary, boolean hasContent)`
(`GuideSection.java:23-31`), `GuideSections(List<GuideSection> sections, boolean structureValid)`
(`GuideSections.java:21-26`), `ValidationReport(String sectionTitle, boolean passed, String summary)`
(`ValidationReport.java:22-29`). The `@JsonPropertyDescription` texts become the property
descriptions. One property is flattened to a `string` because the generated JSON schema carries no
nested object properties: `GuideSections.sections`, a list of `GuideSection` records; `GuideSection`
is declared as its element shape.

**Not expressible in the spec format — loses a capability.**

- `@Export(remote = true, name = "userGuideValidator", startingInputTypes = {UserGuideQuery.class})`
  (`:246`) — `GoalSpec.emit` hardcodes `Export(local = true)` and
  `startingInputTypes = setOf(UserInput::class.java)`, so the published name `userGuideValidator` is
  gone, the goal is local-only rather than callable over MCP or A2A, and it cannot be started from
  `UserGuideQuery`. Unlike the wikipedia example this leaves the pack runnable, because `extractQuery`
  produces `UserGuideQuery` from `UserInput`; what is lost is the second door the class documents at
  `:84-85`.
- The Java that decides *whether* to call the model at all inside `validateSection`: the empty-list
  fallback that re-validates a synthetic Overview section (`:249-257`), the `checkOnly` answer that
  returns PRESENT/absent without consulting a model (`:258-268`), the structural short-circuit
  (`:270-278`), and the no-content refusal that exists because "the LLM would hallucinate a PASS based
  on training knowledge" (`:279-292`). Every spec step is prompt-backed, so the deployed step always
  asks the model and can PASS a section the source would have refused.
- The Java-owned corrections after the scanner call: overriding `hasContent` from `EMPTY_SECTIONS` and
  computing `structureValid` in `checkStructureValid()` (`:219-226`, defined `:185-191`, data at
  `:161-179`) — "the LLM cannot know which sections are empty, and we never want it guessing". Both
  fields are now whatever the model wrote into `GuideSections`.
- `LlmOptions.withModel(scannerModel).withoutThinking()` and the validator equivalent (`:68-69`, from
  `@Value` at `:62-63`), plus `scannerLlm.withTemperature(0.3)` (`:197`) and
  `validatorLlm.withTemperature(0.2)` (`:292`) — two models, extended thinking switched off on both
  because thinking tokens break the JSON deserialization (`:66-67`), and a temperature per action. The
  manifest's `defaultModel` is pack-wide and the step-level `llm` key is not preserved, so all of it is
  lost; the pack names no model.
- `user-guide-validator.max-sections` (`:61`) — the cap on ranked sections is a Spring property
  interpolated into the prompt at `:215`; the pack carries its default, 10, and an override changes
  nothing.
- The `userGuideValidator` A2A name and the shell `x` commands in the doc comment (`:43-47`) — a named
  remote entry point and canned requests have no keys.

**Not expressible in the spec format — changes what the run does.**

- The planner skipping `extractQuery` when a `UserGuideQuery` is already on the blackboard (`:84-85`)
  is planner behaviour. The upstream spec module carries no planner field at all, and the manifest's
  `defaultPlanner` is the embabel-smith format's rather than upstream's, so the pack states nothing about
  whether that step is skipped when its output already exists.
- Nothing gates a step: `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()` and the example
  declares no `@Condition`, so no `pre` or `post` is written — those keys take *names*, and nothing
  resolves them here.
- `{{guideSections.sections}}` in `validateSection` stands where the source interpolated
  `section.title()` and `section.anchor()` of `sections.sections().getFirst()` (`:279`, `:297-300`,
  `:313-316`). A prompt can name a declared type's property but not one element's property, so the
  step names the whole ranked list and asks for the first entry in words. The list, not one record,
  reaches the model.

**Goals not carried.** None — `validateSection` is the only `@AchievesGoal` in the class, and it is the
exported goal.
