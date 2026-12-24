# Upstream Embabel examples, as blueprints and agent specs

Every directory here converts one example from
[`embabel/embabel-agent-examples`](https://github.com/embabel/embabel-agent-examples) — at
`origin/main` `311ec52` (2026-11-19) — into a blueprint that can seed generation, and an
[agent spec](../../../docs/reference/spec-format.md) that the no-code runtime ingests without compiling.
The conversion rules the packs were written to are in [`AUTHORING.md`](AUTHORING.md).

19 agent declarations, 15 distinct agents, 15 packs. The 19 count an `@Agent`-annotation sweep
misses: one agent is declared with the Kotlin `agent { flow { … } }` DSL, one with a fluent
`RepeatUntilAcceptableBuilder…buildAgent(…)` in a `@Bean`, and one is an `@EmbabelComponent` scope
with no `@Agent` at all. Four agents exist in Java and Kotlin as two presentations of one agent, so
they are one pack each. Two agents share a folder because they collaborate; every other agent is
alone in its folder.

## Tracking table

`plans` asks a different question from `valid`. *Valid* is the project's own
`AgentSpecValidator` verdict — the pack is well-formed and deployable. *Plans* asks whether a run
could reach the goal through the pack's own steps, from `UserInput`, from a starting type the goal
declares, or from the type a `form` step parks for — the run path supplies a class-resolvable
declared starting type from its input — a dynamic declaration stays for the validator, its run
supply a named residual — so a declared entry counts as a real way in, and an operator supplies a
form's type at the gate. Two packs are valid and have no plan, both for the same reason, in the section below called
**entry types**.

| Example | Agent(s) in source | Pack | Steps | Goal → output | plans | What the conversion loses |
|---|---|---|---|---|---|---|
| `bank-support/` | `SupportAgent` (Java) | `bank-support` | 1 | `supportCustomer` → `SupportOutput` | **no** | `@Tool` balance lookup; a repository-loaded `Customer`; entry from `SupportInput` |
| `book-writer/` | `BookWriter` (Java) | `book-writer` | 4 | `publishBook` → `Book` | yes | the `cost = 100.0` the `form` step's keys carry no room for; per-action researcher/writer models; `parallelMap` chapter fan-out; the file write that makes it "published" |
| `company-namer/` | `CompanyNamer` (Java) | `company-namer` | 1 | `companyNamesSuggested` → `CompanyNameIdeas` | yes | the DNS check (deterministic); the report type it produced, so the goal ends at the ideas |
| `factchecker/` | `FactChecker` (Java + Kotlin DSL) | `fact-checker` | 2 | `factCheckingDone` → `FactChecks` | yes | two-model fan-out + merge; `parallelMap` per assertion; per-call models; the programmatic DSL |
| `goat-writer/` | `GoatWriter` (Java, `@Bean` builder, no `@Agent`) | `goat-writer` | 3 | `goatDescriptionWritten` → `Goat` | yes | `withMaxIterations(3)` and the platform's 0.9 threshold; `bestSoFar()`, so the run returns the last goat not the best; the bean-as-agent declaration |
| `handoff/` | `Handoff` + `Subagents` (Java) | `handoff`, `subagents` | 2 + 2 | `chooseAdventure` → `AdventureLog`; `findInterestingFacts` → `InterestingFacts` | yes | the auto model-selection criteria; the remote export is declared (`chooseAdventure` entering from `UserInput`) but this runtime publishes nothing by itself; the subagent key names the corpus pack, not the source's class or agent name |
| `horoscope/` | `StarNewsFinder` (Java + Kotlin) | `star-news-finder` | 3 | `starNewsWriteup` → `Writeup` | **no** | the horoscope API call (HTTP); the `makeStarry` fallback form, its `cost` and the extraction prompt the `form` step replaces; every model option incl. `role: best` (the `form` step's keys carry no `llm`); remote export from a domain type |
| `market-intelligence/` | `MarketIntelligenceAgent` (Java + Kotlin) | `market-intelligence` | 6 | `synthesiseReport` → `MarketIntelligenceReport` | yes | `@SecureAgentTool` authority; 1 action split into 4 steps; the code-assembled report; remote export |
| `news-digest/` | `NewsDigestAgent` (Java + Kotlin) | `news-digest` | 3 | `produceDigest` → `NewsDigest` | yes | `@SecureAgentTool` authority; remote export; the code-assembled digest |
| `repeat-until/` | `ReviseStoryUntilSatisfied` (Java) | `repeat-until` | 3 | `rewriteUntilSatisfied` → `Story` | yes | `withMaxIterations(7)`, `withScoreThreshold(.8)`, best-so-far selection — the cycle survives, its stopping rule does not |
| `researcher/` | `Researcher` (Kotlin) | `researcher` | 5 | `acceptReport` → `ResearchReport` | yes | both `@Condition`s, so the run collapses to one pass; the Claude pair; `outputBinding` |
| `supervisor/` | `Stages` (Java, no `@Agent`) | `stages` | 3 | `prepareMeal` → `Meal` | yes | `SupervisorInvocation` + explicit scope; stage-by-stage control; the Spring beans a `@Command` injected |
| `user-guide-validator/` | `UserGuideValidatorAgent` (Java) | `user-guide-validator` | 3 | `validateSection` → `ValidationReport` | yes | four Java branches that decide *whether* to call the model; Java-owned validity overrides; remote export from a domain type |
| `wikipedia/` | `WikiAgent` (Java) | `wikipedia` | 3 | `performResearch` → `ResearchReport` | yes | the proposed-topics list the `form` step does not present, so `focusAreas` is orphaned; the remote export is declared (`wikiSearch` entering from `ResearchSubject`) but this runtime publishes nothing by itself (per-step temperature is carried) |

Verified with `./check-specs.sh .` — 15 packs, 0 invalid, 2 with no plan. Each pack's own
`BLUEPRINT.md` carries the per-line detail; this table is the index, not the evidence.

## What the spec format cannot express

Grouped by cause, with the construct as the examples use it. `embabel-agent-spec` models a step as
one prompt turning input types into one output type; everything below is a capability that does not
fit that shape, and none of it has a YAML key — an invented key is refused by
`UNKNOWN_STEP_KEY`, so these are recorded here and in the blueprints, never in a pack.

**Entry types — the reason the two no-plan packs fail.** A goal's entry type used to be a hard
wall: `GoalSpec.emit` hardcoded `startingInputTypes = setOf(UserInput::class.java)`, so a run
always started from `UserInput`, and a goal exported to take a *domain* argument had no equivalent
entry point. The format now carries the declaration — `remote`, `exportName` and
`startingInputTypeNames` on the goal — and the run path supplies a class-resolvable declared
starting type from its input, so a declared entry is a real way in. `wikipedia`'s goal declares the
entry its source exported (`wikiSearch` entering from `ResearchSubject`, `WikiAgent.java:82`) and
plans from it — `ResearchSubject` is a dynamic declaration, so its run supply is a named residual
and today it counts through the plan check. A
domain type a step already produces needs no declaration to plan: `user-guide-validator`'s
`UserGuideQuery` (`UserGuideValidatorAgent.java:246`) is built from `UserInput` by its
`extractQuery` step, so it always planned. The wall that remains is a type a *service* produces
rather than a step or a run — `bank-support`'s `Customer` is repository-loaded, and `horoscope`
needs an `Horoscope` only an HTTP call produces (`HoroscopeService.kt:47-57`). Neither has a
producer the format can write and a run has nothing to supply them from, so both are named findings.

**Deterministic actions.** Every step a run executes without parking is prompt-backed (invariant 3,
scoped to action steps — the `form` step excepted, which parks for an operator), so an action that
calls a service instead of a model has no form: `HoroscopeService.kt:47-57` is an HTTP GET to a public
horoscope API, `DomainAvailabilityService` resolves DNS, `InMemoryCustomerRepository` loads a
customer. Folding these into a neighbouring prompt is a *different capability* — the model would
invent the horoscope or guess the DNS answer — so the packs decline to and say so.

**Composition.** `Subagent.ofClass(StarNewsFinder.class)` (`Handoff.java:50`, `Subagents.java:55`)
and `Subagent.byName("ReviseStoryUntilSatisfied")` (`Subagents.java:56`) make one agent callable as
another's tool. The step's `subagents` key now carries this: the name resolves to a pack of the
source (by pack name, then by goal name), and the optional `consuming` type types the call — a
declared dynamic type presents its properties as the tool's argument schema, a framework or
classpath type binds directly. The handoff folder's declarations are carried (`star-news-finder`
consuming `StarPerson` in both packs, `repeat-until` consuming `UserInput` in `subagents`), and the
deploy builds the tool and registers the target. What the key names is the corpus's pack, not the
source's class or agent name — `ReviseStoryUntilSatisfied` becomes `repeat-until` — and composition
against an @Agent class the source does not carry still has no form.

**Planners.** The spec module carries no planner field at all, and `StepSpecAgentScopeBuilder`
deploys `conditions = emptySet()`. The embabel-smith manifest's `defaultPlanner` is resolved through
`PlannerType.valueOf` (`PlannerResolver.java:70`), so all four upstream names parse — but
`DefaultPlannerFactory.kt:40-45` maps `SUPERVISOR` to `AStarGoapPlanner`, so naming a supervisor
planner changes nothing; the supervisor in `supervisor/` is invocation-side
(`SupervisorShell.java:34-37`), not a manifest setting. `UTILITY` is separately odd here: it is
declared `needsGoals = false`, and a spec pack's whole callable surface is its exported goal.

**Loops, fan-out and stopping rules.** `aggregate` (Kotlin `factChecker.kt:108-141`),
`ConsensusBuilder`/`ScatterGatherBuilder…asSubProcess` (`FactChecker.java:120-142`), `parallelMap`
(`BookWriter.java:168`), `withMaxIterations`/`withScoreThreshold`
(`ReviseStoryUntilSatisfied.java:50-51`, `GoatWriterConfig.java:40`) — none has a key. `canRerun`
makes a step *re-runnable*; it does not bound iterations, compare a score to a threshold, or keep
the best attempt. Converted loop examples still cycle and stop whenever the planner first satisfies
the goal.

**Conditions.** `@Condition` (`Researcher.kt:427`, `:440`) has no YAML counterpart. Writing its name
into `pre` would be worse than omitting it — `pre`/`post` hold *names* that nothing here resolves,
so the pack would look gated and be ungated.

**Human-in-the-loop.** `WaitFor.formSubmission` (5 agents across `horoscope`, `wikipedia`,
`book-writer`, `handoff` ×2) interrupts for a form. The format now carries the interruption — a
`form` step parks the run and the operator's submission supplies the output type, one control per
property — and all five packs carry it. What remains outside the form is everything around it:
`wikipedia`'s proposed-topics list is presented upstream and a form presents no list, so `focusAreas`
is orphaned, and `horoscope`'s `makeStarry` fallback — a second interruption with its own `cost` —
is still a construct no pack carries.

**Export and security.** `@Export(remote = true)` appears on 9 agents; `GoalSpec.emit` hardcodes
`Export(local = true)`, so a goal published over MCP or A2A becomes local-only, and its tool name is
lost. `@SecureAgentTool("hasAuthority('market:admin')")` (`MarketIntelligenceAgent.kt:51`,
`NewsDigestAgent.kt:48`) gates every action at the MCP layer through Spring Security SpEL — there is
no place for an authorization predicate, so the `secured` packs are the *unsecured* version of those
agents.

**Tools.** A `@Tool` or `@LlmTool` method is code (`SupportAgent.java:31-34`), and
`withToolObject(customer)` (`:66`) binds an instance to a call. `toolGroups` can only name a role the
deployment registers — the 1.5.x core roles are `web`, `math`, `maps`, `github`,
`browser_automation` — and a role cannot stand in for a method on a record. `bank-support` keeps the
line "You can only look up their balance" verbatim, which now names a tool that is not there.

**Per-step model choice and configuration.** The step-level `llm` key is now emitted and carries the
scalar model options, so temperature rides as `llm: {temperature: …}` — `wikipedia` carries it on two
steps. `withLlmByRole("best")` rode on `horoscope`'s `extractStarPerson`, which the pack now carries
as a `form` step whose keys carry no `llm`, so it is carried nowhere. Thinking effort, timeouts, the
auto model-selection criteria (`withAutoLlm()`) and `@ConfigurationProperties`-supplied values
(`FactChecker.java:73-82`, `BookWriter.java:83`) have no scalar form, so those stay per-call and
prompt-interpolated settings are written as the source's defaults.

**Declaration mechanics.** `agent { flow { … } }`, `buildAgent(…)`, `AgentScopeBuilder.fromInstance`
and the `@Bean`/`@Command` wiring around them are code; a pack replaces them with data. Two
consequences follow: an agent class with several `@AchievesGoal` methods yields one pack with one
exported goal (invariant 2), and a record whose property is another record flattens to a `string`,
because the generated JSON schema supports flat properties only.

## Running these packs

Point a source at a folder — `--source folder:examples/embabel/embabel-examples/<example>` for one example,
or at a folder of packs to deploy them as one scope. Planning is source-wide, so a broad source lets
the planner route one example's step into a run asked for another; run one folder when that is the
run you mean. `handoff/` is the one folder whose two packs are meant to load together.

`./check-specs.sh [dir]` runs `AgentSpecValidator` over every pack and adds a plan-reachability pass
per pack and per folder. It needs `spec-format` compiled and resolves its own classpath; it is the
same check whose two controls are the existing `agent-specs/` catalog (16 packs, all valid) and a
deliberately broken pack that produces `UNKNOWN_STEP_KEY`, two `DANGLING_TYPE_REF` and
`PROMPT_IGNORES_DECLARED_INPUT`.
