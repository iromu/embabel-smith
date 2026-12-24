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
(`Handoff.java:45-46`). The pack keeps that shape: `goal.yml` exports the goal as `chooseAdventure`
with output `AdventureLog` and carries the source's export declaration — `remote: true`,
`exportName: chooseAdventure` and `startingInputTypeNames: [UserInput]`. The declaration publishes
nothing by itself in this runtime — the goal stays a local callable — and a `UserInput` entry is the
default the run supplies either way.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `makeChoice` | — → `Choice` | Upstream this is a form, not a prompt: "Please choose your own adventure" (`Handoff.java:41`). The pack carries it as a `form` step — the run parks and the operator's submission supplies the `Choice`, one control per `Choice` property. |
| `chooseAdventure` | `Choice` → `AdventureLog` | Decide what to do from what the user said, "something related to a horoscope or some fact checking" (`Handoff.java:52-53`). |

The `chooseAdventure` step carries the source's subagent declaration: `subagents:` names
`star-news-finder` consuming `StarPerson` — the upstream
`Subagent.ofClass(StarNewsFinder.class).consuming(StarPerson.class)` (`Handoff.java:50`), which the
key names by the pack the source's horoscope agent becomes in the corpus. The deploy builds the tool
the step's model call is offered, and a call routes through the target agent; whether the target
completes is the target's own plan's concern.

**Types.** `Choice(String choice)` — the adventure chosen (`Handoff.java:27`). `AdventureLog(String log)`
— the log of the adventure played out (`Handoff.java:30`). `StarPerson(String name, String sign)`
(`StarPerson.java`, the horoscope example's record) — declared in `types/` as the shape the
`chooseAdventure` step's subagent tool carries; the pack consumes it as the delegation's argument and
no step of its own produces it.

**Not expressible in the spec format — loses a capability.**

- `withAutoLlm()` (`Handoff.java:49`) — the per-action model choice. The step-level `llm` key now
  carries scalar model options, but `withAutoLlm()` is the auto model-selection criteria
  (`AutoModelSelectionCriteria`), which has no scalar YAML form, so this step's model choice is still
  not carried.
- **Remote publication.** `@Export(remote = true)` (`Handoff.java:46`) — the goal published over
  MCP/A2A. The format now carries the declaration (`remote`, `exportName`,
  `startingInputTypeNames` on the goal) and the pack carries the source's, but putting a goal over
  MCP or A2A is a host-side leg, not a pack key: the declaration emits the scope and name, and this
  runtime serves nothing remote by itself.

**Goals not carried.** None — `Handoff` declares one `@AchievesGoal`.

## Agent `subagents`

**Entry point and goal.** A run parks at the `acquireTarget` form, where the operator supplies the
`TargetPerson`, and returns `InterestingFacts`. The upstream entry point is `findInterestingFacts`
(`Subagents.java:49`), the only `@AchievesGoal` in the class; upstream the method takes no input, so
the form is the entry and the goal declares no starting type.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `acquireTarget` | — → `TargetPerson` | Upstream a form: "Please enter the name and star sign of a person" (`Subagents.java:45`). The pack carries it as a `form` step — the run parks and the operator's submission supplies the `TargetPerson`, one control per property. Upstream the method takes no input (`Subagents.java:44`). |
| `findInterestingFacts` | `TargetPerson` → `InterestingFacts` | Five facts that interest a person keen on astrology and goats, each a limerick, with the person's name and sign (`Subagents.java:58-62`). |

The `findInterestingFacts` step carries the source's two subagent declarations: `subagents:` names
`star-news-finder` consuming `StarPerson` and `repeat-until` consuming `UserInput` — the upstream
`Subagent.ofClass(StarNewsFinder.class).consuming(StarPerson.class)` and
`Subagent.byName("ReviseStoryUntilSatisfied").consuming(UserInput.class)` (`Subagents.java:55-56`).
The by-name form named the source's agent class; the key names the corpus pack, `repeat-until` (the
`ReviseStoryUntilSatisfied` class of the `repeatuntil` example becomes that pack here). The deploy
builds both tools the step's model call is offered, and calls route through the target agents.

**Types.** `TargetPerson(String name, String sign)` — the person and their star sign
(`Subagents.java:31`). `InterestingFacts(List<String> facts)` — the facts
(`Subagents.java:34`); `facts` is a list of strings in the source and is declared as a `string`,
because a composite property type is not supported by the generated JSON schema. The prompt still
asks for a list. `StarPerson(String name, String sign)` — the horoscope example's record, declared in
`types/` as the shape the `findInterestingFacts` step's subagent tool carries; no step of this pack
produces it.

**Not expressible in the spec format — loses a capability.**

- `withLlm(LlmOptions.withAutoLlm())` (`Subagents.java:53`) — the per-action model choice. The
  `llm` key now carries scalar model options, but this is the auto model-selection criteria, which has
  no scalar YAML form, so it is still not carried — the same reason as the `handoff` pack above.

**Goals not carried.** None.
