# bank-support

A retelling of Pydantic AI's bank-support example — the `pydantic` package is the upstream repo's
"Agents based on Pydantic AI samples", and the example's own README says what the port demonstrates:
Spring Data integration, "a true domain model with LLM tools on domain objects", and "an honest action
contract: the agent's only tool reads the balance, so `blockCard` is a recommendation and the advice
tells the customer how to block the card themselves". A customer id and a query come in, and the run
returns advice, a card-blocking recommendation and a risk level. `SupportAgent` is one `@Agent`
(`SupportAgent.java:54`) with one `@Action` that is also the `@AchievesGoal` (`:57-59`), plus one
`@Tool` declared on the domain record (`:31`). One pack carries it.

Sources: `examples-java/src/main/java/com/embabel/example/pydantic/banksupport/SupportAgent.java`,
`InMemoryCustomerRepository.java`, `SupportAgentShellCommands.java`, with `pydantic/README.md` and
`pydantic/banksupport/README.md` beside them. Java-only — there is no Kotlin twin.

## Agent `bank-support`

**Entry point and goal.** Upstream the entry point is the `bank-support` shell command
(`SupportAgentShellCommands.java:31-37`), which builds `new SupportInput(id, query)` from `--id`
(default 123) and `--query` and invokes `AgentInvocation…build(SupportOutput.class)` — the README's
`bank-support --id 123 --query "What's my balance?"`. The goal is the `@AchievesGoal` on
`supportCustomer`: "Help bank customer with their query" (`SupportAgent.java:57`). The pack exports
that goal with `outputTypeName: SupportOutput`, which is the type the shell asked the invocation to
return. The source's `@AchievesGoal` carries **no** `export` block, so upstream this goal was not
exported at all; `export: true` in the pack is required by format invariant 2 (an agent spec's one goal
must be callable) and is a gain rather than something the source declared.

**Steps.**

| step | in → out | what the prompt asks for |
| --- | --- | --- |
| `supportCustomer` | `SupportInput`, `Customer` → `SupportOutput` | Give the customer support and judge the risk of their query; the only thing available is their balance, and no card or account action is possible; set `blockCard` and explain if the card may be lost, stolen or misused, recommending they block it themselves; never claim to have blocked it; reply using the customer's name; currency is `$`; then their query (`SupportAgent.java:68-78`). |

The step declares `Customer` alongside `SupportInput` because the prompt interpolates
`customer.name()` (`:75`) and a prompt reference must be bound by a declared input type. That is the
pack's whole treatment of the lookup: the customer's row is data on the blackboard rather than
something the run fetches.

**Types.** `SupportInput(Long customerId, String query)` (`SupportAgent.java:43-46`) and
`SupportOutput(String advice, boolean blockCard, int risk)` (`:48-52`) — their
`@JsonPropertyDescription` texts become the property descriptions. `Customer(Long id, String name,
float balance, float pendingAmount)` (`:29`) has no annotations, so its descriptions come from the
field names and from the `@Tool` that read them (`:31`). Nothing is flattened: no property is a record
or a list of records.

**Not expressible in the spec format — loses a capability.**

- `@Tool(description = "Find the balance of a customer by id") float balance(boolean includePending)`
  (`:31-34`) — a tool that is code: a method on the domain record that returns
  `includePending ? balance + pendingAmount : balance`. `toolGroups` **cannot stand in.** It names a
  role the deployment registers — in the 1.5.4 platform the core roles are `web`, `math`, `maps`,
  `github` and `browser_automation` — and no such role resolves to a method on a record; `tools:` is a
  key upstream's step model has but `AgentSpecWriter` never emits, so writing it would be lost at the
  next save. What the pack loses is the call: the numbers stop being something the model asks for and
  become fields of the record it is handed, with `balance` and `pendingAmount` sitting there already
  and nothing left to add them the way `includePending` did. The step's prompt still says "You can
  only look up their balance" (`:71`), transcribed as the source wrote it, which now describes a tool
  that does not exist.
- `withToolObject(customer)` (`:66`) — the binding of that one instance as the run's tool object. No key
  carries an instance, so this is the same loss from the other side: the tool is not merely unnamed, it
  is not attached to anything.
- `customerRepository.findById(supportInput.customerId())` (`:60`) and its implementations — the Spring
  Data `CustomerRepository` interface (`:37-41`) and `InMemoryCustomerRepository`, a `@Service`
  pre-populated with customer 123 "John" (`InMemoryCustomerRepository.java:23-38`). A deterministic
  service call is not a step, so the pack has **no producer for `Customer`**, and `SupportInput` has
  none either: upstream both came from code (the repository, and the shell command at
  `SupportAgentShellCommands.java:36`). This is a **named finding**: the format now carries a goal's
  entry declaration (`startingInputTypeNames`, supplied by the run), but these entries are produced
  by services — a repository-loaded customer has no producer the format can write and nothing a run
  can supply it from. The chain still does not start from `UserInput`; a run needs both records on
  the blackboard from outside the pack.
- The `customer == null` early return of "Customer not found with this id" (`:61-63`) — a computed
  answer with no model call. The deployed step always prompts.
- `withLlm(OpenAiModels.GPT_41_MINI)` (`:65`) — the model for this action. The manifest's
  `defaultModel` is pack-wide and the step-level `llm` key is not preserved, so naming one would pin a
  pack to OpenAI's model naming; the pack names none.
- `@Command(name = "bank-support", …)` with its `--id` and `--query` defaults
  (`SupportAgentShellCommands.java:31-35`), `AgentInvocation.builder(agentPlatform)…build(SupportOutput.class)`
  (`:38-42`), and `ProcessOptions.DEFAULT.withVerbosity(… withShowPrompts(true))` (`:40`) — a named
  command, canned option defaults, a caller-chosen return type and prompt echo are all invocation-side
  code with no keys.
- `record Customer … implements` nothing and `interface CustomerRepository extends Repository<…>`
  (`:37`) — a Spring Data repository is a compiled interface; a `DynamicTypeDef` is pure data, which is
  the point of the trade but also the reason the lookup cannot be carried.

**Not expressible in the spec format — changes what the run does.**

- Nothing gates a step: `StepSpecAgentScopeBuilder` deploys `conditions = emptySet()` and the example
  declares no `@Condition`, so no `pre` or `post` is written — those keys take *names*, and nothing
  resolves them here.
- The run's only source of account truth changes from a tool call against the repository to whatever
  `Customer` happens to be on the blackboard, so the README's "honest action contract" — one tool,
  reads the balance, nothing else — is no longer enforced by the pack at all. The prompt's instructions
  about what the agent may not do are now the only thing standing between the model and a claim it was
  told not to make.

**Goals not carried.** None — `supportCustomer` is the only `@AchievesGoal`, and it is the exported
goal.
