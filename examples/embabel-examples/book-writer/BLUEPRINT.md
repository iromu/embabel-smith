# book-writer

An Embabel retelling of CrewAI's "Write a Book with Flows": given a topic, a goal and a length limit,
the work runs research → outline → chapters → book. The word *crew* in the upstream package name
refers to the several roles the work plays — researcher, outliner, writer — not to several agents.
`BookWriter` is a single `@Agent` (`BookWriter.java:110`) declaring five `@Action`s, and the three
roles are `RoleGoalBackstory` values on a configuration record (`BookWriter.java:88-90`) that get
handed to a model call as prompt elements (`:132`, `:150`, `:200`, `:216`). No `Subagent` appears in
the example and nothing invokes another agent, so this is one agent playing several roles, and one
pack carries it.

Sources: `examples-java/src/main/java/com/embabel/example/crew/bookwriter/BookWriter.java`, with
`crew/bookwriter/README.md` and `crew/README.md` beside it. Java-only — there is no Kotlin twin
(`examples-kotlin` holds `factchecker`, `horoscope`, `researcher`, `secured`).

## Agent `book-writer`

**Entry point and goal.** A run is given a `UserInput` and returns `Book`, the exported goal's
`outputTypeName`. Upstream the goal is the `@AchievesGoal` on `publishBook`
(`BookWriter.java:181-184`): "Book has been written and published about the requested topic", with
`export = @Export(remote = true)` (`:183`). The other four actions are ordinary `@Action`s;
`askForBookRequest` carries `cost = 100.0` (`:119`), which the pack keeps as `cost`.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `askForBookRequest` | `UserInput` → `BookRequest` | Upstream a form: "Please provide the topic, goal, and maximum words per chapter for the book you want to write:" (`:121-123`). The pack prompts for the record from that instruction line plus the user's words. Upstream the method takes no input (`:120`); the pack declares `UserInput` so the chain starts from it, and names it in the prompt. |
| `researchTopic` | `BookRequest` → `ResearchReport` | Research the topic for high-quality, reliable material that can be used to create a book outline (`:135-138`). Web tools (`:133`). |
| `createOutline` | `BookRequest`, `ResearchReport` → `BookOutline` | A chaptered outline in sequential order, each chapter with a title and a brief description, with no duplicated chapters or topics (`:153-156`). Web tools (`:151`). |
| `writeBook` | `BookRequest`, `BookOutline`, `ResearchReport` → `Book` | The chapter-writing instruction of `writeChapter` — a well-structured markdown chapter from the title, goal and outline (`:219-220`), preceded by per-chapter research of that chapter's topic (`:204-211`) — applied to every entry of the outline. Web tools come from `writeChapter`'s research call (`:201`). |

The four steps chain: `BookRequest` feeds `researchTopic`, both feed `createOutline`, and all three
feed `writeBook`, whose `Book` is the goal's output type. `publishBook` is not a step — see below —
so the goal is satisfied by the `Book` that `writeBook` puts on the blackboard.

`withToolGroup(CoreToolGroups.WEB)` on the research and outline calls is carried as
`toolGroups: [web]`: `CoreToolGroups.WEB` is the literal `"web"` in the 1.5.4 platform, a role the
deployment registers, so this is the one construct in the example that `toolGroups` can name
faithfully.

**Types.** The five records of the source plus the platform report it returns. `BookRequest(String
topic, String goal, int wordsPerChapter)` (`:67`); `BookOutline(String title,
List<ChapterOutline> chapterOutlines)` (`:40-41`); `ChapterOutline(String title, String content)`
(`:37`); `Chapter(String title, String content)` (`:53`); `Book(BookRequest request, String title,
List<Chapter> chapters)` (`:55-58`). Three properties are flattened to a `string` because the
generated JSON schema carries no nested object properties: `BookOutline.chapterOutlines` (list of
`ChapterOutline` records), `Book.chapters` (list of `Chapter` records) and `Book.request` (a
`BookRequest` record). `ChapterOutline` and `Chapter` are declared as their element shape.
`ResearchReport` is not a record of this example but the platform class
`com.embabel.agent.domain.library.ResearchReport(topic, content, links)` (imported at `:20`, returned
by `researchTopic` at `:127`); it is declared in `types/` as pure data under its simple name, the way
the `researcher` pack declares it, so the pack's type references resolve without a compiled class.

**Not expressible in the spec format — loses a capability.**

- `@Export(remote = true)` on the goal (`:183`) — `GoalSpec.emit` hardcodes `Export(local = true)`, so
  the pack's goal is local-only: not published over MCP or A2A the way the source published it.
- `config.researcherLlm()` and `config.writerLlm()` (`:85-86`, used at `:131`, `:149`, `:199`,
  `:215`) — a different model per action, from one `@ConfigurationProperties("examples.book-writer")`
  block (`:83`). The manifest's `defaultModel` is pack-wide and the step-level `llm` key is not
  emitted by the writer, so research and writing run on the same model.
- The `RoleGoalBackstory` personas `researcher`, `outliner` and `writer` (`:88-90`), passed to the
  model calls as prompt elements (`:132`, `:150`, `:200`, `:216`) — the role, goal and backstory that
  make the crew's three voices distinct. A step has no persona or personality key, so the pack's
  steps are undifferentiated apart from their prompts. The other prompt elements those calls pass —
  `bookRequest`, `researchReport`, `bookOutline`, whose classes implement `PromptContributor`
  (`:42-50`, `:67-76`) — are carried as `{{type}}` references in the step prompts.
- `context.parallelMap(bookOutline.chapterOutlines(), config.maxConcurrency(), …)` (`:168-176`) —
  fan-out: one research call and one writing call per chapter outline, run `maxConcurrency` at a time
  (`:87`). The spec module names no planner and no fan-out form, so `writeBook` is one model call that
  is asked to cover every chapter. The chapter prompts of the private `writeChapter` (`:190-224`) are
  folded into that one step's prompt, and the four `%s` sites that interpolated
  `chapterOutline.title()` and `chapterOutline.content()` (`:204`, `:206`, `:221-222`) have no
  binding on a blackboard — no step produces a single `ChapterOutline` — so they are stated as the
  entry of the outline below. The per-chapter `specificResearch` report (`:197-212`) likewise
  collapses into the one `ResearchReport` the step declares.
- `config.saveContent(book)` (`:187`, defined `:94-101`) — the deterministic half of `publishBook`:
  sanitizing the title, rendering `Book.text()` (`:59-64`) and writing `books/<title>.md` through
  `FileTools.readWrite(…).createFile` into `outputDirectory` (`:91`). Every spec step is prompt-backed,
  so a file write has no step form; the goal's "published" is now only the `Book` on the blackboard.
  `outputDirectory` and `maxConcurrency` are Spring configuration with no key.
- `logger.info` calls (`:113`, `:191`, `:213`) and the `static final Logger` (`:112`) — code, not data.

**Not expressible in the spec format — changes what the run does.**

- `WaitFor.formSubmission(…)` (`:121`) — the human-in-the-loop interruption that produced
  `BookRequest`. There is no HITL step type, so `askForBookRequest` derives the record from the model
  instead: the run no longer stops and asks a person to fill in topic, goal and words per chapter, and
  a vague request is completed by the model rather than by an answer.
- Nothing gates a step: `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()` and the example
  declares no `@Condition` anyway, so no `pre` or `post` is written — those keys take *names*, and
  nothing resolves them here.
- Upstream the chapters could be written concurrently, in an order the fan-out chose; the pack's run
  writes them inside one call, so chapter order and count are whatever the model does with the
  outline rather than one call per chapter.

**Goals not carried.** None — `publishBook` is the only `@AchievesGoal`, and it is the exported goal.
