# handoff

Two agents that both drive another agent as a tool. `Handoff` asks the person to choose an adventure
and then lets the model decide what to do about it — a horoscope reading or some fact checking — by
calling out to the horoscope agent. `Subagents` asks for a person and their star sign and collects
five facts about them, each a limerick, again by calling other agents. Both are one-shot: a form
question up front, one goal-seeking model call that has other agents available as tools.

Sources: `examples-java/src/main/java/com/embabel/example/handoff/Handoff.java`,
`examples-java/src/main/java/com/embabel/example/handoff/Subagents.java`. There is no Kotlin
counterpart to either. They sit in one folder because they are the same pattern — an agent composed
of other agents — not because one calls the other; each is a complete agent and each is its own pack.

## Agent `handoff`

**Entry point and goal.** A run is given a `UserInput` and returns an `AdventureLog`. The upstream
entry point is the exported goal `chooseAdventure`, published remotely and starting from `UserInput`
(`Handoff.java:45-46`). The pack exports the goal as `chooseAdventure` with output `AdventureLog`;
the goal is local-only (see below).

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `makeChoice` | `UserInput` → `Choice` | Upstream this is a form, not a prompt: "Please choose your own adventure" (`Handoff.java:41`). The pack prompts for the `Choice` record instead, using that form's instruction line followed by the user's own words, with no added wording. |
| `chooseAdventure` | `Choice` → `AdventureLog` | Decide what to do from what the user said, "something related to a horoscope or some fact checking" (`Handoff.java:52-53`). |

**Types.** `Choice(String choice)` — the adventure chosen (`Handoff.java:27`). `AdventureLog(String log)`
— the log of the adventure played out (`Handoff.java:30`).

**Not expressible in the spec format — loses a capability.**

- `Subagent.ofClass(StarNewsFinder.class).consuming(StarPerson.class)` (`Handoff.java:50`) — one agent
  invoked as a tool by another. Composition lives in the planner and in `operationContext`, not in a
  step: a step's `toolGroups` names a registered role rather than a class, and `tools:` is not emitted
  by the writer, so the subagent call has no form at all. The pack cannot name it even as a tool group
  — `StarNewsFinder` is a class in another example, not a role the deployment registers.
- `@Export(remote = true)` (`Handoff.java:46`) — the goal published over MCP/A2A. `GoalSpec.emit`
  hardcodes `Export(local = true)`, so the exported goal is local-only in the pack.
- `withAutoLlm()` (`Handoff.java:49`) — the per-action model choice. The manifest's `defaultModel` is
  pack-wide and the step-level `llm` key is not emitted, so a per-step model cannot be carried.
- `startingInputTypes = {UserInput.class}` (`Handoff.java:46`) — the declared starting input of the
  exported goal. `GoalSpec` carries no starting-input field; reachability from `UserInput` is a
  validator property rather than a declaration.

**Not expressible in the spec format — changes what the run does.**

- `WaitFor.formSubmission(...)` (`Handoff.java:41`) — a human-in-the-loop interruption. There is no
  HITL step type, so `makeChoice` derives `Choice` from the model instead. The run no longer stops and
  asks a person to fill a form; it infers the choice from the same words, so nothing is confirmed by a
  human and a request that does not name an adventure still yields a `Choice`.
- The `Subagent` call above also changes what the run does: with no tool available, `chooseAdventure`
  answers the horoscope-or-fact-checking prompt from the model alone. The subagent's argument type
  `com.embabel.example.horoscope.StarPerson` (a `Person` with `name` and `sign`) and its
  `UserInput` alternative therefore appear in no `types/` file — no step or goal of this pack consumes
  them, so declaring them would describe data the pack never produces. The consequence is that the
  pack has no way to reach the horoscope goal at all: the `Choice` reaches the model, and the call
  that would have carried a `StarPerson` is simply absent.

**Goals not carried.** None — `Handoff` declares one `@AchievesGoal`.

## Agent `subagents`

**Entry point and goal.** A run is given a `UserInput` and returns `InterestingFacts`. The upstream
entry point is `findInterestingFacts` (`Subagents.java:49`), the only `@AchievesGoal` in the class.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `acquireTarget` | `UserInput` → `TargetPerson` | Upstream a form: "Please enter the name and star sign of a person" (`Subagents.java:45`). The pack prompts for the record from that instruction line plus the user's words. Upstream the method takes no input (`Subagents.java:44`); the pack declares `UserInput` so the chain starts from it, and names it in the prompt. |
| `findInterestingFacts` | `TargetPerson` → `InterestingFacts` | Five facts that interest a person keen on astrology and goats, each a limerick, with the person's name and sign (`Subagents.java:58-62`). |

**Types.** `TargetPerson(String name, String sign)` — the person and their star sign
(`Subagents.java:31`). `InterestingFacts(List<String> facts)` — the facts
(`Subagents.java:34`); `facts` is a list of strings in the source and is declared as a `string`,
because a composite property type is not supported by the generated JSON schema. The prompt still
asks for a list.

**Not expressible in the spec format — loses a capability.**

- `Subagent.ofClass(StarNewsFinder.class).consuming(StarPerson.class)` (`Subagents.java:55`) and
  `Subagent.byName("ReviseStoryUntilSatisfied").consuming(UserInput.class)`
  (`Subagents.java:56`) — two agents invoked as tools, one by class and one by registered name.
  Neither has a step form: `toolGroups` names a registered role rather than a class, `tools:` is not
  emitted, and even the by-name form cannot be written, because a spec step has no field that resolves
  an agent by name. The pack's run therefore makes one model call with no tools.
- `withLlm(LlmOptions.withAutoLlm())` (`Subagents.java:53`) — the per-action model choice, lost for
  the same reason as above.

**Not expressible in the spec format — changes what the run does.**

- `WaitFor.formSubmission(...)` (`Subagents.java:45`) — the human-in-the-loop interruption replaced by
  a model-derived `TargetPerson`, with the same loss of a person's confirmation as above. A request
  that omits a star sign now yields a guessed one rather than a question.
- The two subagent calls also change what the run does: the facts are no longer gathered from the
  horoscope agent or from the revise-until-satisfied agent (which lives in the `repeatuntil` example,
  `examples-java/src/main/java/com/embabel/example/repeatuntil/ReviseStoryUntilSatisfied.java:35`),
  and the iteration that agent performs is absent. `StarPerson` and `UserInput` as subagent arguments
  appear in no `types/` file for the reason given under `handoff`.

**Goals not carried.** None.
