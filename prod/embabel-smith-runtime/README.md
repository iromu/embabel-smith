# embabel-smith-runtime

The runtime product: ingests agent specs from a source (folder or git URI), runs an exported
goal over them, enforces trust tiers, and records every run as a JSONL trace.

Everything executed is *data* (the agent-spec YAML): ingestion deploys the packs' step specs
onto the Embabel `AgentPlatform`, planning uses a non-model planner (default GOAP), and only
the action bodies invoke the model.

## Served surface

The runtime is a long-lived web application: `java -jar
target/embabel-smith-runtime-<version>-exec.jar` boots a servlet host and stays up. The program
reads no command-line arguments, and it is the same program whether it runs as that jar or as the
module's GraalVM native image (`target/smith-runtime`, produced by the same `package` with
`-Pnative` on).

| Endpoint | What it answers |
| --- | --- |
| `GET /a2a/.well-known/agent.json` | the agent card: one skill per goal the configured source exports, minus the goals whose pack the configured tier cannot run |
| `POST /a2a` | JSON-RPC `message/send` and `message/stream` — one run per request, A2A protocol 0.3 |
| `GET /api/v1/platform-info`, with its `/agents`, `/goals`, `/actions`, `/conditions`, `/models` and `/tool-groups` | what the booted platform has deployed |
| `GET /api/v1/process/{id}`, `DELETE /api/v1/process/{id}`, `GET /events/process/{id}` | the Embabel platform's own process status, kill and event stream |

A run is made by a request to `/a2a`, or by an embedder calling `AgentSpecRunService` in-process —
which is what the A2A request handler in this module and `embabel-smith-studio` both do. The goal
and the planner are per request, in the `message/send` `metadata` under `goal` and `planner`;
everything else a run executes under is this boot's environment:

| Variable | Property | Purpose |
|---|---|---|
| `SMITH_AGENT_SOURCE` | `smith.a2a.source` | spec source URI: `folder:<path>` or `git:<url>[@ref]`, and the only thing the card's skills come from |
| `SMITH_TRUST_TIER` | `smith.a2a.trust-tier` | `STANDARD` (default) or `HIGH`; case-insensitive. A run is refused when a pack declares tool groups the tier does not allow (POC 10 trust tiers) |
| `SMITH_TRACE_DIR` | `smith.trace-dir` | directory for the JSONL trace; defaults to `~/.smith/traces` (file `runs.jsonl`) |
| `SMITH_A2A_ENABLED` | `smith.a2a.enabled` | `true` unless the environment says otherwise; `false` registers no card handler and no request handler, not even the library's own |
| `SERVER_PORT` | `server.port` | port to serve; 18090 when the surface is enabled and no port is named |

A served success is a `COMPLETED` task carrying the goal output as an artifact; a failed run is a
`FAILED` task carrying the run's error in its status message, because a missing goal, a trust-tier
block and an unresolvable source are runs the service already reports rather than HTTP errors. The
task id is the `runId` of the `TraceRecord` that run appends, so `tasks/get` reads the same store
the run wrote.

Example:

```bash
SMITH_AGENT_SOURCE=folder:./my-packs \
  java -jar target/embabel-smith-runtime-<version>-exec.jar &

curl -s -X POST http://127.0.0.1:18090/a2a -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"message/send","params":{"message":{"role":"user","kind":"message","messageId":"m-1","parts":[{"kind":"text","text":"Explain how a coffee machine works"}]},"metadata":{"goal":"explainerComplete"}}}'
```

`SMITH_AGENT_SOURCE` names a directory that *contains* pack directories, not a pack: pointing it at
`./agent-specs/explainer` itself answers `contains no agent specs`. The goal can be left out of the
metadata only when the source exports exactly one goal, so a multi-pack source normally needs it
named.

Pointing the source straight at this repository's `agent-specs/` is a special case worth knowing:
it contains `shell-runner`, which declares the `shell` tool group, so a run is refused at the default
`standard` tier (once a goal is named — a multi-goal source with no goal named is refused earlier for
not naming one) — and at `high`, planning a goal as unrelated as `explainerComplete` can route through
`runCli`, because that step's output type is one the planner is short of. A source of the packs you
mean to run is the habit.

### Model endpoint (env-driven)

The model endpoint is fully environment-driven — nothing is hardcoded (same convention as the
POCs, see `application.yml`):

| Variable | Purpose |
|---|---|
| `OPENAI_CUSTOM_BASE_URL` | OpenAI-compatible endpoint (LiteLLM, OpenAI, Ollama, ...) |
| `OPENAI_CUSTOM_API_KEY` | API key |
| `OPENAI_CUSTOM_MODELS` | Comma-separated model list exposed to the platform |
| `EMBABEL_MODELS_DEFAULT_LLM` | The model used for action bodies (must be one of the listed models) |

There is no separate configuration check to fail. `application.yml` fills each of these with an
inert placeholder when the variable is unset (`http://127.0.0.1:9/v1`, key `sk-smith-no-endpoint`,
model `smith-no-endpoint`) so that the boot reports rather than refuses to start — which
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
[smith] step 'locate' declares [flie], registered nothing from [flie: no tool group answers the role]; the roles this platform resolves are [file, math]
```

The step still runs, with an empty tool loop. To the planner, a role nobody registered and a role an
operator switched off are the same fact, which is the reason that line is printed.

### What a default boot resolves

Nothing is handed to a step that asks for nothing. The platform's resolver builds a step's tool list
from the groups its `toolGroups` names, plus any `tools:` list the step carries, and there is no
implicit default grant behind that — so the roles below are what declaring a role can reach, not a set
a step receives unasked. With no property set, this boot answers two roles:

| Role | Who registers it | What a declaring step is offered |
| --- | --- | --- |
| `file` | `embabel-smith-tools-coding`, on by default | `readFile`, `listFiles`, `findFiles`, `findPatternInProject`, `fileSize`, `fileCount` — all confined to the run root, and no writer of any kind |
| `math` | Embabel's own `ToolGroupsConfiguration`, not a choice this repo made | the arithmetic tools |

`file` is there because this module declares the addon, at `provided` scope: the scope keeps the addon
out of `embabel-smith-studio`, which reaches the runtime as a dependency and so resolves neither
role, while the repackaged executable jar still carries it in `BOOT-INF/lib` — so the process that
serves runs is the one product process that registers `file`
(`CodingToolGroupsOnThisBootTest` here, `CodingToolGroupsAbsentTest` for the studio). `math`
is there because `spring-ai-starter-mcp-client` arrives with `embabel-agent-api` and upstream gates
that bean on nothing further. `ResolvedToolGroupsTest` pins the pair as `[file, math]` rather than
describing it, because "the runtime ships no tools by default" is the sentence most likely to be
written and least likely to be true.

`shell` is the third role this project publishes and it is **off**: the group is not registered, so the
role resolves to nothing and a pack declaring it sees the line above. Every other name an agent could
think to declare — `search`, `web`, `github`, and the builder's six (`validate`, `process`,
`blueprint`, `library`, `security`, `traces`) — resolves to nothing in this boot. The builder's six are
absent because `embabel-smith-builder` is not a dependency of this module in either direction, not
because six `@Configuration` classes failed quietly; they answer only in a builder boot.

Two settings widen that set without anyone editing a pack. `smith.tools.shell.enabled=true` registers
the `shell` group, which carries `runCommand` and nothing else. And an MCP connection —
`spring.ai.mcp.client.stdio.connections.<name>.command` set for any name — adds `browser_automation`,
`github`, `maps` and `web`, because upstream's `@ConditionalOnMcpConnection` keys off the property
being present rather than off a credential working. `web` already sits inside the default tier's
allowlist, so machine configuration alone widens what a standard-tier run can reach. The addon's boot
line records which of these a given process booted with, and `not ours` in that line is how `math`
appears — a role the run resolves that nothing here registered. The addon's own README owns its
switches, its `smith.tools.expose.<role>` map for roles of a deployment's own naming, and the bounds
those tools carry.

### The switch and the tier are separate gates

Whether a role *exists* and whether a pack may *use* it are decided by different things, and both have
to agree. The settings above decide registration. `SMITH_TRUST_TIER` decides permission, over the role
names the ingested packs declare: `standard` allows `search`, `web` and `file`; `high` allows
everything.

The consequence worth knowing before writing a pack is that `math` needs no switch and still needs the
higher tier, because it is registered rather than allowed. `agent-specs/arithmetic` shows it from that
side — at the default tier it refuses before executing anything, with

```
Run blocked by trust tier: pack 'arithmetic' declares tool group(s) [math] that require a higher trust tier (granted: standard). Re-run with the higher tier to allow these steps.
```

and at `SMITH_TRUST_TIER=HIGH` it runs with no property set at all. The check is scope-wide rather
than plan-wide — `RuntimeCore.checkTier` is handed every ingested pack — so one `shell`-declaring
definition in a source aborts the run even when the requested goal never routes through it. That is
the `agent-specs/` behaviour noted against `SMITH_AGENT_SOURCE` above. The posture printed before
execution gives the
permission half on its own — the allowlist in force, and what these packs declare against it — while
the registration half is the addon's boot line:

```
[smith] Posture: tier STANDARD, whose tool-group allowlist is [search, web, file].
[smith] Posture: these packs declare no tool groups, so the tier gates nothing in them; the run's reach is the platform's own default set.
```

### Tools that arrive outside this accounting

A step's `references:` list also gives it tools, and none of them appear in the ledger above. A
`skills` reference publishes `activate`, `listResources` and `readResource` — on the wire under names
prefixed with the reference, not bare — and its scripts become tools once a script engine is installed
and that reference opts into them. Those are registered as references, never as tool groups, so
`TrustTierPolicy` never sees them: the gate reads `toolGroups` and nothing else, and so cannot restrict
a capability that registers no role. A pack with an empty `toolGroups` and a `skills` reference
therefore passes the default tier while being offered tools, which is why the tier bounds declared
capabilities rather than reach.

## Trace schema

Every run appends one JSON object (one line) to the trace store:

```json
{
  "runId": "3f2c...",
  "timestamp": "2026-11-05T10:00:00Z",
  "source": { "uri": "folder:/path/to/library", "ref": null, "resolvedAt": null },
  "pack": { "name": "extract", "contentHash": "9a1f...64-hex" },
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
- `pack` — the pack that **exports the run's goal**, with a content hash of the pack as
  resolved (`null` when the goal was not found, so no pack can be named).
- `planner` / `trustTier` — the planner the run resolved to and the tier granted
  (`null` planner when the run never started, e.g. tier block or goal not found).
- `steps` — one entry per executed action, in execution order: `name`, `status`
  (`completed` / `failed`), `durationMs`, and an `outputExcerpt` (the last blackboard value
  bound to the step's declared output type, truncated to 500 chars). Empty when the run never
  executed (tier block, goal not found, or no plan reachable).
- `success` / `error` — the overall outcome; `error` carries the failure reason (unmet
  preconditions name the unmet condition, tier blocks name the offending pack and tier, model
  failures carry the model error).
- `outputExcerpt` — the goal output on success (truncated to 500 chars); `null` on failure.

Readers are corrupt-line-tolerant: a malformed line is skipped and reported as a warning
rather than failing the read.

## Trace seam

Finding from the task-1.1 spike (live scratch run against the POC 1 `explainer` pack,
Embabel 1.5.4): the per-step extraction seam is `AgentProcess.history` plus the blackboard.

- **`AgentProcess.getHistory()`** — exactly one `ActionInvocation` per executed action, in
  execution order. Each entry carries `actionName`, the action start `timestamp`, and the
  action's `runningTime` (duration). Populated by `AbstractAgentProcess.doExecuteAction`
  after every action execution, regardless of outcome. This is the authoritative per-step
  name/status/timing source.
- **`process.getBlackboard().getObjects()`** — all blackboard entries in add order. For the
  spike run: `[UserInput, TopicBrief, BackgroundMessage]`. Pack-declared (dynamic) types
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
