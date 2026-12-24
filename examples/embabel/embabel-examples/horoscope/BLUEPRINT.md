# Horoscope star news finder

An agent that writes an amusing, personalised writeup for a named person by combining their daily
horoscope with current news stories relevant to that reading. A run is asked something like
`x "Find horoscope news for Alice who is a Gemini"` (`README.md:309`); the agent takes the person and
their sign, obtains today's reading, looks for news that fits it, and returns a Markdown writeup with
links. The example ships the same agent twice, once in Java and once in Kotlin, and the repository's
own description of the flow is `README.md:296-302`.

Sources:

- `examples-java/src/main/java/com/embabel/example/horoscope/StarNewsFinder.java` — `@Agent`
  `JavaStarNewsFinder` (`:41-45`)
- `examples-kotlin/src/main/kotlin/com/embabel/example/horoscope/StarNewsFinder.kt` — the same agent,
  `@Agent` `KotlinStarNewsFinder` (`:94-98`), with its own copies of the four records (`:45`, `:57`,
  `:67`, `:75`)
- `examples-java/src/main/java/com/embabel/example/horoscope/{Horoscope,StarPerson,Starry,Writeup}.java`
  — the Java records
- `examples-java/src/main/java/com/embabel/example/horoscope/NewsFeedService.java` — the RSS feed reader
  (`:47`)
- `examples-common/src/main/kotlin/com/embabel/example/horoscope/HoroscopeService.kt` — the horoscope
  lookup (`fun interface` at `:26`, HTTP implementation at `:32-58`)
- `examples-common/src/main/kotlin/com/embabel/example/common/Effort.kt` — the thinking budget used per
  call (`:29-36`)

One agent, so one pack: `star-news-finder/`.

## Star news finder — `star-news-finder/`

### Entry point and goal

A run is asked to find horoscope news for a named person and returns a `Writeup` — Markdown text with
links. The exported goal is `starNewsWriteup`, output type `Writeup`.

Both sources put `@AchievesGoal` on the writeup action and nowhere else: Java `:140-146` (on
`writeup`, exported as `starNewsWriteupJava`) and Kotlin `:258-265` (on `starNewsWriteup`, exported as
`StarNewsWriteup`). The goal description is taken from Java `:141`; Kotlin `:259` differs only in the
opening verb. That is the entry point the example's own shell command and its MCP tool name
(`find_horoscope_news`, `README.md:768`) both ask for, so it is the goal the pack exports.

`extractStarPerson` is a `form` step producing `StarPerson` — the operator supplies the name and
sign at the form gate — but the goal does not plan: `writeup` needs `RelevantNewsStories` and
`Horoscope`, and `Horoscope` is produced only by an HTTP call. **Named finding** — see the first
bullet under **Not expressible**.

### Steps

| Step | In → out | What the prompt asks for |
| --- | --- | --- |
| `extractStarPerson` | — → `StarPerson` | Upstream a prompt: "Create a person from this user input, extracting their name and star sign" followed by the request text (Java `:94-96`, Kotlin `:181-184`). The pack carries it as a `form` step — the run parks and the operator submits the `StarPerson`, one control per property; the extraction prompt is not carried. |
| `findNewsStories` | `StarPerson`, `Horoscope` → `RelevantNewsStories` | Names the person and sign, quotes today's reading, then asks for web-tool search queries that turn up five relevant stories with URLs, steering away from astrology results. Kotlin `:224-240`. |
| `writeup` | `StarPerson`, `RelevantNewsStories`, `Horoscope` → `Writeup` | Summarise the horoscope amusingly, then the news, end with a surprising signoff, 100 words, Markdown with links. Kotlin `:276-290`. |

`findNewsStories` carries `toolGroups: [web]`, the role name `CoreToolGroups.WEB` resolves to
(`CoreToolGroups.WEB == "web"` in `embabel-agent-api` 1.5.4), declared at Kotlin `:222`. The
deployment must register that role for the step to actually be handed web tools.

The writeup step is named `writeup` after the Java method (`StarNewsFinder.java:148`); the Kotlin
method is `starNewsWriteup` (`StarNewsFinder.kt:267`). Its prompt is the Kotlin one, because that
version asks the model for a typed `Writeup` (`createObject`, `StarNewsFinder.kt:275`); the Java
version asks for free text (`generateText`, `StarNewsFinder.java:176`) and post-processes it.

### Types

- `StarPerson` — `name`, `sign` (Java `StarPerson.java:27-29`, where `sign` carries
  `@JsonPropertyDescription("Star sign")`; Kotlin `StarNewsFinder.kt:57-62`, which implements the
  framework's `Person`)
- `Horoscope` — `summary` (Java `Horoscope.java:18`; Kotlin `StarNewsFinder.kt:67`)
- `RelevantNewsStories` — `items`. The framework type
  `com.embabel.agent.domain.library.RelevantNewsStories` holds `items: List<NewsStory>`, and `NewsStory`
  is itself a record (`url`, `title`, `summary`), so the list is flattened to a single `string` holding
  one `- <url>: <summary>` line per story, which is the form the source interpolates
  (`StarNewsFinder.kt:287`, `StarNewsFinder.java:153-155`). The story titles are lost by the flattening,
  which is why the Java sources section (below) cannot be rebuilt.
- `Writeup` — `text` (Java `Writeup.java:24`, whose `getContent()` returns `text`). The Kotlin record's
  component is `content` (`StarNewsFinder.kt:75-77`).

Not declared: `Starry` (Java `Starry.java:22`, Kotlin `StarNewsFinder.kt:45-49`) and `Person`/
`PersonImpl`, which only the two uncarried actions below use.

### Not expressible in the spec format

- **The horoscope lookup.** `retrieveHoroscope` calls
  `horoscopeService.dailyHoroscope(starPerson.sign())` with no prompt (Java `:101-104`, Kotlin
  `:196-198`; the service is `HoroscopeService.kt:26-28`, HTTP-backed at `:47-57`). Every spec step is
  prompt-backed, so it has no form. What the pack does instead: `Horoscope` stays a declared input of
  `findNewsStories` and `writeup` with no producer, so those prompts stay verbatim and a run has to
  supply a `Horoscope` for the planner to satisfy them. Rewriting either prompt to tell the model to
  fetch the reading would change the source text, which the pack does not do.
- **The star-sign form.** `makeStarry` interrupts for a form submission — `WaitFor.formSubmission`
  (Java `:75-79`, call at `:77`) and `fromForm` (Kotlin `:141-145`, call at `:145`) — with `Starry`
  typed as a form field (`@Text(label = "Star sign")`, `Starry.java:22`, `StarNewsFinder.kt:46`). The
  pack's HITL leg is now the `extractStarPerson` `form` step, which always parks and asks for the name
  and sign — but that is the extraction path turned into a form, not `makeStarry`'s fallback: a run
  whose request already named the person is asked anyway, and the `cost = 100.0` that priced
  `makeStarry` (Java `:75`, Kotlin `:141`) is carried nowhere.
- **The assembler.** `assembleStarPerson(Person, Starry)` is a constructor call (Java `:81-87`, Kotlin
  `:157-165`).
- **`extractPerson`.** Prompt-backed (Java `:63-73`, Kotlin `:121-129`) and producing the framework's
  `Person` via `PersonImpl`, but its only consumers are the two actions above, so carrying it would add
  a step whose output feeds nothing.
- **The Java news feed.** `findNewsStories` (Java `:106-133`) fetches an RSS feed in code
  (`newsFeedService.latestStories(ai)` at `:111`, whose implementation at `NewsFeedService.java:63-113`
  either drives a wrapped MCP `fetch`/`fetch_html` tool or reads the feed directly, and parses the XML at
  `:171-203`), builds an indexed catalog in code (`:112-114`), asks the model only for zero-based
  indices into it (`:118-126`, into the private record `NewsSelection` at `:135`), rejects invalid
  indices in code (`:127-130`) and indexes the list itself (`:131-132`). A step is one prompt producing
  its output type, so this shape has no form; the pack carries the Kotlin prompt instead, which asks for
  the stories from web tools.
- **Per-call LLM options.** `withLlmByRole("best")` (Java `:92`), `withDefaultLlm()` (Java `:66`) and
  `LlmOptions.withDefaultLlm().withThinking(Effort.LOW)` (Kotlin `:124`),
  `LlmOptions.withModel(defaultLlm).withThinking(Effort.LOW).withTimeout(Duration.ofMinutes(3)))`
  (Java `:116`), `withFirstAvailableLlmOf(CLAUDE_SONNET_5_5, GPT_41_MINI, defaultLlm).withTimeout(3 min)`
  (Java `:173-175`), `withLlm(model)` (Kotlin `:220`) and `.withTemperature(0.9)` (Kotlin `:273-274`).
  `Effort.LOW`/`MEDIUM` are thinking token budgets (`Effort.kt:32-35`). The step-level `llm` key now
  carries scalar model options, but `withLlmByRole("best")` sat on `extractStarPerson`, which the pack
  now carries as a `form` step whose keys carry no `llm`, so it is carried nowhere either; the
  thinking effort, the timeout, the first-available criteria and the configuration-read models have no
  scalar form and are not carried. The pack declares no
  `defaultModel` either, because the sources read theirs from configuration
  (`embabel.models.default-llm`, Java `:56`; `star-news-finder.model`, default `gpt-4.1-mini`, Kotlin
  `:101`).
- **Configuration values inside prompts.** `storyCount` (`${star-news-finder.story.count:5}`, Java `:56`,
  Kotlin `:105`) and `wordCount` (`${star-news-finder.word.count:100}`, Kotlin `:107`) are interpolated
  into the prompts at Kotlin `:229` and `:278`. A `{{var}}` binds only to a declared input type, so the
  pack writes the sources' defaults — 5 and 100 — as literals.
- **Remote publication and starting inputs.** `@Export(remote = true, name = "starNewsWriteupJava",
  startingInputTypes = {StarPerson.class, UserInput.class})` (Java `:142-145`) and
  `Export(remote = true, name = "StarNewsWriteup", startingInputTypes = [StarPerson::class])` (Kotlin
  `:260-264`). The format now carries these declarations — `remote`, `exportName` and
  `startingInputTypeNames` on the goal — but the two sources disagree (a different export name, one
  starting type against two), so the pack declares no single export; putting it over MCP or A2A
  would in any case be a host-side leg, not a pack key.
- **Call ids.** `withId("select_news_stories")` (Java `:117`) and
  `withId("StarNewsFinder.FindNewsStories")` (Kotlin `:221`).
- **The writeup's sources block.** The Java version appends a `### Sources` section it builds in code,
  escaping `[`/`]` in titles and percent-encoding parentheses in URLs (Java `:177-181`). The Kotlin
  version appends nothing and lets the prompt ask for links. The pack carries the prompt; that appended
  block is not carried.
- **Spring wiring and agent metadata.** Constructor injection of the two services plus the two `@Value`
  properties (Java `:52-61`, Kotlin `:99-109`), `beanName` (Java `:44`, Kotlin `:97`) and `scan = true`
  (Kotlin `:96`).
- **Framework domain types as data.** `RelevantNewsStories`/`NewsStory` and `Person` are platform classes,
  not pure data; `RelevantNewsStories` is declared as a pure-data stand-in with its `items` list
  flattened to a string, and `Person` is not declared at all.

### Goals not carried

None. Each source declares exactly one `@AchievesGoal` (Java `:140`, Kotlin `:258`) and both describe the
same writeup, so nothing is dropped on that axis. The two `@Agent` declarations are the same agent, not
two, so the example yields one pack.
