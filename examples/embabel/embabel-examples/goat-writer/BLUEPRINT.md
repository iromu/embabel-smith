# Goat writer

A repeat-until agent that writes a 200-word description of a goat, has that description scored for
creativity and detail, and goes round again with the reviewer's feedback until the score is high
enough. It is the same evaluator-optimizer mechanism as the neighbouring `ReviseStoryUntilSatisfied`,
declared a different way: the class comment says the point is "Show how a bean definition will be
picked up as an agent" (line 31), and the agent is a Spring bean — a factory method that assembles an
agent scope in code and returns it. There is no `@Agent`, no `@Action` and no `@AchievesGoal` in the
file, so an annotation sweep finds no agent here at all.

Source: `examples-java/src/main/java/com/embabel/example/repeatuntil/GoatWriterConfig.java`
(`@Configuration` at line 33, `@Bean public Agent goatWriter()` at lines 36-37, the build chain at
lines 38-64, `buildAgent("GoatWriter", "Write a description of a goat")` at lines 65-66). The result
record `Goat(String description)` is declared in the same file at line 27. There is no Kotlin twin and
no example README or script that names this agent, so nothing in the example designates an entry point
other than the bean method itself.

## Agent: `goat-writer`

### Entry point and goal

A run is asked to "Write a description of a goat" and returns a `Goat`. That sentence is the agent's
own description, the second argument of `buildAgent` (line 66); it is carried as the goal description,
and the source's agent name becomes the pack name. There is no goal method to carry, because there is
no method: the goal comes from the builder's scope, where the platform declares
`Goal("final-…Goat", "Satisfied with the final Goat", satisfiedBy = Goat)` with two computed
preconditions (`RepeatUntilAcceptable`, lines 276-284). The pack exports a goal on `Goat`, which is
the same fact in the form the format has; the preconditions cannot be carried. The scope declares
exactly one goal (`goals = setOf(resultGoal)`, line 295), so no goal is dropped.

### Steps

| Step | In → out | What the prompt asks for |
| --- | --- | --- |
| `writeGoat` | — → `Goat` | "Describe a goat in 200 words. Be creative." — nothing interpolated (lines 47-51) |
| `reviseGoat` | `TextFeedback` → `Goat` | the same request plus a `Feedback:` line carrying the previous attempt's feedback (line 43) |
| `evaluateGoat` | `Goat` → `TextFeedback` | evaluate a goat description for creativity and detail, require the goat to have a name, and give feedback of no more than 40 words on a scale from 0 to 1 (lines 56-63) |

No step name here is a method name — the class declares one method, the bean factory. The two writer
steps are the `repeating` lambda's single prompt (lines 41-53), split in two because line 43 adds the
feedback sentence only when there is a previous attempt and a step's prompt is one fixed template.
`writeGoat` declares no input type, because nothing user-supplied reaches that prompt: the loop
consumes `Unit` (`returning(Goat.class)` sets `inputClass = Unit`, `RepeatUntilAcceptableBuilder`
line 47, and the task action drops `Unit` from its preconditions, `RepeatUntilAcceptable`
lines 142-144). Declaring `UserInput` would bind a variable the prompt never names, which is
`PROMPT_IGNORES_DECLARED_INPUT`, so the run's request reaches the agent as its description rather
than as prompt text. The empty `%s` of the first attempt renders as blank lines after the request,
which is what `writeGoat`'s prompt is without them.

All three steps carry `canRerun: true`, which is what the builder's task action and evaluator action
carry (`RepeatUntilAcceptable` lines 145 and 180). `reviseGoat` names `{{textFeedback.feedback}}`
rather than the whole object because line 43 concatenates `lastAttempt.getFeedback()`, the text and
not the score. `evaluateGoat` names `{{goat}}` whole because line 63 interpolates
`context.getResultToEvaluate()`, the `Goat` object itself.

### Types

- `Goat` — the `description` of the goat (the record at line 27).
- `TextFeedback` — a `score` (0 to 1) and the `feedback` text. It is the platform's
  `com.embabel.agent.api.common.workflow.loop.TextFeedback` (imported at line 18, requested as the
  evaluator's response type at line 64), declared as data because it is not one of the framework I/O
  types. The `repeat-until` pack declares the same platform class under the same name; this pack
  carries its own copy because a pack must resolve its own type references, and the two files are
  deliberately the same shape.

### What drives the repetition, in the source

The bean body is not a prompt. It hands `RepeatUntilAcceptableBuilder.returning(Goat.class)
.withMaxIterations(3)` a writer lambda (lines 41-53) and an evaluator lambda (lines 54-64) and calls
`buildAgent`, which is `build().createAgentScope().createAgent(name, provider, description)`
(`WorkflowBuilder`, lines 60-71). Inside the platform the builder expands into a scope of three
actions and two computed conditions (`RepeatUntilAcceptable`, lines 136-297): a task action that
generates a `Goat` (`canRerun = true`, line 145), an evaluator action that turns a `Goat` into
`TextFeedback` (`canRerun = true`, line 180), and a consolidate action that ends the loop by returning
`bestSoFar().result` (lines 260-274). The gate is a computed condition, true when the latest
feedback's score has reached the threshold — with no `withScoreThreshold` call in this file that is
the builder's default, 0.9, against the rule `it.feedback.score >= scoreThreshold` (builder lines 38
and 125) — or when the attempt count has reached 3, in which case the loop gives up and hands over
the best attempt it saw (`RepeatUntilAcceptable`, lines 233-239). Attempts accumulate in an
`AttemptHistory` bound to the blackboard, which the lambdas read through `lastAttempt()` (line 42)
and `getResultToEvaluate()` (line 63).

So `canRerun` on a step is not enough to reproduce the loop. `canRerun` makes an action re-runnable;
deciding to run it again lives in a condition comparing a score to a threshold and in an iteration
counter, and the loop's terminal action prompts for nothing. What the pack carries is the cycle:
`writeGoat` produces `Goat`, `evaluateGoat` turns a `Goat` into `TextFeedback`, `reviseGoat` turns
that back into a `Goat`, all three `canRerun: true`, so a planner can take the round more than once.
It cannot be told to stop at a score, cannot be told to stop after three turns, and does not return
the best attempt — it returns the last one.

### Not expressible in the spec format

- **The bean-as-agent declaration** — `@Configuration` (line 33) and `@Bean public Agent
  goatWriter()` (lines 36-37) returning the result of `buildAgent` (lines 65-66). The agent is an
  object a Spring factory builds, and `buildAgent` is
  `build().createAgentScope().createAgent(…)` (`WorkflowBuilder` lines 60-71): an opaque scope
  (`RepeatUntilAcceptable` line 296) with a machine-generated name (line 288). The spec format's unit
  is a directory of YAML that a host deploys, with no bean, no `Agent` instance and no container
  sweep, which is exactly why an `@Agent` scan misses this example.
- **The repeat-until builder** — `RepeatUntilAcceptableBuilder.returning(Goat.class) … .buildAgent(…)`
  (lines 38-40, 65). A programmatic agent: the loop is an inner scope assembled in code. The spec
  module names no planner and has no loop or sub-process construct, and the manifest's
  `defaultPlanner` is the embabel-smith format's rather than upstream's. The pack carries the cycle of three
  re-runnable steps instead.
- **`withMaxIterations(3)`** (line 40) — a repetition cap the platform's acceptance condition compares
  the attempt count against (`RepeatUntilAcceptable` lines 233-239). Step keys are `pre`, `post`,
  `cost`, `value`, `canRerun`, `nullable`, `toolGroups`, `references`; a count has no key, so the
  pack will keep cycling as long as the planner wants. Absent the call, the platform default is 5
  (`RepeatUntilAcceptableBuilder` line 36).
- **The score threshold the builder computes** — no `withScoreThreshold` call appears in the file, so
  the default `DEFAULT_SCORE_THRESHOLD = 0.9` applies (builder line 38) under the acceptance rule
  `it.feedback.score >= scoreThreshold` (builder line 125). No key holds a threshold, so the pack
  cannot be told when a description is good enough to stop on.
- **The `lastAttempt != null` conditional** (line 43) — the writer's prompt gains the `Feedback:` line
  only after the first attempt. A step's prompt is one template, so the branch becomes two steps
  rather than a conditional prompt.
- **`AttemptHistory` and its reads** — `context.lastAttempt()` (line 42) and
  `context.getResultToEvaluate()` (line 63) read a mutable blackboard object bound once by the task
  action (`RepeatUntilAcceptable` lines 43-83, 152, 320, 376) rather than a typed input. The pack
  binds the feedback and the description as declared inputs of the steps that need them, which fixes
  at deploy time what the loop chose at run time.
- **The consolidate action** — the step that ends the loop is
  `bestSoFar().result` (`RepeatUntilAcceptable` lines 260-274, with `bestSoFar` at line 66): it
  prompts for nothing and selects the highest-scoring attempt. Every spec step is prompt-backed
  (invariant 3), so there is no form for it, and a run of the pack returns the last `Goat` the writer
  produced rather than the best.
- **The two computed conditions** — `RepeatUntilAcceptable_acceptable` and
  `RepeatUntilAcceptable_resultWasBoundLast` (lines 219-258, names at 301-302), attached as the task
  action's `post` (line 139), the evaluator's `pre` and `post` (lines 176-177), the consolidate
  action's `pre` (line 263) and the goal's preconditions (lines 280-283). `StepSpecAgentScopeBuilder`
  deploys `conditions = emptySet()` and `pre`/`post` take names that nothing resolves here, so
  writing either name would be a silent no-op and none is written.
- **Per-action LLM options** — `.withLlm(OpenAiModels.GPT_6_LUNA)` on the writer (line 45; the
  constant is the model id `gpt-6-luna`, `OpenAiModels` line 38) and
  `LlmOptions.withDefaultLlm().withThinking(Effort.LOW)` on the evaluator (line 55; `Effort.LOW` is a
  512-token thinking budget, `examples-common/src/main/kotlin/com/embabel/example/common/Effort.kt`
  line 32). An LLM-option surface per call, with no step-level `llm` key — which `AgentSpecWriter`
  would not preserve in any case — and only a pack-wide `defaultModel`. The manifest names no model,
  because the two calls want two different ones and naming either would misattribute the other.
- **`createObject(…, Goat.class)` / `createObject(…, TextFeedback.class)`** (lines 46-52, 55-64) — the
  response type is passed to the call. The pack states it as `outputTypeName`, which is the format's
  form of the same fact; the platform classes are replaced by the `types/` declarations.
- **The goal's preconditions** — the platform's goal is satisfied by `Goat` *and* gated by the two
  conditions above (lines 276-284). A goal carries `name`, `description`, `outputTypeName` and
  `export`, so the pack's goal is satisfied by `Goat` alone: it is reachable as soon as a description
  exists, not once one has been judged.

### Relation to the `repeat-until` pack

`ReviseStoryUntilSatisfied` and `GoatWriter` sit in one package, share the builder, and never invoke
or feed one another, so they are two packs rather than one. They differ in how the loop is attached
to an agent, and that difference is what each pack can carry. `ReviseStoryUntilSatisfied` is an
`@Agent` class with a single `@Action` (`rewriteUntilSatisfied`, lines 34-41) that takes `UserInput`
and runs the loop as a sub-process of that action (`build().asSubProcess(actionContext, Story.class)`,
lines 77-78); its writer interpolates `userInput.getContent()` into the prompt (line 60) and its
reviewer interpolates it again (line 74), which is why every step in that pack declares `UserInput`.
`GoatWriter` has no `@Agent`, no `@Action` and no `UserInput` anywhere: the loop is the agent,
deployed as a bean, and it consumes `Unit` — which is why the first step of this pack declares no
input type at all and the run's request appears only as the agent's description. The numbers and
models differ too: 3 iterations against 7 (line 40 versus line 50), the 0.9 default threshold against
an explicit `withScoreThreshold(.8)` (line 51 of that file), `gpt-6-luna` for the writer and the
default LLM for the reviewer against `gpt-4.1-mini` for both calls (lines 44-47 there), and a `Goat`
rather than a `Story` as the result type. Both packs declare a type named `TextFeedback` for the same
platform class, with the same two properties.
