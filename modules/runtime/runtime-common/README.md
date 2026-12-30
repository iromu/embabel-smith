# runtime-common

The runtime product's engine: ingests agent specs from a source (folder or git URI), runs an
exported goal over them, enforces trust tiers, and records every run as a JSONL trace. It is a
library, not an application — it ships no launcher and serves nothing itself.

Everything executed is *data* (the agent-spec YAML): ingestion deploys the specs' step specs
onto the Embabel `AgentPlatform`, planning uses a non-model planner (default GOAP), and only
the action bodies invoke the model.

## Served surface

The runtime serves nothing itself. The served surface is `runtime-a2a`, a sibling
module that depends on this one and runs the engine in-process: it serves the runs it performs over
A2A 0.3 at `/a2a` and over the Embabel platform's own webmvc endpoints, as a long-lived web
application whose launcher reads no arguments. `runtime-a2ui` renders a run in a
browser page, `runtime-cli` puts the same goals at a terminal REPL and `runtime-tui` at a
full-screen TUI, each over the same engine.

The endpoint table, the environment variables a served boot reads, the request shapes and the task
semantics: [`docs/architecture/runtime.md`](../../../docs/architecture/runtime.md) §Served surface and
§A2A surface. A run is made by a request to a served surface, by an embedder calling
`AgentSpecRunService` in-process, or by a terminal surface — the CLI's `run` command, which is the
retired runtime `smith run` command's work, and the TUI's run screen — each driving the same
service.

## Switches over the served surface

The engine ships one web-facing piece: `PlatformEndpointsAutoConfiguration`, which stays out of
every host that does not carry `embabel-agent-starter-webmvc`'s controller and gates the platform's
own endpoints in every host that does. Under `embabel-smith.platform-endpoints`,
`enabled=false` refuses every path the starter serves — the introspection rows and the process
trio alike — while `platform-info.enabled` is the introspection family's default and
`platform-info.<id>` refuses one path at a time (`summary`, `agents`, `goals`, `actions`,
`conditions`, `models`, `tool-groups`), a stated path value outranking the family default. All
default to on. The process trio keeps the library's own `embabel.agent.platform.rest.process-*-enabled`
switches for per-endpoint control; this key set adds the family-wide switch and the
introspection switches the library never had. A refused path answers the server's own 404, the
same body an unmapped path gets.

## Model endpoint (env-driven)

The model endpoint is fully environment-driven — nothing is hardcoded (same convention as the
POCs, see `application.yml`):

| Variable | Purpose |
|---|---|
| `OPENAI_CUSTOM_BASE_URL` | OpenAI-compatible endpoint (LiteLLM, OpenAI, Ollama, ...) |
| `OPENAI_CUSTOM_API_KEY` | API key |
| `OPENAI_CUSTOM_MODELS` | Comma-separated model list exposed to the platform |
| `EMBABEL_MODELS_DEFAULT_LLM` | The model used for action bodies (must be one of the listed models) |

There is no separate configuration check to fail. `application.yml` fills each of these with an
inert placeholder when the variable is unset (`http://127.0.0.1:9/v1`, key `sk-embabel-smith-no-endpoint`,
model `embabel-smith-no-endpoint`) so that the boot reports rather than refuses to start — which
means an unconfigured endpoint surfaces as a **failed model call during the run**, not as a startup
error naming the missing variables. The failure can take a while to arrive: the platform retries and
its interaction timeout applies to the call, so a missing endpoint looks like a slow run that ends
`FAILED` with a connection error in the log.

## Tools a step can use

A step asks for tools by naming a *role*, in its own step YAML:

```yaml
toolGroups:
  - file
```

The role names are free-form text. The spec format holds no vocabulary of legal roles, and
`AgentSpecValidator` inspects no `toolGroups` value — it checks only that the *key* is one the format
implements. So a misspelled role validates, deploys and runs, and what the step is offered is nothing.
The run says so on stderr rather than leaving a silent absence to be read as a policy block:

```
[embabel-smith] step 'locate' declares [flie], registered nothing from [flie: no tool group answers the role]; the roles this platform resolves are [file, math]
```

The step still runs, with an empty tool loop. To the planner, a role nobody registered and a role an
operator switched off are the same fact, which is the reason that line is printed.

### What a default boot resolves

Nothing is handed to a step that asks for nothing. The platform's resolver builds a step's tool list
from the groups its `toolGroups` names, plus any `tools:` list the step carries, and there is no
implicit default grant behind that — so the roles below are what declaring a role can reach, not a set
a step receives unasked. With no property set, a boot that carries the coding addon — this module's
own tests and the served surface — answers two roles:

| Role | Who registers it | What a declaring step is offered |
| --- | --- | --- |
| `file` | the coding addon (`tools:tools-coding`), on by default | `readFile`, `listFiles`, `findFiles`, `findPatternInProject`, `fileSize`, `fileCount` — all confined to the run root, and no writer of any kind |
| `math` | Embabel's own `ToolGroupsConfiguration`, not a choice this repo made | the arithmetic tools |

`file` is there because the addon is on the boot's classpath, and where it rides is the whole
question: this module carries the addon at `test` scope — the engine's own tests resolve the pair on
their test classpath — while `runtime-a2a` declares it at `provided` scope, so the
process that serves runs is the one product process that registers `file`
(`CodingToolGroupsOnThisBootIT` there, `CodingToolGroupsAbsentIT` for the studio). The studio, which
reaches the addon's engine only through the runtime, resolves neither role, because a provided edge
stops at the module that declares it. `math`
is there because `spring-ai-starter-mcp-client` arrives with `embabel-agent-api` and upstream gates
that bean on nothing further. `ResolvedToolGroupsIT` pins the pair as `[file, math]` rather than
describing it, because "the runtime ships no tools by default" is the sentence most likely to be
written and least likely to be true.

`shell` is the third role this project publishes and it is **off**: the group is not registered, so the
role resolves to nothing and a spec declaring it sees the line above. Every other name an agent could
think to declare — `search`, `web`, `github`, and the builder's six (`validate`, `process`,
`blueprint`, `library`, `security`, `traces`) — resolves to nothing in any boot of this engine. The builder's six are
absent because the builder is not a dependency of this module in either direction, not
because six `@Configuration` classes failed quietly; they answer only in a builder boot.

Two settings widen that set without anyone editing a spec. `embabel-smith.tools.shell.enabled=true` registers
the `shell` group, which carries `runCommand` and nothing else. And an MCP connection —
`spring.ai.mcp.client.stdio.connections.<name>.command` set for any name — adds `browser_automation`,
`github`, `maps` and `web`, because upstream's `@ConditionalOnMcpConnection` keys off the property
being present rather than off a credential working. `web` already sits inside the `standard` tier's
allowlist, so machine configuration alone widens what a standard-tier run can reach. The addon's boot
line records which of these a given process booted with, and `not ours` in that line is how `math`
appears — a role the run resolves that nothing here registered. The addon's own README owns its
switches, its `embabel-smith.tools.expose.<role>` map for roles of a deployment's own naming, and the bounds
those tools carry.

### The switch and the tier are separate gates

Whether a role *exists* and whether a spec may *use* it are decided by different things, and both have
to agree. The settings above decide registration. `EMBABEL_SMITH_TRUST_TIER` decides permission, over the role
names the ingested specs declare: `standard` allows `search`, `web` and `file`; `high` allows
everything.

The consequence worth knowing before writing a spec is that `math` needs no switch and still needs the
higher tier, because it is registered rather than allowed. `agent-specs/arithmetic` shows it from that
side — at the `standard` tier it refuses before executing anything, with

```
Run blocked by trust tier: agent specification 'arithmetic' declares tool group(s) [math] that require a higher trust tier (granted: standard). Re-run with the higher tier to allow these steps.
```

and at `EMBABEL_SMITH_TRUST_TIER=HIGH` it runs with no property set at all. The check is scope-wide rather
than plan-wide — `RuntimeCore.checkTier` is handed every ingested spec — so one `shell`-declaring
definition in a source aborts the run even when the requested goal never routes through it. The catalogue's
`shell-runner` spec demonstrates it — it declares `shell`. The posture printed before
execution gives the
permission half on its own — the allowlist in force, and what these specs declare against it — while
the registration half is the addon's boot line:

```
[embabel-smith] Posture: tier STANDARD, whose tool-group allowlist is [search, web, file].
[embabel-smith] Posture: these specs declare no tool groups, so the tier gates nothing in them; the run's reach is the platform's own default set.
```

### Tools that arrive outside this accounting

A step's `references:` list also gives it tools, and none of them appear in the ledger above. A
`skills` reference publishes `activate`, `listResources` and `readResource` — on the wire under names
prefixed with the reference, not bare — and its scripts become tools once a script engine is installed
and that reference opts into them. Those are registered as references, never as tool groups, so
`TrustTierPolicy` never sees them: the gate reads `toolGroups` and nothing else, and so cannot restrict
a capability that registers no role. A spec with an empty `toolGroups` and a `skills` reference
therefore passes the default tier while being offered tools, which is why the tier bounds declared
capabilities rather than reach.

## Trace schema

Every run appends one JSON object (one line) to the trace store:

```json
{
  "runId": "3f2c...",
  "timestamp": "2026-11-05T10:00:00Z",
  "source": { "uri": "folder:/path/to/library", "ref": null, "resolvedAt": null },
  "spec": { "name": "extract", "contentHash": "9a1f...64-hex" },
  "goal": "briefDone",
  "input": "Explain how a coffee machine works",
  "planner": "GOAP",
  "trustTier": "standard",
  "steps": [
    { "name": "extractTopic", "status": "completed", "durationMs": 1234,
      "outputExcerpt": "{topic=coffee, audience=...}" }
  ],
  "success": true,
  "error": null,
  "outputExcerpt": "..."
}
```

Field semantics:

- `source.uri` — the source URI as given. `source.ref` is the pinned ref of a `git:` source
  (`null` for folder sources or unpinned git); `source.resolvedAt` is the commit SHA the git
  source materialized at (`null` otherwise).
- `spec` — the spec that **exports the run's goal**, with a content hash of the spec as
  resolved (`null` when the goal was not found, so no spec can be named).
- `planner` / `trustTier` — the planner the run resolved to and the tier granted
  (`null` planner when the run never started, e.g. tier block or goal not found).
- `steps` — one entry per executed action, in execution order: `name`, `status`
  (`completed` / `failed`), `durationMs`, and an `outputExcerpt` (the last blackboard value
  bound to the step's declared output type, truncated to 500 chars). Empty when the run never
  executed (tier block, goal not found, or no plan reachable).
- `success` / `error` — the overall outcome; `error` carries the failure reason (unmet
  preconditions name the unmet condition, tier blocks name the offending spec and tier, model
  failures carry the model error).
- `outputExcerpt` — the goal output on success (truncated to 500 chars); `null` on failure.

Readers are corrupt-line-tolerant: a malformed line is skipped and reported as a warning
rather than failing the read.

## Trace seam

Finding from the task-1.1 spike (live scratch run against the POC 1 `explainer` spec,
Embabel 1.5.4): the per-step extraction seam is `AgentProcess.history` plus the blackboard.

- **`AgentProcess.getHistory()`** — exactly one `ActionInvocation` per executed action, in
  execution order. Each entry carries `actionName`, the action start `timestamp`, and the
  action's `runningTime` (duration). Populated by `AbstractAgentProcess.doExecuteAction`
  after every action execution, regardless of outcome. This is the authoritative per-step
  name/status/timing source.
- **`process.getBlackboard().getObjects()`** — all blackboard entries in add order. For the
  spike run: `[UserInput, TopicBrief, BackgroundMessage]`. Spec-declared (dynamic) types
  appear as tagged `LinkedHashMap`s (e.g. `{topic=..., audience=..., tone=...}`), so
  `String.valueOf(entry)` yields a readable excerpt without extra mapping.
- **Overall outcome** — `process.getStatus()` (COMPLETED/STUCK/FAILED/...),
  `process.getFailureInfo()`, and `process.lastResult()` (the goal output, a
  `BackgroundMessage` for the `explainer` goal).
- **Unmet preconditions** — a goal's preconditions are its output-type conditions
  (`{backgroundMessage:com.embabel.agent.spec.model.BackgroundMessage=TRUE}`). On a STUCK run
  (no plan reachable), `process.getGoal()` is `null`, so the unmet preconditions are read from
  the **deployed `Goal` object itself** (it implements `ConditionStep` with
  `getPreconditions()`) against `process.getLastWorldState()` — a `BlackboardWorldState`,
  which implements `ConditionWorldState`. A precondition is unmet when its key is not
  `ConditionDetermination.TRUE` in the final state.

The recorder therefore reads: steps from `history` (name, duration), per-step output
excerpts from the blackboard by the step's declared output type, and the overall
success/error from `status`/`failureInfo`/`lastResult()`.

One platform behaviour worth knowing: action errors (e.g. a model-call failure) are
**rethrown to the caller** of `runAgentFrom` rather than recorded on the process, so
`RuntimeCore.run()` converts them into a failed `RunOutcome` (and the trace records the
failure reason).
