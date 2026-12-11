# supervisor

A request comes in — "Steak tartare for Rod, ask Jamie to cook" — and the work is split into three
independent stages: choose a cook, take the order, and prepare the meal from both plus the customer.
There is no agent class. The three stages sit on a Spring component, and a shell command runs them
through a supervisor invocation that is handed that component as its scope, so the choice of which
stage to run next is made at run time by the supervisor rather than by a declared agent's planner.

Sources: `examples-java/src/main/java/com/embabel/example/supervisor/Stages.java`,
`examples-java/src/main/java/com/embabel/example/supervisor/SupervisorShell.java`. There is no
Kotlin counterpart.

## Agent `stages`

**Entry point and goal.** Upstream the entry point is the `cook` shell command
(`SupervisorShell.java:32-37`), which invokes
`SupervisorInvocation.on(agentPlatform).returning(Stages.Meal.class).withScope(AgentScopeBuilder.fromInstance(stages)).invoke(new UserInput(request))`
and prints the resulting `Meal`. No `@Agent` is declared anywhere in the example: `Stages` is an
`@EmbabelComponent` (`Stages.java:24-25`) holding three `@Action`s, and the goal is the
`@AchievesGoal` on `prepareMeal` (`Stages.java:59`). The pack is written from those three actions. A
run is given a `UserInput` and returns `Meal`, which is the exported goal's `outputTypeName` — the
pack's `returning(...)` equivalent.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `chooseCook` | `UserInput` → `Cook` | Choose a cook from the user input (`Stages.java:40-41`). |
| `takeOrder` | `UserInput` → `Order` | Take a food order from the user input (`Stages.java:51-52`). |
| `prepareMeal` | `Cook`, `Order`, `UserInput` → `Meal` | Prepare a meal from the cook (name and age), the order (quantity and dish) and the target customer (`Stages.java:64-67`). |

`prepareMeal` takes two independent sources plus `UserInput`, and that survives: `inputTypeNames` is
a list, so a step with three inputs is the format's ordinary shape, and each of `{{cook.name}}`,
`{{cook.age}}`, `{{order.quantity}}`, `{{order.dish}}` and `{{userInput.content}}` is bound by a
declared input and names a property the declared type carries. The two producer steps are independent
of each other and both feed the same consumer, which is the diamond the planner resolves on its own —
nothing in the pack states that they are alternatives or that one must precede the other. The source's
comment that "the model will get the orderedBy from UserInput" (`Stages.java:61`) also survives,
because `UserInput` is declared on the step and named in its prompt rather than only bound on the
blackboard.

**Types.** The three records are nested inside `Stages` (`Stages.java:27`, `:30`, `:33`). They are
declared under their simple names `Cook`, `Order` and `Meal`, because a `DynamicTypeDef` name is a
simple type name and the generated type carries no enclosing class; nothing else in the example uses
those names, so nothing collides. `Cook(String name, int age)`, `Order(String dish, int quantity)`,
`Meal(String dish, int quantity, String orderedBy, String cookedBy)`. The `int` components become
`integer` properties, which is what the `%d` interpolations in `prepareMeal` render.

**Not expressible in the spec format — loses a capability.**

- The supervisor invocation itself (`SupervisorShell.java:34-37`) — a run driven stage by stage over a
  scope built from a live instance. `AgentScopeBuilder.fromInstance(stages)` is code, and an explicit
  scope has no YAML form: a deployed pack's operations come from its own steps, not from an object
  handed to an invocation.
- `returning(Stages.Meal.class)` (`SupervisorShell.java:35`) — the caller naming the return type of
  the invocation. In the pack the goal's `outputTypeName` fixes the end of the chain instead, so the
  caller cannot ask the same deployed steps for a different type.
- `.withScope(...)` (`SupervisorShell.java:36`) — restricting the run to one instance's operations.
  There is no scope declaration in the format; a deployed pack is a scope of its own.
- The supervisor's stage-by-stage control. The spec module names no planner at all — there is no
  planner field on a step spec or a goal spec — so the pack states no planner either, and the
  manifest's `defaultPlanner` is the embabel-smith format's planner, not upstream's supervisor loop. Which
  stage runs next, and whether the run revisits one, is the planner's decision rather than a
  carried-over one.
- `@EmbabelComponent` (`Stages.java:24`) and the `@Component` shell (`SupervisorShell.java:26-27`) —
  the actions are Spring beans rather than an agent declaration. A pack is deployed as a scope by
  `StepSpecAgentScopeBuilder`, which is not a Spring registration, so nothing in the pack is
  injectable and the shell command has nothing to inject.
- `@Command(name = "cook", ...)` with its `defaultValue` request (`SupervisorShell.java:32-33`) — a
  named entry point with a canned request. Neither a command name nor a default argument has a key.
- `@AchievesGoal(description = ...)` without an `export` block (`Stages.java:59`) — upstream this goal
  is not exported at all. The pack marks `export: true` because an agent spec's one goal must be
  callable (format invariant 2), which is a gain rather than a loss, but it is not what the source
  declared.
- `withAutoLlm()` (`Stages.java:38`, `:49`, `:62`) — the per-action model choice. The manifest's
  `defaultModel` is pack-wide and the step-level `llm` key is not emitted by the writer, so a
  per-step model cannot be carried.
- The `Ai ai` parameter (`Stages.java:37`, `:48`, `:60`) — an injected model-caller, not a blackboard
  type. It has no declaration to carry and needs none.

**Not expressible in the spec format — changes what the run does.**

- `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()`, so nothing gates a step. Upstream a
  supervisor could only take a stage whose conditions held over the blackboard; the pack's steps all
  have any producer's output available at once, and `pre`/`post` take *names* that nothing resolves
  here, so writing one would be a silent no-op. No `pre` or `post` is written.
- The two producer steps now both run in a single plan rather than being chosen between at run time:
  upstream a supervisor could decide to take the order first, or re-take it; the pack's run produces a
  `Cook` and an `Order` and then one `Meal`.
- `{{userInput}}` in `chooseCook` and `takeOrder` stands where the source interpolated the whole
  `UserInput` object (`Stages.java:42`, `:53`), whose rendered form is that object's string form
  rather than only its `content` — the two producer steps keep that difference, while `prepareMeal`
  names `{{userInput.content}}` exactly as the source calls `getContent()`.

**Goals not carried.** None — `prepareMeal` is the only `@AchievesGoal`, and it is the exported goal.
