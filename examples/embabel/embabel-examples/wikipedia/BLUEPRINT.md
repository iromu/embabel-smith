# wikipedia

An agent that interacts with a person to narrow a research request: it proposes quirky focus areas
for a subject, asks which one to pursue, and then summarizes that subject and focus area from
Wikipedia. `WikiAgent` is one `@Agent` (`WikiAgent.java:40`) with three `@Action`s and one
`@AchievesGoal`; there is no second agent and no `Subagent`, so one pack carries it. The example ships
no shell command and no README — the entry point is the exported goal itself.

Sources: `examples-java/src/main/java/com/embabel/example/wikipedia/WikiAgent.java` and
`examples-java/src/main/java/com/embabel/example/wikipedia/ResearchSubject.java`. Java-only — there is
no Kotlin twin.

## Agent `wikipedia`

**Entry point and goal.** Upstream a run is started from `ResearchSubject`, not from `UserInput`: the
goal is the `@AchievesGoal` on `performResearch` (`WikiAgent.java:81`) with
`export = @Export(remote = true, name = "wikiSearch", startingInputTypes = {ResearchSubject.class})`
(`:82`), and `ResearchSubject` is a one-field record (`ResearchSubject.java:18`) that nothing in the
repository produces — no action, shell command or other agent constructs it. So a caller supplies the
subject and the run returns `ResearchReport`, which is the exported goal's `outputTypeName`.

The pack keeps that shape and states the cost: `GoalSpec.emit` in the upstream spec module hardcodes
`startingInputTypes = setOf(UserInput::class.java)`, so an exported goal that starts from a domain type
has no form at all. `goal.yml` exports `performResearch` with `outputTypeName: ResearchReport`, but
there is no `wikiSearch`-style remote entry point taking a `ResearchSubject`, and no step in the pack
produces `ResearchSubject` either — inventing one would mean writing a prompt the source never has.
**The chain therefore does not start from `UserInput`.** A run against the deployed pack needs a
`ResearchSubject` on the blackboard from outside the pack.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `focusAreas` | `ResearchSubject` → `FocusAreas` | Interesting topics to explore about the subject, each as a separate line, emphasizing quirky and lesser-known aspects, with Wikipedia as the source (`:58-62`). Web tools (`:57`). |
| `findFocusArea` | `ResearchSubject`, `FocusAreas` → `FocusArea` | Upstream a form: the subject, the list of topics, and "Please select one of the topics above to focus on" (`:68-74`). The pack asks the model the same words. |
| `performResearch` | `ResearchSubject`, `FocusArea` → `ResearchReport` | Research the subject on Wikipedia with the given focus area and summarize it in 200 words (`:88-92`). Web tools (`:87`). |

`focusAreas` and `findFocusArea` are sequential — the second declares the first's output — and both
feed `performResearch`, which is also the goal step. `{{focusAreas.focusAreas}}` stands where the
source streamed `focusAreas.focusAreas()` and joined the `FocusArea::topic` values with newlines
(`:71-73`); a list property is flattened to a `string`, so the whole list renders rather than only the
topics.

**Types.** `ResearchSubject(String name)`, `FocusAreas(List<FocusArea> focusAreas)`,
`FocusArea(String topic)`, `ResearchReport(String subject, String summary)` — the last three declared
at `WikiAgent.java:30`, `:32`, `:34`. `FocusAreas.focusAreas` is a list of records and is flattened to
a `string`, which is the one flattened property in this pack; `FocusArea` is declared as its element
shape. `ResearchReport` here is this example's own two-field record, not the platform
`com.embabel.agent.domain.library.ResearchReport` the `book-writer` and `researcher` packs declare
under the same name — a different pack, a different type.

**Not expressible in the spec format — loses a capability.**

- `@Export(remote = true, name = "wikiSearch", startingInputTypes = {ResearchSubject.class})` (`:82`)
  — `GoalSpec.emit` hardcodes `Export(local = true)` and `startingInputTypes = setOf(UserInput::class.java)`,
  so the pack loses both halves of the declaration: the goal is local-only rather than published over
  MCP or A2A, and it cannot start from the domain type. An exported goal with a domain starting type
  has no form, so the remote entry point the example was built to demonstrate does not exist.
- `llm.withTemperature(.6)` (`:56`) and `llm.withTemperature(.8)` (`:86`) — a colder listing call and a
  warmer research call on the same model. The manifest's `defaultModel` is pack-wide and the step-level
  `llm` key is not preserved, so both steps run with the deployment's default temperature.
- `LlmOptions.withModel(model)` from `@Value("${wiki.llm:gpt-6-luna}")` (`:48`, applied `:49`) — the
  model is a Spring property here rather than a pack field. `defaultModel` could name `gpt-6-luna`
  pack-wide, but that would hardcode one deployment's model into a portable pack, so the manifest
  declares no model and the choice is lost from the pack either way.
- `@Value("${wiki.wordcount:200}")` (`:47`) — the summary length is a Spring property interpolated into
  the research prompt at `:90`. A property is not a `{{var}}` — a prompt reference must be bound by a
  declared input type — so the step's prompt carries the configured default, `200 words`, and a
  deployment that overrides `wiki.wordcount` changes nothing.

**Not expressible in the spec format — changes what the run does.**

- `WaitFor.formSubmission(…)` (`:68`) — the human-in-the-loop choice of a focus area. There is no HITL
  step type, so `findFocusArea` asks the model the same words and lets it pick. The run no longer
  presents the list to a person, and the topic it researches is the model's guess rather than a
  person's choice.
- Nothing gates a step: `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()` and the example
  declares no `@Condition`, so no `pre` or `post` is written — those keys take *names*, and nothing
  resolves them here.

**Goals not carried.** None — `performResearch` is the only `@AchievesGoal`, and it is the exported
goal.
