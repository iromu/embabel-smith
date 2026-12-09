# decker

The Presentation Maker Agent — [`embabel/decker`](https://github.com/embabel/decker), "an example of
Embabel and a useful tool in its own right". Given a presentation request — the brief, the
presenter, the slide count and the header — the agent decides the research topics, researches them
with web tools, writes a Marp Markdown deck, expands its GraphViz dot diagrams through the `dot`
CLI, illustrates the slides that ask for images, and converts the deck to HTML with the Marp CLI.
`Decker` is a single `@Agent` (`Decker.kt:69-70`) declaring seven `@Action`s: four prompt a model at
their core — identify the topics, research them, write the deck, illustrate the slides — and three
are deterministic services: expand the diagrams, load the diagram interim, convert to HTML.

Sources: `embabel/decker` at `71ad073` (2026-03-23) — `src/main/kotlin/com/embabel/decker/Decker.kt`,
`PresentationRequest.kt`, `SlideDeck.kt`, `SlideFormatter.kt`, `FilePersister.kt`,
`DigraphExpander.kt`, `ReferenceSpec.kt`, `config/RagConfiguration.kt`, `data/DataManager.kt`,
`shell/DeckerShell.kt`, `src/main/resources/application.yml`, the `create_deck` and
`illustrate_slide` templates under `src/main/resources/prompts/`, and `inputs/goto_cph_25.yml`.

## Agent `decker`

**Entry point and goal.** Upstream a run starts from the shell's `deck` command, which reads a YAML
`PresentationRequest` — brief, presenter bio, slide count, header, the image map, the repository and
API references, the `coStar` persona (`DeckerShell.kt:35-64`) — and runs the agent named `Decker`;
the sole `@AchievesGoal` sits on `convertToSlides` (`Decker.kt:248-251`), "Create a presentation
based on research reports", exported remotely and returning a `FileArtifact`. The pack's run is
given a `UserInput` and ends at the `SlideDeck` the last prompted step produces. `definePresentation`
derives the request from it — the same legitimate conversion prepper's `defineMeeting` makes for a
console entry — and the goal's output type is the deck rather than the `FileArtifact`, because the
action that returns the artifact converts the deck with the Marp CLI and has no prompt to stand on
(below). The four roles upstream — the `planner`, `researcher` and `creator` actors on the config
record (`Decker.kt:49-55`) and the `illustrator` the illustration action's model call names
(`Decker.kt:205-209`) — each reach the web upstream: the three actors carry the `web` tool group in
`application.yml`, and the illustrator is given `CoreToolGroups.WEB` (`Decker.kt:209`). The pack's
prompted steps carry `toolGroups: [web]` where the source's role did.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `definePresentation` | `UserInput` → `PresentationRequest` | No upstream prompt — the entry is the YAML file the shell reads. The pack prompts for the request's fields: the brief, the presenter bio, the slide count, the header as MARP front matter, the output file, whether to auto-illustrate, and any images the request names. |
| `identifyResearchTopics` | `PresentationRequest` → `ResearchTopics` | Upstream `Decker.kt:92-97` verbatim: "Create a list of research topics for a presentation, based on the given input: … About the presenter: …". |
| `researchTopics` | `ResearchTopics`, `PresentationRequest` → `ResearchResult` | Upstream `:115-126`, plural to every topic in one call — the source fans out one report per topic: "Given the following topics and the goal to create a presentation for this audience, create a research report for each topic with content of no more than … words (excluding links). Use web tools to research…". |
| `createDeck` | `PresentationRequest`, `ResearchResult` → `SlideDeck` | The `create_deck` template verbatim (`prompts/create_deck.jinja`): Marp Markdown from the research, an `ILLUSTRATE:` comment on the slides that need an image, dot diagrams left unenclosed, the suggested images and the header. The template's `topicReports` variable is the research input, so the pack names it `{{researchResult.topicReports}}`. |
| `addIllustrations` | `SlideDeck`, `PresentationRequest` → `SlideDeck` | The `illustrate_slide` template (`prompts/illustrate_slide.jinja`), plural to the whole deck: add an image where a slide's `ILLUSTRATE:` comment says the point deserves one, in the columns-left formula, making no other changes. |

The five steps chain: `definePresentation` produces the `PresentationRequest` the research steps
read, `createDeck` turns the research into the deck, `addIllustrations` amends it, and the goal
takes the amended deck.

**Types.** The source's records, one `DynamicTypeDef` each. `PresentationRequest`
(`PresentationRequest.kt:12-24`) carries `slideCount`, `presenterBio`, `brief` ("the content of the
presentation. Can be short or detailed"), `researchReportMaxWords` (default 250), `outputFile`
(default `presentation.md`), `header`, `autoIllustrate` ("ask the LLM to provide illustrations. Not
yet dependable"), and `images` — the `Map<String, ImageInfo>` flattened to one string, one line per
image in the shape the `create_deck` template's loop rendered. Two components are not declared:
`references`, the private `List<ReferenceSpec>` behind the `LlmReference` wiring below, and
`coStar`, the framework `CoStar` persona the request contributes as a `PromptContributor`
(`:23-24`). `ResearchTopics` carries the topics as one string — upstream's library
`ResearchTopics`/`ResearchTopic` are a topic plus its questions, and the flat format folds the
questions into the topic's line. `ResearchResult` (`Decker.kt:43-45`) carries `topicReports`, its
`List<ResearchReport>` flattened to one string; `ResearchReport` itself is not declared — no step
reads or writes one directly. `SlideDeck` (`SlideDeck.kt:37-40`) carries `deck`, the description its
`@JsonPropertyDescription` gives. `Slide` (`:27-30`) and `ImageInfo` (`PresentationRequest.kt:41`)
are element shapes no step reads or writes, and are not declared.

**Not expressible in the spec format — loses a capability.**

- `convertToSlides` and its `@AchievesGoal` (`Decker.kt:248-266`) — the goal action is
  deterministic: `MarpCliSlideFormatter` runs `npx @marp-team/marp-cli` (`SlideFormatter.kt:39`)
  and returns a `FileArtifact`. Every spec step is prompt-backed, so the pack's goal ends at the
  `SlideDeck` the last prompted step produces; the HTML conversion and the artifact have no form.
  (`GoalSpec.emit` hardcodes `Export(local = true)` in any case, so the `Export(remote = true)` at
  `:250` would not survive either.)
- `expandDigraphs` and `loadWithDigraphs` (`Decker.kt:163-192`) — deterministic:
  `DotCliDigraphExpander` pipes each dot block to `dot -Tsvg` (`DigraphExpander.kt:53`) and replaces
  it with an image reference; `loadWithDigraphs` reads the `.withDiagrams.md` interim back from
  disk. The `create_deck` template still asks for dot diagrams, so the pack's deck keeps them as
  dot text.
- The `outputBinding` → `@RequireNameMatch` chain (`Decker.kt:161, 163, 181, 194-196, 255`) — the
  named bindings thread `withDiagrams` and `withIllustrations` through the deterministic middle;
  the format chains steps by type alone, so the interim names have no key.
- The `FilePersister` saves (`Decker.kt:152-156, 173-177, 240-244`; `FilePersister.kt:22-38`) —
  every action writes its deck to the run's output directory; the pack's deck lives on the
  blackboard, and the `.raw.md` / `.withDiagrams.md` interims (`PresentationRequest.kt:32-39`)
  exist only to feed that middle.
- The `RagServiceReference("docs", …)` (`Decker.kt:89, 111, 143`; `RagConfiguration.kt`) — every
  prompted action attaches the RAG service over the docs the shell's `loadDocs` ingests
  (`DeckerShell.kt:27-32`, `DataManager.kt:30`); a step has no key for a RAG reference.
- `presentationRequest.llmReferences` and the `ReferenceSpec` family (`ReferenceSpec.kt:24-64`;
  `Decker.kt:90, 112, 142`) — the request's references become `LlmReference`s through the coding
  tools: `GitHubRepository` clones the repo, `Api` extracts a classpath API. The pack's request
  carries no references, and the prompts' "find tools … within the given references" and
  "findPatternInProject tool" wording stays, unbacked.
- The `coStar` persona (`PresentationRequest.kt:23-24`) — context, objective, style, tone and
  audience contributed to every prompt through `PromptContributor`; a step has no persona key.
- The four role personas and the per-role models (`Decker.kt:50-52`; `application.yml`: planner
  `gpt-4.1`, researcher `gpt-4.1-mini`, creator `claude-3-7-sonnet`, illustrator `gpt-4.1-mini`;
  `Decker.kt:205-209` `LlmOptions(byRole("illustrator")).withTemperature(.3)`) — role, goal and
  backstory per actor, a cheaper model for research than for planning, a temperature on the
  illustrator. The manifest's `defaultModel` is pack-wide and a step-level `llm` key is not
  preserved.
- The `deck` shell command's YAML entry and the `loadDocs` ingestion (`DeckerShell.kt:27-64`) — a
  file-based entry with no HITL or ingestion step type; the pack derives the request from the
  `UserInput` instead.

**Not expressible in the spec format — changes what the run does.**

- `researchTopics`' `parallelMap` fan-out (`Decker.kt:106-108`, `concurrencyLevel` 10) — one
  `ResearchReport` per topic, concurrently; the pack's `researchTopics` covers every topic in one
  call, and the per-topic `Topic:` / `Questions:` structure folds into the flattened `ResearchTopics`
  string.
- `addIllustrations`' per-slide fan-out and guard (`Decker.kt:200, 210-213`) — the source illustrates
  only the slides whose content contains `ILLUSTRATE:`, one call per slide, and only when
  `autoIllustrate` is set; the pack illustrates the whole deck in one call, unconditionally — the
  template's own "If a slide contains an HTML comment" wording is what now does the filtering, and
  the `autoIllustrate` flag is inert. The source also returns `withDiagrams` while saving the
  illustrated deck (`:245` against `:240-244`), so its named binding carried the pre-illustration
  deck and only the file on disk carried the illustrations; the pack's chain carries the amended
  deck itself.
- `definePresentation` is the pack's own step — upstream reads the fields from the YAML file, and
  the operator-supplied image map and references are not derived from a natural-language request;
  the pack's request carries images only where the request itself names them.

**Goals not carried.** None — `convertToSlides` is the only `@AchievesGoal`. Its `FileArtifact`
output is the one thing the pack's goal does not carry: the conversion that returns the artifact is
deterministic, so the goal's output type is the `SlideDeck`.
