# Researcher

A deep-research agent that answers a question or researches a discussion topic by consulting the
web with two different LLMs, merging their reports, judging the merged report, and — when the
judge rejects it — researching again with the criticism in hand before delivering the report. The
self-critique loop, the multi-model consensus and the model-driven rework are the point of the
example; the upstream README lists it under "Self-Improving AI Workflows" and calls its MCP tool
`research_topic`.

Source: `examples-kotlin/src/main/kotlin/com/embabel/example/researcher/Researcher.kt` (Kotlin
only — `@Agent` at line 103, description "Perform deep web research on a topic"). The upstream
README's heading says "Available in: Java, Kotlin"; `examples-java` carries no second copy of this
agent, so there is one agent and one pack.

## Agent: `researcher`

### Entry point and goal

A run is given the user's question or topic (`UserInput`) and returns a `ResearchReport`. The goal
is the `@AchievesGoal` on `acceptReport` (lines 453-457), description "Completes a research or
question answering task, producing a research report" — the only goal the class declares, and the
declaration that ends a run. It is exported. Its `pre = [REPORT_SATISFACTORY]` (line 458) is not
carried; see below.

### Steps

| Step | In → out | What the prompt asks for |
| --- | --- | --- |
| `categorize` | `UserInput` → `Categorization` | Categorize the input (the model returns QUESTION or DISCUSSION); cheapest model, low thinking in the source |
| `researchWithGpt4` | `UserInput`, `Categorization` → `SingleLlmReport` | Answer the question, or research the topic, with the web and browser tools, in at most 300 words, with links |
| `redoResearchWithGpt4` | `UserInput`, `Categorization`, `Critique` → `SingleLlmReport` | The same, plus the critique of the previous answer |
| `mergeReports` | `UserInput`, `SingleLlmReport` → `ResearchReport` | Merge the reports into one, taking the best of each against the user's direction |
| `critiqueMergedReport` | `UserInput`, `ResearchReport` → `Critique` | Decide whether the report answers the question with adequate references |

The research steps carry `toolGroups: [web, browser_automation]` (from `withToolGroup` at lines 297
and 339) and `canRerun: true` (lines 150, 178, 365, 395). `mergeReports` and
`critiqueMergedReport` declare no tool groups, as in the source.

`researchWithGpt4` and `redoResearchWithGpt4` each carry both research prompts — the question
prompt (lines 299-311) and the topic prompt (lines 341-347) — behind a Jinja conditional on
`{{categorization.category}}`, because the source selects between them in code (the `when` at lines
267-271) and a step holds one prompt. Both prompt texts are transcribed verbatim; only the
selection device is the spec format's.

### Types

- `Categorization` — the assigned `category` (upstream `Category` is an enum of QUESTION and
  DISCUSSION, so the property is a `string` with the two values named in its description).
- `SingleLlmReport` — `report` and `model`. Upstream also implements `Timestamped` with
  `timestamp = Instant.now()` (lines 29-32); that is code, so no property carries it.
- `Critique` — `accepted`, `reasoning`.
- `ResearchReport` — `topic`, `content`, `links`. Upstream's `ResearchReport`
  (`com.embabel.agent.domain.library`) is an open JVM class whose `links` is a
  `List<InternetResource>` (`url`, `summary`); flattened to a `string`, which is why the model is
  told to include links in prose rather than in a typed list.

### Not expressible in the spec format

- **The two named conditions** — `@Condition(name = REPORT_SATISFACTORY)` on `makesTheGrade` (line
  427) and `@Condition(name = REPORT_UNSATISFACTORY)` on `rejected` (line 440), both reading
  `critique.accepted`. They gate every other action: `pre = [REPORT_UNSATISFACTORY]` on the two
  redo actions (lines 176, 231), `post = [REPORT_SATISFACTORY]` on the four research actions, the
  critique and the merge (lines 149, 177, 204, 232, 365, 393), and `pre = [REPORT_SATISFACTORY]` on
  the goal action (line 458). `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()`, a
  condition name has no YAML counterpart, and writing one into `pre`/`post` would be a silent
  no-op, so none is written. **Consequence for the loop:** the pack has no fact meaning "the
  report is unsatisfactory". The redo step is still selectable — its inputs (`UserInput`,
  `Categorization`, `Critique`) exist once `critiqueMergedReport` has run — but nothing forces the
  planner to take it, so a plan that reaches `ResearchReport` once already satisfies the goal and
  the run is a single pass: categorize → research → merge → critique. `canRerun: true` lets the
  planner re-run an action it has already run, but with no condition reading the critique it has no
  reason to, and `critique.accepted` never changes the plan. The self-improvement loop is the part
  that does not survive.
- **Per-action LLM options** — `LlmOptions.withLlmForRole(CHEAPEST_ROLE).withThinking(Effort.LOW)`
  (line 128), `LlmOptions(properties.openAiModelName)` (lines 161, 190),
  `LlmOptions(properties.claudeModelName)` (lines 216, 245),
  `LlmOptions(properties.criticModeName).withThinking(Effort.MEDIUM)` (line 370) and
  `LlmOptions(properties.mergeModelName)` (line 408). A step has no `llm` key and the manifest's
  `defaultModel` is pack-wide, so the whole multi-model premise collapses to one model. The manifest
  names no model at all rather than naming one of them.
- **`outputBinding` and `@RequireNameMatch`** — `outputBinding = "gpt4Report"` (lines 151, 179),
  `"claudeReport"` (lines 205, 233), `"mergedReport"` (line 394), `"finalResearchReport"` (line
  458), matched by name at the consuming parameters (lines 368, 399-400, 460). There is no binding
  key: bindings are derived from types. Two `SingleLlmReport`s on the blackboard are one binding,
  which is what the next two items follow from.
- **The second research path (`researchWithClaude`, `redoResearchWithClaude`, lines 203-236) is
  not carried.** Once the model selection is gone those two actions are byte-identical to the GPT
  pair — same inputs, same output type, same prompt — and without `outputBinding` the planner
  cannot tell them apart (the source's own comment at line 147 says they "need a different output
  binding or only one will run"). The pack keeps one research step and one redo step. The parallel
  execution the example demonstrates is a consequence of those two distinct bindings, so it goes
  with them; fan-out has no form in the format.
- **The prompt-contributor surface** — `properties.promptContributors`, i.e. the `ResponseFormat`
  and the Sherlock `Persona` (name, description, voice, objective) attached to the research and
  merge prompt runners (lines 54, 67, 69-73, 296, 338, 409). A prompt contributor is code attached
  to a call; a step contributes only its own `prompt` text. The persona and the output format are
  absent from every step.
- **`properties.maxWordCount`** (line 55), interpolated into both research prompts (lines 303,
  343). It is a Spring `@ConfigurationProperties` value, not an input type, so no `{{var}}` can
  bind it; the prompts carry the property's default, 300.
- **`PromptUtils.jsonExampleOf<ResearchReport>()`** (line 308) — the "Example:" line of the
  question prompt, generated at runtime from the JVM class. It interpolates no input, so the line
  is absent rather than replaced with invented JSON.
- **`mergedReport.infoString(verbose = true)`** (line 379) and
  `it.report.infoString(verbose = true)` (line 415) — a method on the platform class that formats
  the report for a prompt. The steps interpolate the bound value itself
  (`{{researchReport}}`, `{{singleLlmReport.report}}`), so the report's links are no longer laid out
  as a `Links:` block.
- **`reports.joinToString`** (line 415) — the merge prompt lists the reports it is merging by
  iterating a two-element Kotlin list built at line 410-413. A step names its inputs, not a
  collection of them, so `mergeReports` declares one `SingleLlmReport` and the "Report from …"
  block appears once. The merge merges what reaches it, not two named reports.
- **The Spring configuration surface** — `@ConfigurationProperties(prefix =
  "embabel.examples.researcher")` and its defaults (lines 51-76). The manifest carries `name` and
  `version` only; a pack has no per-run configuration to expose.
