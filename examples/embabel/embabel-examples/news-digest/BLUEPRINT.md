# News digest

`NewsDigestAgent` researches a topic on the web and returns a curated news digest: the five most
recent and relevant items, each with a headline, a short summary and a source URL, plus a
three-sentence editorial narrative across them.

Sources: `examples-java/src/main/java/com/embabel/example/secured/NewsDigestAgent.java` (Java) and
`examples-kotlin/src/main/kotlin/com/embabel/example/secured/NewsDigestAgent.kt` (Kotlin) — one
agent in two languages, one spec. Its domain types are declared once, for both languages, in
`examples-common/src/main/kotlin/com/embabel/example/secured/NewsDigestTypes.kt`.

`MarketIntelligenceAgent` sits in the same `secured` package because the secured MCP server app
deploys both (`README.md` §Secured MCP Server Mode, lines 785-790, lists the two agents and their
authorities). Neither agent references the other, so the package is a deployment grouping, not a
collaboration, and each agent gets its own folder rather than one shared multi-agent specification.

## Entry point and goal

A run is asked — as `UserInput` — to research a topic, optionally narrowed to a focus area, and
returns a `NewsDigest`: the topic, the curated items, and the editorial narrative as its content.

The exported goal is the `produceDigest` action (`NewsDigestAgent.java:96-103`,
`NewsDigestAgent.kt:92-98`). Its `@Export` declares `remote = true`, `name = "newsDigest"` and
`startingInputTypes = {UserInput}` (`.java:99-101`). Upstream `GoalSpec.emit` builds
`Export(local = true, startingInputTypes = setOf(UserInput::class.java))` and nothing else
(verified in `embabel-agent-spec` 1.5.3: the emit body constructs `Export` with a null name,
defaulted `remote`, `local = true`, and `setOf(UserInput::class.java)`). The declared starting input
type is exactly the one `GoalSpec` hardcodes, so the goal **is** expressible: it carries as a local
exported goal. What those annotations lose is `remote = true` and the tool name — see below.

## Steps

| Step | In → out | What the prompt asks for |
|---|---|---|
| `extractTopic` | `UserInput` → `NewsTopic` | The research topic, and a focus area captured separately when the input names one |
| `digestItems` | `NewsTopic` → `DigestItemList` | Web search for the 5 most recent and relevant items, each with a headline, a 2-3 sentence summary and a source URL; narrows to the focus area when there is one |
| `produceDigest` | `NewsTopic`, `DigestItemList` → `NewsDigest` | A 3-sentence editorial summary of the retrieved items, concise and objective |

`digestItems` carries `toolGroups: [web]`, the transcription of `.withToolGroup(CoreToolGroups.WEB)`
(`.java:112`, `.kt:111`). A step's tool group is a request for a role the deployment registers, so
the run's trust tier still decides whether the web tools are in play.

`digestItems` and `produceDigest` are the two `createObject` calls inside the single
`produceDigest` method (`.java:113` and `:124`); `produceDigest` keeps the method name for the step
that carries the second call.

## Types

- `NewsTopic` — `topic`, `focusArea`: what to research and an optional narrowing within it.
- `DigestItem` — `headline`, `summary`, `url`: one news item.
- `DigestItemList` — `items`: the curated items.
- `NewsDigest` — `topic`, `items`, `content`. The goal output.

`DigestItemList.items` and `NewsDigest.items` are `List<DigestItem>` in the source and are flattened
to `string` here: nested object properties are not supported by the generated JSON schema.
`DigestItem` is declared so its fields stay documented, but no step names it as an input or output,
because the lists that carry it are flattened.

## Not expressible in the spec format

- **`@SecureAgentTool("hasAuthority('news:read')")`** — `.java:50`, `.kt:48`. A Spring Security SpEL
  gate on every action in the class, enforced by the MCP server module. The format has no security
  key, and the spec's goal is local-only, so there is no MCP tool to gate.
- **`@Export(remote = true, name = "newsDigest")`** — `.java:99-100`, `.kt:95-96`. `GoalSpec.emit`
  hardcodes `local = true` with a null name, so the spec's goal is not published over MCP or A2A and
  loses its tool name.
- **`@Agent(description = …)`** — `.java:49`, `.kt:45-47`. `manifest.yml` carries `name`, `version`
  and optional planner and model; there is no agent-level description field, so that sentence has
  nowhere to go. The goal's own description comes from `@AchievesGoal` (`.java:96-97`) and does carry.
- **Two model calls inside one `@Action`** — `.java:111-136`, `.kt:109-130`. Every spec step is
  prompt-backed with one prompt, so the method is split into two steps, one per `createObject`.
  `digestItems` is a name for the first call, not a method name; `produceDigest` is a method name.
- **The final assembly** — `return new NewsDigest(topic.getTopic(), digestItemList.getItems(),
  narrative)` (`.java:140`, `.kt:132-136`). The output object is constructed in code, not prompted,
  so the construction itself drops out. The step survives as a prompt-backed step carrying the last
  of the method's two prompts (`.java:125-130`), which asks for the editorial narrative; `topic` and
  `items` are expected from the steps that already produced them, which is why the step declares
  `NewsTopic` and `DigestItemList` rather than only what the narrative prompt interpolates.
- **The focus-area conditional** — `String focusClause = !topic.getFocusArea().isBlank() ? "Focus
  specifically on: " + topic.getFocusArea() + "." : ""` (`.java:106-108`, `.kt:105-107`) builds a
  sentence in code and splices it into the search prompt. The spec writes that sentence in place as
  a Jinja conditional on `{{newsTopic.focusArea}}` (`steps/digestItems.yml`), so the wording and the
  "only when a focus area was given" behaviour survive; the test is Jinja truthiness rather than
  `isNotBlank()`, so a whitespace-only focus area now renders the sentence where the source dropped it.
- **The item join inside the narrative prompt** — `.java:131-135` renders each item as
  `"- " + headline + ": " + summary` and joins them with newlines (`.kt:128` does the same with
  `joinToString`). That formatting is code between the model call and its inputs; the spec binds the
  list directly as `{{digestItemList.items}}`.
- **Per-call LLM options** — `.withLlm(LlmOptions.withDefaultLlm().withThinking(Effort.LOW))` on all
  three calls (`.java:66`, `:111`, `:123`; `.kt:66`, `:110`, `:121`). The step-level `llm` key is not
  emitted, and the manifest's `defaultModel` is spec-wide, so the thinking-effort setting is lost.

## Goals not carried

None. The agent declares exactly one `@AchievesGoal`, on `produceDigest`, and that is the goal the
spec exports.
