# Market intelligence

`MarketIntelligenceAgent` produces a structured market intelligence report for a company, sector
or market segment. It parses a subject and a region out of freeform input, searches the web for
recent news, competitor moves and industry disruptions, and turns that intelligence into a SWOT
analysis, a competitive landscape, five key trends and a four-sentence executive summary.

Sources: `examples-java/src/main/java/com/embabel/example/secured/MarketIntelligenceAgent.java`
(Java) and `examples-kotlin/src/main/kotlin/com/embabel/example/secured/MarketIntelligenceAgent.kt`
(Kotlin) — one agent in two languages, one spec. Its domain types are declared once, for both
languages, in `examples-common/src/main/kotlin/com/embabel/example/secured/MarketIntelligenceTypes.kt`.

`NewsDigestAgent` sits in the same `secured` package because the secured MCP server app deploys
both (`README.md` §Secured MCP Server Mode, lines 785-790, lists the two agents and their
authorities). Neither agent references the other, so the package is a deployment grouping, not a
collaboration, and each agent gets its own folder rather than one shared multi-agent specification.

## Entry point and goal

A run is asked — as `UserInput` — for a company, sector or market segment, optionally with a
geographic region, and returns a `MarketIntelligenceReport`: subject, region, executive summary,
SWOT entries, competitor insights, key trends.

The exported goal is the `synthesiseReport` action
(`MarketIntelligenceAgent.java:136-144`, `MarketIntelligenceAgent.kt:130-138`). Its `@Export`
declares `remote = true`, `name = "marketIntelligenceReport"` and
`startingInputTypes = {UserInput}` (`.java:140-142`). Upstream `GoalSpec.emit` builds
`Export(local = true, startingInputTypes = setOf(UserInput::class.java))` and nothing else
(verified in `embabel-agent-spec` 1.5.3: the emit body constructs `Export` with a null name,
defaulted `remote`, `local = true`, and `setOf(UserInput::class.java)`). The declared starting input
type is exactly the one `GoalSpec` hardcodes, so the goal **is** expressible: it carries as a local
exported goal. What those annotations lose is `remote = true` and the tool name — see below.

## Steps

| Step | In → out | What the prompt asks for |
|---|---|---|
| `parseSubject` | `UserInput` → `AnalysisSubject` | Company/sector/segment plus region from the raw input, defaulting the region to Global |
| `gatherIntelligence` | `AnalysisSubject` → `RawIntelligence` | Web search for news in the last 90 days, competitor moves, trends and disruptions; at least 400 words |
| `swotAnalysis` | `AnalysisSubject`, `RawIntelligence` → `SwotEntryList` | 2-3 entries per SWOT category, each with a category and a description |
| `competitorInsights` | `AnalysisSubject`, `RawIntelligence` → `CompetitorInsightList` | Top 4 competitors or comparable entities, each with a recent development or positioning insight |
| `keyTrends` | `AnalysisSubject`, `RawIntelligence` → `KeyTrendList` | The 5 most significant trends, one sentence each |
| `synthesiseReport` | `AnalysisSubject`, `SwotEntryList`, `CompetitorInsightList`, `KeyTrendList` → `MarketIntelligenceReport` | A 4-sentence executive summary for a senior decision-maker, from the SWOT and trend findings |

`gatherIntelligence` carries `toolGroups: [web]`, which is the transcription of
`.withToolGroup(CoreToolGroups.WEB)` (`.java:99`, `.kt:97`). A step's tool group is a request for a
role the deployment registers, so the run's trust tier still decides whether the web tools are
actually in play.

`swotAnalysis`, `competitorInsights` and `keyTrends` are the three list-building calls inside the
one `synthesiseReport` method (`.java:153`, `:167`, `:181`); `synthesiseReport` keeps the method
name for the step that carries the fourth call (`.java:195`).

## Types

- `AnalysisSubject` — `subject`, `region`: what to analyse and where.
- `SwotEntry` — `category`, `description`: one SWOT observation.
- `SwotEntryList` — `items`: the SWOT entries.
- `CompetitorInsight` — `name`, `insight`: one competitor observation.
- `CompetitorInsightList` — `items`: the competitor insights.
- `KeyTrendList` — `items`: the key trend sentences.
- `RawIntelligence` — `content`: the raw intelligence summary. Stands in for the `String` the source
  returns and passes between actions; see below.
- `MarketIntelligenceReport` — `subject`, `region`, `executiveSummary`, `swot`, `competitors`,
  `keyTrends`, `content`. The goal output.

`SwotEntryList.items`, `CompetitorInsightList.items`, `KeyTrendList.items` and the report's `swot`,
`competitors` and `keyTrends` are `List<…>` in the source and are flattened to `string` here:
nested object properties are not supported by the generated JSON schema. The element records
(`SwotEntry`, `CompetitorInsight`) are declared so their fields stay documented, but no step names
them as an input or output, because the lists that carry them are flattened.

## Not expressible in the spec format

- **`@SecureAgentTool("hasAuthority('market:admin')")`** — `.java:55`, `.kt:51`. A Spring Security
  SpEL gate on every action in the class, enforced by the MCP server module. The format has no
  security key, and the spec's goal is local-only, so there is no MCP tool to gate.
- **`@Export(remote = true, name = "marketIntelligenceReport")`** — `.java:140-141`, `.kt:134-135`.
  `GoalSpec.emit` hardcodes `local = true` with a null name, so the spec's goal is not published
  over MCP or A2A and loses its tool name.
- **`@Agent(description = …)`** — `.java:51-54`, `.kt:47-50`. `manifest.yml` carries `name`,
  `version` and optional planner and model; there is no agent-level description field, so that
  sentence has nowhere to go. The goal's own description comes from `@AchievesGoal`
  (`.java:136-138`) and does carry.
- **`String` as a value passed between actions** — `gatherIntelligence` returns `String`
  (`.java:96`, `.kt:92-94`) and `synthesiseReport` takes a `String rawIntelligence` parameter
  (`.java:146-149`, `.kt:140-144`). A step's input and output types must be framework I/O types or
  files in `types/`, and `String` is neither — `AgentSpecValidator.defaultFrameworkTypes()` names
  only `UserInput`, `SystemInput`, `BackgroundMessage` and `AssistantMessage`. The spec names that
  value `RawIntelligence` (`types/RawIntelligence.yml`, one `content` string) so the gathering step
  and its three consumers keep their prompts word for word. `BackgroundMessage` is the other
  nameable option — it is a framework type and it carries text in `content` — but it is the
  framework's conversational message type rather than this pipeline's artifact, so a step that
  outputs it names a type the run may already hold from the conversation, which is exactly the state
  in which a planner stops needing the search step. A name the spec owns cannot be pre-satisfied.
- **Four model calls inside one `@Action`** — `.java:152-205`, `.kt:146-196`. Every spec step is
  prompt-backed with one prompt, so the method is split into four steps, one per `createObject`.
  `swotAnalysis`, `competitorInsights` and `keyTrends` are names for those calls, not method names;
  only `synthesiseReport` is a method name.
- **The final assembly** — `return new MarketIntelligenceReport(subject.getSubject(), …, summary)`
  (`.java:215-223`, `.kt:198-206`). The output object is constructed in code, not prompted, so the
  construction itself drops out. The step survives as a prompt-backed step carrying the last of the
  method's four prompts (`.java:193-204`), which asks for the executive summary; the report's other
  fields are expected from the steps that already produced them. `CompetitorInsightList` is
  declared on that step although no prompt names it — that field is copied by the assembly code and
  by no model call — and it is kept so the competitor step feeds the goal rather than dead-ending.
- **The list joins inside the summary prompt** — `.java:200-204` maps each SWOT entry to
  `"category: description"` and joins with `"; "`, and joins the trends the same way (`.kt:193-194`).
  Those expressions are code between the model call and its inputs; the spec binds the lists
  directly as `{{swotEntryList.items}}` and `{{keyTrendList.items}}`.
- **Per-call LLM options** — `.withLlm(LlmOptions.withDefaultLlm().withThinking(Effort.LOW))` on
  all six calls (`.java:71`, `:98`, `:152`, `:166`, `:180`, `:194`; `.kt:69`, `:96`, `:146`, `:159`,
  `:172`, `:185`). The step-level `llm` key is not emitted, and the manifest's `defaultModel` is
  spec-wide, so the thinking-effort setting is lost.

## Goals not carried

None. The agent declares exactly one `@AchievesGoal`, on `synthesiseReport`, and that is the
goal the spec exports.
