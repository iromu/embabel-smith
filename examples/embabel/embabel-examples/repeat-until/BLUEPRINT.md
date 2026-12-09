# Repeat until satisfied

A repeat-until agent: it writes a story from the user's input, a reviewer scores that story for
creativity and relevance, and the writer goes round again with the reviewer's feedback until the
reviewer is satisfied. The class comment says it plainly — "Demonstrates a repeat-until agent that
uses feedback" — and the `@Agent` description is "Keep writing stories until the reviewer is
satisfied".

Source: `examples-java/src/main/java/com/embabel/example/repeatuntil/ReviseStoryUntilSatisfied.java`
(`@Agent` at line 34, `@AchievesGoal` and `@Action` at lines 37-38) and
`examples-java/src/main/java/com/embabel/example/repeatuntil/GoatWriterConfig.java`. There is no
Kotlin twin. The package holds two agents that do not collaborate, so only the first is carried as
a pack; see the second agent below.

## Agent: `repeat-until`

### Entry point and goal

A run is given the user's input (`UserInput`) and returns a `Story`. The goal is the `@AchievesGoal`
on `rewriteUntilSatisfied` (line 37), description "We have a story" — the only goal the class
declares, so it is the exported goal, with `Story` as its output type, as in the source.

### Steps

| Step | In → out | What the prompt asks for |
| --- | --- | --- |
| `writeStory` | `UserInput` → `Story` | Write a creative story inspired by the user input |
| `reviseStory` | `UserInput`, `TextFeedback` → `Story` | The same, plus "Consider the following feedback:" and the previous attempt's feedback |
| `reviewStory` | `Story`, `UserInput` → `TextFeedback` | Review and score the story for creativity and relevance to the user input |

The class declares one `@Action` (line 39), so no step name here is a method name. The two prompts
are the loop's writer and evaluator lambdas (lines 55-62 and 64-76); `writeStory` and `reviseStory`
are the writer's single prompt, split in two because line 54 inserts the feedback sentence only when
there is a previous attempt, and a step's prompt is fixed. All three carry `canRerun: true`, which
is what the builder's task and evaluator actions carry (platform, `RepeatUntilAcceptable` lines 145
and 180). `reviseStory` names `{{textFeedback}}` whole because line 54 concatenates the
`TextFeedback` object, score included, not its `feedback` field.

### Types

- `Story` — the `text` of the story (the record at line 28).
- `TextFeedback` — a `score` (0 to 1) and the `feedback` text. It is the platform's
  `com.embabel.agent.api.common.workflow.loop.TextFeedback`, declared here as data because it is
  not one of the framework I/O types.

### What drives the repetition, in the source

The action body (lines 44-78) is not a prompt: it builds
`RepeatUntilAcceptableBuilder.returning(Story.class).withMaxIterations(7).withScoreThreshold(.8)`
(lines 48-51), gives it a writer lambda and an evaluator lambda, and runs the result as a sub-process
of the action (`build().asSubProcess(actionContext, Story.class)`, lines 77-78). Inside the platform
that builder expands into its own agent scope of three actions and two computed conditions: a task
action (`canRerun = true`) that writes an attempt, an evaluator action (`canRerun = true`) that turns
the attempt into `TextFeedback`, and a consolidate action that ends the loop by returning
`bestSoFar().result`. The gate is a computed condition, true when the latest feedback's score has
reached 0.8 — the `withScoreThreshold(.8)` at line 51 is the default acceptance rule,
`feedback.score >= scoreThreshold` — or when the attempt count has reached 7 (`withMaxIterations(7)`,
line 50), in which case the loop gives up and hands over the best attempt it saw. Attempts accumulate
in an `AttemptHistory` bound to the blackboard, which the lambdas read through `lastAttempt()` and
`resultToEvaluate()`.

So `canRerun` on a step is not enough to reproduce it. `canRerun` makes an action *re-runnable*; the
decision to run it again lives in a computed condition comparing a score to a threshold and in an
iteration counter that the format has no key for, and the loop's terminal action is a non-prompting
action that selects the best attempt. What the pack does carry is the cycle: `writeStory` produces
`Story`, `reviewStory` turns a `Story` into `TextFeedback`, `reviseStory` turns that back into a
`Story`, all three `canRerun: true`, so a planner can take the loop more than once. It cannot be
told to stop at a score, cannot be told to stop after seven turns, and does not return the best
attempt — it returns the last one.

### Not expressible in the spec format

- **The repeat-until builder** — `RepeatUntilAcceptableBuilder.returning(Story.class) … .build()
  .asSubProcess(actionContext, Story.class)` (lines 48-51, 63-78). A programmatic agent: an inner
  scope assembled in code and invoked as a sub-process. The spec module names no planner, has no
  sub-process and no loop construct, and a scope built by a builder is not data.
- **`withMaxIterations(7)` and `withScoreThreshold(.8)`** (lines 50-51) — a repetition cap and an
  acceptance threshold. Step keys are `pre`, `post`, `cost`, `value`, `canRerun`, `nullable`,
  `toolGroups`, `references`; neither number has a key, so neither survives.
- **The two computed conditions of the loop** — the platform's `RESULT_WAS_BOUND_LAST` and
  `ACCEPTABLE` conditions, which the builder deploys with its inner scope and which gate the task,
  the evaluator, the consolidate action and the inner goal. They are computed from the blackboard in
  Kotlin, `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()`, and writing their names in
  `pre`/`post` would be a silent no-op, so none is written.
- **`AttemptHistory` and its reads** — `context.lastAttempt()` (line 53) and
  `context.getResultToEvaluate()` (line 73) read a mutable blackboard object rather than a typed
  input. The pack binds the feedback and the story as declared inputs of the steps that need them,
  which fixes what the loop chose at run time.
- **The `lastAttempt != null` conditional** (line 54) — the writer's prompt gains the feedback
  sentence only after the first attempt. A step's prompt is one template, so the branch becomes two
  steps rather than a conditional prompt.
- **Per-action LLM options** — `LlmOptions.withModel(OpenAiModels.GPT_41_MINI)` for the writer and
  for the reviewer (lines 44-47), and the comment at lines 42-43 about the temperature that is no
  longer accepted: an LLM-option surface per call, with no step-level `llm` key and only a pack-wide
  `defaultModel`. The manifest names no model.
- **`createObject(…, Story.class)` / `createObject(…, TextFeedback.class)`** (lines 55-62, 64-75) —
  the response type is passed to the call. The pack states it as `outputTypeName`, which is the
  format's form of the same fact; the platform classes are replaced by the `types/` declarations.

### Second agent in the same package: `GoatWriter` (no pack)

`GoatWriterConfig` is a `@Configuration` whose `@Bean goatWriter()` (lines 33-37) returns an
`Agent` built by `RepeatUntilAcceptableBuilder.returning(Goat.class).withMaxIterations(3)` with its
own writer prompt — "Describe a goat in 200 words. Be creative." plus a `Feedback:` line (lines
41-52) — and its own evaluator prompt, which scores a goat description for creativity and detail and
requires the goat to have a name (lines 54-64), finished with
`buildAgent("GoatWriter", "Write a description of a goat")` (lines 65-66). It has its own record
(`Goat(String description)`, line 27), its own LLM options (`OpenAiModels.GPT_6_LUNA` for the
writer, `LlmOptions.withDefaultLlm().withThinking(Effort.LOW)` for the evaluator, lines 45 and 55),
and no score threshold, so it defaults to 0.9. It neither invokes nor feeds `ReviseStoryUntilSatisfied`,
so it is an independent agent and would live in its own pack folder. It has none: its declaration is
a bean factory method that assembles an agent scope in code — a programmatic agent, with the same
builder, conditions and caps listed above — which the spec format has no form for. The example's
point for that class is the bean-as-agent mechanism itself ("Show how a bean definition will be
picked up as an agent", line 31), which is a Spring fact rather than a pack fact.
