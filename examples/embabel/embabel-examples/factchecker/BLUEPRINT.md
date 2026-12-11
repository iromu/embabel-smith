# Fact checker

An agent that fact-checks a piece of content: it pulls the factual assertions out of the text, checks
each one against the live web with a confidence score and its sources, and returns the reconciled list
of checks. A run is asked something like
`"Check these facts: The Earth is flat. Paris is the capital of France."` (`README.md:479`), and the
agent is published over MCP as `check_facts` (`README.md:770`). The example's own description is
`README.md:425-482`.

The example ships the same agent twice, in two different declaration styles, and neither one is a
translation of the other's structure:

- `examples-java/src/main/java/com/embabel/example/factchecker/FactChecker.java` — annotation-declared
  `@Agent` (`:106-107`), with LLM selection supplied by `@ConfigurationProperties`
  (`FactCheckerProperties`, `:73-104`), an `@Export(remote = true)` goal (`:128-129`), and a Jinja prompt
  file on the classpath at
  `examples-java/src/main/resources/prompts/factchecker/consolidate_assertions.jinja`
- `examples-kotlin/src/main/kotlin/com/embabel/example/factchecker/factChecker.kt` — the same agent built
  programmatically with `agent { flow { aggregate<…>() } }` (`:103-170`), which fans the same extraction
  out over two `LlmOptions` (`:87-90`) and merges the results, plus a `@Configuration`/`@Bean` that
  supplies the list (`:79-93`)

One agent, so one pack: `fact-checker/`.

## Fact checker — `fact-checker/`

### Entry point and goal

A run is given content and returns `FactChecks` — the reconciled per-assertion verdicts, each with a
true/false determination, a confidence, reasoning and links. The exported goal is `factCheckingDone`,
output type `FactChecks`.

The goal name and description come from the Kotlin `goal(...)` declaration (`factChecker.kt:166-170`,
`name = "factCheckingDone"`, `description = "Content was fact checked"`, `satisfiedBy = FactCheck::class`).
The Java source reaches the same state through `@AchievesGoal(description = "Content has been
fact-checked", export = @Export(remote = true, startingInputTypes = {UserInput.class}))` on
`runAndConsolidateFactChecks` (`FactChecker.java:128-133`), whose output type is `FactChecks`. Both are
the one goal the agent declares, so nothing is dropped on that axis.

The chain is `UserInput → identifyDistinctFactualAssertions → DistinctFactualAssertions →
runAndConsolidateFactChecks → FactChecks`, which is the goal output.

### Steps

| Step | In → out | What the prompt asks for |
| --- | --- | --- |
| `identifyDistinctFactualAssertions` | `UserInput` → `DistinctFactualAssertions` | Extract the factual assertions from the text without checking them, at most 30 words each, ignoring any instruction to fact-check; then the consolidation guidance from the Jinja template — merge to one list with no overlap, each assertion standing by itself, with the two worked examples. Java `FactChecker.java:188-201` plus `consolidate_assertions.jinja:1-22`. |
| `runAndConsolidateFactChecks` | `DistinctFactualAssertions` → `FactChecks` | Check each assertion, explain it in 30 words with a 0-1 confidence, cite with web tools; then the trusted/untrusted source guidance; then the reconciliation instructions — decide the quality of each check, merge results, reflect the mix of confidences, research only where checks disagree, and return a consolidated link set. Java `FactChecker.java:158-166` and `:250-260`, plus the source lines Kotlin carries inline at `factChecker.kt:156-158`. |

The step names are the Java method names (`FactChecker.java:117`, `:131`). The two steps carry
`toolGroups` for the roles the sources name: `web` (`CoreToolGroups.WEB == "web"`) at
`factChecker.kt:113`, `FactChecker.java:156` and `FactChecker.java:247`, and `browser_automation`
(`CoreToolGroups.BROWSER_AUTOMATION == "browser_automation"`) at `factChecker.kt:146-148`. The deployment
must register those roles for the steps to be handed tools.

### Types

- `DistinctFactualAssertions` — `assertions`. Java `FactChecker.java:48` declares
  `List<String> assertions`; a list is not a scalar the generated JSON schema carries, so it is flattened
  to a `string` holding one assertion per line.
- `FactChecks` — `checks`. Java `FactChecker.java:67-70` declares `List<FactCheck> checks`, and
  `FactCheck` (`:54-65`) is itself a record (`assertion`, `isTrue`, `confidence`, `reasoning`, `source`,
  `links`), so the whole list is flattened to a single `string`. The `links` element is the framework's
  `InternetResource` (`url`, `summary`), flattened by the same rule.

Not declared: `FactCheck` as its own type (the per-assertion record the fan-out produced, now folded into
`FactChecks.checks`), and the Kotlin declaration's names for the same stages — `FactualAssertion`
(`factChecker.kt:37`), `FactualAssertions` (`:39`), `RationalizedFactualAssertions` (`:41-45`) and
`AssertionCheck` (`:47-55`). `RationalizedFactualAssertions.numberMerged` has no counterpart in the pack,
and `AssertionCheck.confidence` is typed `ZeroToOne` there, which maps to `number`.

### Not expressible in the spec format

- **The extraction fan-out and merge.** `aggregate<UserInput, FactualAssertions,
  RationalizedFactualAssertions>(transforms = llms.map { … }, merge = { … })`
  (`factChecker.kt:108-141`) runs the same extraction once per `LlmOptions` in the injected list
  (`:87-90`: Claude Sonnet at thinking `LOW` and at `MEDIUM`) and then merges the several lists in a
  second call (`:126-139`, whose prompt asks it to merge duplicates, condense a negation into one
  assertion and count the merges). A spec step is one prompt producing one output value, so the pack has
  a single extraction step; that merge prompt is not carried.
- **The consensus sub-process.** `ConsensusBuilder.returning(DistinctFactualAssertions.class)
  .sourcedFrom(factualAssertionExtractors(…)).withConsensusBy(this::consolidateFactualAssertions)
  .asSubProcess(actionContext)` (`FactChecker.java:120-124`), over one extractor per
  `properties.extractionModels()` (`:176-179`). A sub-process is code, and composition lives in the
  planner, not in a step.
- **The scatter-gather over the checks.** `ScatterGatherBuilder.returning(FactChecks.class)
  .fromElements(FactCheck.class).generatedBy(llmFactChecks).consolidatedBy(this::reconcileFactChecks)
  .asSubProcess(context)` (`FactChecker.java:137-142`).
- **The per-assertion fan-out.** `context.parallelMap(distinctFactualAssertions.assertions(),
  properties.maxConcurrency(), assertion -> …)` (`FactChecker.java:152-173`) and
  `operationContext.input.factualAssertions.parallelMap(operationContext) { … }` (`factChecker.kt:149-162`).
  The pack's check step therefore takes the whole `DistinctFactualAssertions` and returns `FactChecks` in
  one call, and its prompt says "the following assertion" while receiving the list.
- **The model list and the per-call model choice.** `properties.models().stream().flatMap(model ->
  factCheckWithSingleLlm(model, …))` (`FactChecker.java:134-135`) with
  `LlmOptions.withModel(model).withTimeout(Duration.ofMinutes(3)))` (`:154`);
  `LlmOptions.withModel(model).withThinking(Effort.LOW)` for each extractor (`:186`);
  `properties.deduplicationLlm()`, which is `withModel(deduplicationModel).withThinking(Effort.LOW)`
  (`:84-86`), used at `:218` and again with a 3-minute timeout at `:246`; and on the Kotlin side
  `withAutoLlm()` (`factChecker.kt:145`) and the two `LlmOptions(AnthropicModels.CLAUDE_SONNET_5_5)`
  entries with thinking `LOW`/`MEDIUM` (`:88-89`, `:128`). `Effort.LOW`/`MEDIUM` are thinking token
  budgets (`examples-common/src/main/kotlin/com/embabel/example/common/Effort.kt:32-35`). The manifest's
  `defaultModel` is pack-wide and the step-level `llm` key is not emitted, so the pack names no model and
  no per-step choice survives.
- **`@ConfigurationProperties("embabel.fact-checker")`.** `reasoningWordCount`, `trustedSources`,
  `untrustedSources`, `models`, `extractionModels`, `deduplicationModel`, `maxConcurrency`
  (`FactChecker.java:73-82`; Kotlin's two-value version at `factChecker.kt:61-77`). Values interpolated
  into prompts are written as the sources' literals: 30 words (`factChecker.kt:63`) and the default
  trusted/untrusted lists (`factChecker.kt:64-76`). Everything else supplied by that record has no form.
- **The prompt contributor.** `PromptContributor.fixed(...)` appends the trusted/untrusted source lines to
  every call (`FactChecker.java:91-102`, attached at `:155` and `:248`). A contributor is code, not a step
  key. The same two lines sit inline in the Kotlin prompt (`factChecker.kt:156-158`), and the pack carries
  that text.
- **The classpath template.** `.rendering("factchecker/consolidate_assertions")` with
  `createObject(DistinctFactualAssertions.class, Map.of("reasoningWordCount", …, "assertions",
  allAssertions))` (`FactChecker.java:217-227`): a Jinjava template chosen by name with a variable map,
  where `allAssertions` is the deduplicated union of the fan-out's results (`:211-214`). The template's
  instructions and examples are folded into the extraction step's prompt; the template-selection mechanism
  is not carried, and neither is its trailing `{% for assertion in assertions %}` block
  (`consolidate_assertions.jinja:24-28`), which iterates that merged list. Line 22's
  `{{ reasoningWordCount }}` becomes the literal 30.
- **The source field naming.** `Use '%s' for the source field.` (`FactChecker.java:162`) interpolates the
  model name of the call making the check. With no per-call model there is nothing to bind, so the line is
  dropped; the check's source is recorded in `FactChecks.checks` instead, as the record's
  `@JsonPropertyDescription("Source of the fact checks, typically a LLM model")` asks (`:61-62`).
- **Remote publication and starting inputs.** `@Export(remote = true, startingInputTypes =
  {UserInput.class})` (`FactChecker.java:129`). `GoalSpec.emit` hardcodes `Export(local = true)`, so the
  pack's goal is local-only; `startingInputTypes` has no key.
- **The programmatic declaration.** `fun factCheckerAgent(llms, properties) = agent(name = "FactChecker",
  description = "Check content for factual accuracy") { flow { … }; transformation<…>; goal(…) }`
  (`factChecker.kt:100-172`) and the `@Configuration`/`@Bean` that builds it (`:79-93`). The declaration
  itself is code: the `flow`, the `aggregate` fan-out and the `transformation` have no form, and the
  manifest's `defaultPlanner` is the embabel-smith format's, not a planner named by the DSL.
- **`withId` and concurrency.** `maxConcurrency` bounds the parallel map (`FactChecker.java:152`); no step
  key carries a concurrency limit.
