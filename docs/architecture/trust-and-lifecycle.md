# Trust and lifecycle

Two gates decide whether a spec may run at all: the **trust tier**, which reads what a spec declares, and the
**lifecycle state**, which reads what a spec is marked. Both are scope-wide and run before execution.
`remote/` is the one part of the runtime that talks to another process.

```mermaid
graph TB
    subgraph states["lifecycle states — the builder owns the vocabulary"]
        sidecar("lifecycle.yml sidecar\nhash, baseline, state")
        inc("incubating")
        act("active")
        deg("degraded")
        ret("retired")
        sidecar --> inc
        inc -->|via LifecycleTransitions| act --> deg --> ret
    end

    onlyret("only retired blocks —\nthe rest stay runnable")
    ret -.-> onlyret

    subgraph gates["the runtime gates — in order"]
        req("a run asks for a goal\nat a granted tier")
        gi("ingest\nretired specs excluded")
        gl("requested goal\nretired goal = named block")
        gt("trust tier\nevery spec, once before execution")
        run("plan and execute")
        req --> gi --> gl --> gt --> run
    end

    trustnote("a tier cannot restrict\nwhat registers no role")
    gt -.-> trustnote
    revive("revival = explicit rebuild")
    gi -.-> revive
    trace("a blocked run still traces")
    gt -.-> trace

    ret -.->|retired specs| gi
    ret -.->|retired goal| gl

    classDef state fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef gate fill:#3b2809,stroke:#f5a524,color:#e8edf6
    classDef executed fill:#0b3221,stroke:#2fd08a,color:#e8edf6
    classDef blocked fill:#3d161c,stroke:#ff5d73,color:#e8edf6
    classDef note fill:#141a35,stroke:#6f7f97,color:#a6b2c6
    class sidecar,inc,act,deg,ret state
    class req,gi,gl,gt gate
    class run executed
    class onlyret blocked
    class trustnote,revive,trace note
```

## Trust tiers

`core/TrustTier` and `core/TrustTierPolicy` gate which **specs** may run.

- The check is per spec, over **every spec in the source**, and runs **once before execution** — so a single
  disallowed spec aborts the whole run with `TrustTierBlockedException`, even if nothing in it was heading for
  that spec.
- **Scope-wide, not plan-wide:** `RuntimeCore.checkTier` is handed every ingested spec. Pointed at the whole
  `coding-agent` folder, a request for `codebaseMapped` refuses at the `standard` tier for a `shell` step it never
  needed; against the generic spec, `skill-first-act` is why nothing ran, and `act` was never going to run.
  Whether the gate should instead consider only the planned steps is open —
  [`../evidence/backlog.md`](../evidence/backlog.md).
- A high-trust spec needs an explicit tier: a served run takes it from `embabel-smith.trust-tier`
  (`EMBABEL_SMITH_TRUST_TIER`), and an embedder passes it as the `tier` argument of `AgentSpecRunService.run`.
- The product's default admits everything: every surface's tier defaults to `HIGH`, and `STANDARD` is the
  explicit conservative choice.
- The refusal: `Run blocked by trust tier: agent specification '<spec>' declares tool group(s) [group] that require a higher
  trust tier (granted: <tier>)`. Nothing executes.

### A tier is a set of tool-group role names

A tier is a set of tool-group role names and nothing else, so it cannot restrict a capability that registers no
role — a script, a reference, or any tool that does not answer to a role
([`skill-scripts.md`](../concepts/skill-scripts.md) §Where this is wired: the security scanner *reports* a script-bearing
skill at a higher tier, and no loader consults a tier about a `.js` file). A group may also register from
upstream rather than from this project's switches, which the tier still gates: `arithmetic`'s single step
declares `math`, and at the `standard` tier the run refuses before execution —
`agent specification 'arithmetic' declares tool group(s) [math] that require a higher trust tier (granted: standard)`. No tool
property is involved in either tier's outcome for that spec.

### A switch-off is not a tier refusal

An operator disabling a tool group is deliberately not shaped like a tier, or like a failure: the run reports
itself as having succeeded and answers through another surface rather than the disabled group, so the
degradation shows in the boot line
(`ours disabled by configuration [file], … decided by {file=switch 'embabel-smith.tools.file.enabled'}`) and in the
answer's own payload, not in the exit code. The switches this repo's examples name are
`embabel-smith.tools.file.enabled`, `embabel-smith.tools.shell.enabled` (the shell group, which also needs a tier that grants
it) and `embabel-smith.tools.coding.writes` (the write switch a run that edits files is started with); the
`math` group a spec such as `arithmetic` declares registers from upstream and has no switch here. The addon's
boot line — the `[embabel-smith-tools]` line — is what names the property that decided it. The three are still
distinguishable from the report alone:

| Finding | What names it |
| --- | --- |
| tier refusal | the spec and the granted tier |
| group switched off | the property that decided it, on the boot line |
| capability that never existed | neither |

## Lifecycle state

`core/LifecycleSidecar` reads the `state` key out of the spec's own `lifecycle.yml` sidecar — the file the
builder's stamper writes ([`builder.md`](builder.md)) — and `RuntimeCore.ingest` **excludes a spec whose state
is `retired`**. It is not deployed at all, so neither its goal nor its actions are plannable, which is what
"out of the library" means once the planner can chain through a spec. Retirement is also kept out of the
duplicate-goal check: a retired twin of a live spec is an exclusion, not a collision.

- **Only `retired` blocks.** `INCUBATING` and `DEGRADED` stay runnable — `DEGRADED`'s own definition is "the
  spec still functions".
- **No sidecar means no recorded state, and no recorded state runs** — the same fallback the loop's reader
  applies, so specs published before stamping existed and the frozen POC sources keep working. A sidecar that
  cannot be parsed is read the same way; refusing to run on unreadable data would turn a corrupt file into an
  outage.
- **The exclusion is reported by name.** `IngestedSource.excluded` carries it, and the empty-source error
  appends what it left out — a library that quietly lost a spec produces a plan nobody can explain.
- **Asking for a retired spec's goal is a named block, not a missing goal.** `LifecycleBlockedException` —
  message beginning `Run blocked by lifecycle state`, naming the spec — is thrown in place of
  `GoalNotFoundException`, because the loop filters failures by message prefix and must not read a retirement
  as a spec defect. A live spec that exports the same goal still wins.
- **A blocked run emits a trace record** like any other failure: no steps, no spec, the reason in `error`.
- **There is no override.** The documented revival is an explicit rebuild, which republishes the spec and
  leaves `retired`; a bypass flag would be a second, weaker revival path.

### How a missing declaration is told apart from a policy

Three ways a declaration goes missing, each named by a different thing:

| Cause | What says it |
| --- | --- |
| the runtime read the spec and refused it for its state | `excluded as <state>` — `excluded as retired` for a retired spec |
| the source would not hand the spec over | `agent specification '<dir>' failed validation: <what the validator objected to>`, one line per dropped definition, pinned by `SkillFirstSpecOfflineIT` |
| the step was never in the plan | nothing — it is named by not being in the plan |

- A definition that fails validation never reaches the runtime, so no lifecycle policy is involved:
  `FolderSpecSource` drops the candidate and hands the reason up as a warning, and the run report prints that
  warning as its own line.
- **When the plan cannot reach the goal, the failure says whether a policy or the input caused the gap.** An
  unreachable goal is never an empty failure: the message names the goal's unmet preconditions —
  `unmet precondition(s) [binding:Type]`, the condition written in the world-state form, the type read off the
  part of the condition after its last colon. When a missing condition's only producer is a spec the lifecycle
  excluded, the message adds that the type is produced only by that spec, `excluded as <state>` — the
  capability existed and the policy took it out of the library. Otherwise the sentence blaming the input
  stands: `If the input does not satisfy the spec's preconditions, the plan cannot reach the goal`.
- Deleting a step that feeds the goal makes the goal unreachable and names the definition it lost; deleting one
  that feeds nothing the goal needs leaves it reachable — the control that stops the first from being satisfied
  by any failure at all. The goal under test belongs to `verify` and that is forced rather than preferred: a
  folder source validates each definition before handing it over, and a definition whose only step was deleted
  fails that check for an empty `steps/`, so it is dropped and its own goal is never exported.
- With a spec's `skills/` folder removed, the definitions that declare a reference (`select` and `script`) are
  refused by the source, which names both the definition and the name it could not answer; the other five
  deploy and stay plannable, and a goal upstream of the missing skill still gets as far as the model. A missing
  skill changes which goals are plannable rather than breaking the run, and the run report carries what the
  source refused to resolve.

### The vocabulary is duplicated, not shared

The builder owns it — `lifecycle/LifecycleState` is the four-valued enum and `lifecycle/LifecycleStamper`
writes it — while the runtime reads `state` **as a string** and compares it only against its own local
`RETIRED` constant, so the reader side never depends on the writer side. The loop's `Detector` on the builder
side likewise matches `LifecycleBlockedException`'s message prefix instead of importing the class. The settled
plan is to move these types down into a shared contract module *when a second reader appears*, not to add a
builder-to-runtime edge in the meantime — which leaves the contract between the two modules as one state string
and one message prefix, so renaming either is a change in both places.

## Remote action bridges

`remote/` is a *client* of a remote-action sidecar, and the studio's `/remote` pane is its only consumer. It
lives here rather than in the studio because the studio's `NoDirectModelRequestTest` fails the build if any
studio production source imports `java.net.http.`, and this is the module that already owns "run an action".
Sidecars are started by hand and never spawned by either host —
[`studio.md`](studio.md) §Remote bridges are reported, never started.

The client is `RemoteActionBridge`, with `RemoteBridge` (a name and a base URL), `AdvertisedAction`,
`BridgeState` and `ExecuteResult` as its shapes and `RemoteBridges.parse` for the `name@url` configuration
grammar. The contract has three endpoints and this client calls two of them:

| Endpoint | Used by the product client? |
| --- | --- |
| `GET /api/v1/actions` | yes — the action catalog, and the reachability decision |
| `POST /api/v1/actions/execute` | yes — run one action; body `{action_name, parameters: {userInput: {content}}}`, and the reply's `content` field is the output |
| `GET /api/v1/types` | **no** |

- The type catalog is the endpoint the product does not call, and that is a choice rather than an oversight:
  the pane has one text box that maps to `UserInput`, so it can run an action whose declared inputs are exactly
  that one type and nothing else, and lists anything else with its declared input types marked not runnable.
  Fetching a type catalog would let the client *describe* shapes it still cannot construct.
- **This product is not an MCP client.** The bridge is the REST contract above; an MCP endpoint that has been
  configured is displayed as configured and not invoked ([`studio.md`](studio.md)).
- **Reachability is decided from the response, not from the absence of an exception.** A 2xx whose body parses
  as a JSON array is reachable; a non-2xx, a body that is not an array, and a socket that was never accepted are
  each unreachable, with their own reason kept. A service that answers `200 OK` with something that is not a
  catalog is not a sidecar, and calling it reachable because the call threw nothing would be a badge that lies.
- **Timeouts are fixed at 3 seconds to connect and 10 seconds for the request.** The bridge list is rendered
  when a pane opens, and a configurable timeout would be a knob nobody asked for plus a UI that can hang on a
  host that accepts the socket and never answers.
- **The reason is the exception's own name when it carries no message.** On this JVM `java.net.ConnectException`
  arrives with a null message all the way down the cause chain, so `ex.getMessage()` renders as a bare
  `toString()`. Keeping `ConnectException` is what lets a reader tell "refused the socket" apart from "answered
  with something that was not a catalog".
- **A decline is passed through, never rewritten.** When the sidecar answers non-success, its status and its
  untouched body travel back together; inventing a result for an action that did not run is the failure mode
  this avoids.

**Planning over a remote action is not a product capability.** The bridge can report that a sidecar offers
`remoteDigest`, and it can run that action because a person named it. It cannot put a remote action into a plan.
Three things stand between the two, and none of them is in this module today:

- the spec format has no step kind that can name a remote action, so there is nothing for a planner to select —
  POC 16 chained the two by hand in Java, which is not a format;
- `embabel-agent-remote`, which supplies `RestAction`, is not a dependency of any `modules/` module and must not
  become one before that format decision is made;
- remote actions would have to be registered into the platform the planner searches
  (`RestServer(…).agentScope(platform)`), which the current ingest path never does.

POC 16 is the evidence that the wiring works; the format decision is what would make it a product feature
rather than a demo.

## Evidence

- The per-tier tool-group allow-list this gate is the product form of — POC 10
  ([`../research/04-poc-run-results.md`](../research/04-poc-run-results.md)). No offline test is named in the source
  for the refusal message itself: the refusal lines quoted here come from the live legs recorded in
  [`runtime.md`](runtime.md) §Evidence, and the scope-wide check is `RuntimeCore.checkTier`.
- The three-way table's validation row — `SkillFirstSpecOfflineIT`
  (`agent specification '<dir>' failed validation: …`, one line per dropped definition).
- **Live-only:** that a group switched off still achieves its goal and shows the degradation only on the boot
  line and in the answer's payload (one leg, 2026-11-28, `goal codebaseMapped achieved in PT2M16.1S`, boot line
  `ours by default [none], ours switched on [none], ours disabled by configuration [file], … decided by
  {file=switch 'embabel-smith.tools.file.enabled'}`, payload
  `paths=Unable to determine — no file-listing or shell execution tool is available in this environment, so the
  working directory could not be listed or inspected.`).
- The unmet-precondition failure names the unmet condition in world-state form —
  `RuntimeCoreIT.unmetPreconditionsFailNamingTheUnmetPrecondition`, with the `unreachable` spec.
- Lifecycle exclusion, the named block, and both sides of the unmet-precondition clause — `RePlanWindowSimplerIT`
  (a retired sole producer names the spec and its `RETIRED` state; the same retirement beside a live co-producer
  reaches the goal and blames no exclusion), `RuntimeCoreIT`
  (`unmetPreconditionsFailNamingTheUnmetPrecondition`, with the `unreachable` spec), `RunBoundsIT`,
  `SkillFirstSpecOfflineIT`.
- The subtraction control on the generic spec — `SkillFirstSpecOfflineIT`: with all seven definitions present
  the exported goal `taskReported` is reachable and the run fails at the model rather than at the plan; deleting
  the only step of any of `orient`, `select`, `plan`, `act`, `script` makes it unreachable; deleting `escalate`
  leaves it reachable. Offline, so no "completion" is claimed — *still runs* means *still plannable*.
- Remote bridge contract, reachability, timeouts, decline passthrough — POC 16
  ([`../research/04-poc-run-results.md`](../research/04-poc-run-results.md)) and the `remote/` tests; the studio pane's
  own guards are in [`studio.md`](studio.md) §Evidence.
- **Unproven:** that planning over a remote action is reachable at all — no format step kind, no
  `embabel-agent-remote` dependency, no registration into the planner's platform.
