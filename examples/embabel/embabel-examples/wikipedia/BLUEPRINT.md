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

The pack keeps that shape: `goal.yml` exports `performResearch` with `outputTypeName:
ResearchReport` and carries the source's export declaration — `remote: true`, `exportName:
wikiSearch` and `startingInputTypeNames: [ResearchSubject]` — so the goal is the `wikiSearch` entry
point the example was built to demonstrate, entering from the domain type. The format's run path
supplies a declared starting type that resolves to a class from the run's input; `ResearchSubject`
is declared in the pack's `types/` with no class behind it, so today a run enters from the user's
text — run supply for the dynamic declaration is a named residual — while the corpus's plan check
counts the declared entry as a real way in and the pack's steps carry the run to `ResearchReport`;
**the chain plans from its declared entry, not from `UserInput`.** Nothing in the pack produces
`ResearchSubject` — inventing a prompt the source never has would be a fabrication — so the
declared entry is the format's way in.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `focusAreas` | `ResearchSubject` → `FocusAreas` | Interesting topics to explore about the subject, each as a separate line, emphasizing quirky and lesser-known aspects, with Wikipedia as the source (`:58-62`). Web tools (`:57`). |
| `findFocusArea` | — → `FocusArea` | Upstream a form: the subject, the list of topics, and "Please select one of the topics above to focus on" (`:68-74`). The pack carries it as a `form` step — the run parks and the operator submits the `FocusArea`. The list is not presented: the form renders one control per `FocusArea` property (`topic` alone), so the operator types the topic rather than choosing from the proposals. |
| `performResearch` | `ResearchSubject`, `FocusArea` → `ResearchReport` | Research the subject on Wikipedia with the given focus area and summarize it in 200 words (`:88-92`). Web tools (`:87`). |

With `findFocusArea` a `form` step, the second no longer declares the first's output: `focusAreas`
still runs and produces `FocusAreas`, but no step consumes it, and the chain that plans is
`findFocusArea` → `performResearch`, the goal step. The source's presentation of the proposed topics
to the person (`:71-73`) has no form — a form renders the output type's properties, not another
step's list.

**Types.** `ResearchSubject(String name)`, `FocusAreas(List<FocusArea> focusAreas)`,
`FocusArea(String topic)`, `ResearchReport(String subject, String summary)` — the last three declared
at `WikiAgent.java:30`, `:32`, `:34`. `FocusAreas.focusAreas` is a list of records and is flattened to
a `string`, which is the one flattened property in this pack; `FocusArea` is declared as its element
shape. `ResearchReport` here is this example's own two-field record, not the platform
`com.embabel.agent.domain.library.ResearchReport` the `book-writer` and `researcher` packs declare
under the same name — a different pack, a different type.

**Not expressible in the spec format — loses a capability.**

- `@Export(remote = true, name = "wikiSearch", startingInputTypes = {ResearchSubject.class})` (`:82`)
  — the goal now carries the declaration: `remote: true`, `exportName: wikiSearch` and
  `startingInputTypeNames: [ResearchSubject]`, so the pack keeps both the entry point and the domain
  starting type. What stays outside the format is serving: this runtime emits the declared scope and
  name but publishes nothing by itself, so putting `wikiSearch` over MCP or A2A is a host-side leg,
  not a pack key.
- `llm.withTemperature(.6)` (`:56`) and `llm.withTemperature(.8)` (`:86`) — a colder listing call and a
  warmer research call on the same model. The step-level `llm` key now carries scalar model options, so
  both are carried: `focusAreas` declares `llm: {temperature: 0.6}` and `performResearch`
  `llm: {temperature: 0.8}`.
- `LlmOptions.withModel(model)` from `@Value("${wiki.llm:gpt-6-luna}")` (`:48`, applied `:49`) — the
  model is a Spring property here rather than a pack field. `defaultModel` could name `gpt-6-luna`
  pack-wide, but that would hardcode one deployment's model into a portable pack, so the manifest
  declares no model and the choice is lost from the pack either way.
- `@Value("${wiki.wordcount:200}")` (`:47`) — the summary length is a Spring property interpolated into
  the research prompt at `:90`. A property is not a `{{var}}` — a prompt reference must be bound by a
  declared input type — so the step's prompt carries the configured default, `200 words`, and a
  deployment that overrides `wiki.wordcount` changes nothing.

**Not expressible in the spec format — changes what the run does.**

- Nothing gates a step: `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()` and the example
  declares no `@Condition`, so no `pre` or `post` is written — those keys take *names*, and nothing
  resolves them here.

**Goals not carried.** None — `performResearch` is the only `@AchievesGoal`, and it is the exported
goal.
