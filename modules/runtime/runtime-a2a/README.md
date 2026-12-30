# runtime-a2a

The product's served surface. The module depends on the runtime's `runtime-common` module for the engine
and runs it in-process behind a servlet host: the launcher, `EmbabelSmithA2aApplication`,
takes no run arguments — a run arrives as a request against the served surface, driven one
at a time through the same `AgentSpecRunService` every other surface uses — and the boot
stays up until it is asked to stop. The runtime itself is the engine alone and hosts no
endpoint; every path below arrives from this module's own wiring or from a dependency it
names.

```bash
make run-a2a
```

The target installs the module and its dependencies (`-DskipTests -am`, because
`spring-boot:run` cannot be given `-am`) and then boots it with `SERVER_PORT` — 18090 by
default — `EMBABEL_SMITH_SOURCE` and `EMBABEL_SMITH_TRUST_TIER`, nothing baked. The
same launcher builds as a native image and runs as the container's runner service
(`docker/docker-compose.yml`, host port 18090).

**Read this before starting it.** It is a local development surface: no authentication, no
TLS, no localhost bind. Anyone who can reach the port can start a real GOAP run and pay for
its model calls.

## Endpoints

### The A2A surface — this module's own code

| Path | Method | What answers it |
| --- | --- | --- |
| `/` | GET | the agent card as a human-readable page — the same card the well-known path serves, rendered for a browser whatever the `Accept` header says |
| `/a2a/.well-known/agent.json` | GET | the agent card — one skill per goal the configured source exports at the configured tier |
| `/a2a` | POST | JSON-RPC 2.0 over **A2A protocol 0.3** — `message/send`, `message/stream`, `tasks/get`, `tasks/cancel` |

Protocol 0.3 is what `embabel-agent-starter-a2a` 1.5.5 implements, and the card's own
`protocolVersion` reads `0.3.0`. Two consequences for a client written against the current
1.0 specification: discovery lives at `/a2a/.well-known/agent.json`, not 1.0's
`/.well-known/agent-card.json`; and dispatch keys off the 0.3 method names. Reaching 1.0
means `io.github.a2asdk` 1.0.0 leaving Alpha — a non-goal that waits on upstream
(`docs/evidence/blockers.md` §2).

Five operations, never six: `tasks/list` is not one of them. Protocol 0.3 has no such
operation, the library's facade rejects it before any handler runs, and the client gets the
JSON-RPC method-not-found error (`-32601`) over HTTP 200 — a ruling recorded in
`docs/architecture/runtime.md` §A2A surface, not a gap: `message/send` returns the task and
`tasks/get` reads it back by id, and a caller that lost an id can read the trace file.
Since 1.5.6 an omitted `historyLength` on `tasks/get` no longer fails in the facade — it
reaches the handler, which answers the task's error — and a method the facade does not route
answers method-not-found over HTTP 200 rather than 500.

### Platform introspection — a dependency, not this module's code

| Path | Method | What answers it |
| --- | --- | --- |
| `/api/v1/platform-info` | GET | the platform's name and its counts — `agentCount`, `goalCount`, `actionCount`, `conditionCount`, numbers rather than a body that happens to parse |
| `/api/v1/platform-info/agents` | GET | the deployed agents |
| `/api/v1/platform-info/goals` | GET | the deployed goals — what the configured source has contributed; a source nobody has run yet adds nothing |
| `/api/v1/platform-info/actions` | GET | the registered actions |
| `/api/v1/platform-info/conditions` | GET | the registered conditions |
| `/api/v1/platform-info/models` | GET | the configured models |
| `/api/v1/platform-info/tool-groups` | GET | the tool groups |

These come from `embabel-agent-starter-webmvc`, which this module's pom names beside
`spring-boot-starter-web`, so that the container healthcheck, `docker/smoke.sh` and the CI
native check have something to probe. Nothing in `src/main` writes a controller: the only
thing between this module and a 404 on every one of those paths is a dependency line —
invisible to a compile, visible only as a request failing. `PlatformEndpointsIT` guards it,
by their answers for the introspection paths and by the registered handler mappings for the
process trio below.

**The switches.** The library gives the introspection controller no switch of its own, so
runtime-common's `PlatformEndpointsAutoConfiguration` adds one key set over it and over the
process trio: `embabel-smith.platform-endpoints.enabled=false` refuses every path both
tables list, and `embabel-smith.platform-endpoints.platform-info.<id>` refuses one
introspection path at a time — `summary` (the root), `agents`, `goals`, `actions`,
`conditions`, `models`, `tool-groups`. A stated per-path value outranks `platform-info.enabled`,
the family's default; all of them default to on, so a boot that states nothing serves exactly
what the healthcheck probes. A refused path answers the server's own 404, the same body an
unmapped path gets, and the mappings stay registered — the switch decides what a request
meets, not what the boot registers. `PlatformEndpointsGateIT` proves it over HTTP.

### Process control — the platform's trio, one switch each

| Path | Method | Switch (`embabel.agent.platform.rest.…`) |
| --- | --- | --- |
| `/api/v1/process/{processId}` | GET | `process-status-enabled` |
| `/api/v1/process/{id}` | DELETE | `process-kill-enabled` |
| `/events/process/{processId}` | GET | `process-events-enabled` |

All three register under the defaults; each switch removes its own endpoint and nothing
else. An unknown process id answers the same 404 an unmapped path does, which is why the IT
checks the request-mapping registry rather than a status. The family-wide
`embabel-smith.platform-endpoints.enabled=false` refuses these three as well, whatever their
own switches say — and since an unknown id 404s gated or not, only a live run tells the two
apart.

## Configuration

| Variable | Property | Purpose |
| --- | --- | --- |
| `EMBABEL_SMITH_SOURCE` | `embabel-smith.source` | the spec source every run executes against — `folder:<path>` or `git:<url>[#ref]`. Defaults to `folder:./agent-specs`, resolved against the working directory — launch from the repository root, or point it at a folder whose immediate subdirectories are the specs |
| `EMBABEL_SMITH_TRUST_TIER` | `embabel-smith.trust-tier` | `STANDARD` or `HIGH`, case-insensitive; defaults to `HIGH`. The tier is configured once for the endpoint because the protocol request carries no caller identity to select one from |
| `EMBABEL_SMITH_A2A_ENABLED` | `embabel-smith.a2a.enabled` | on by default on this boot: the launcher sets it as a system property before the context reads its config — and before the native build evaluates the surface's conditions — passing the environment's answer through where it has one. Set it `false` to boot without the surface |
| `SERVER_PORT` | `server.port` | the module's post-processor contributes `18090` at the lowest precedence when the surface is enabled, so a host's own config, `SERVER_PORT` and `SPRING_APPLICATION_JSON` all outrank it; `make run-a2a` sets it explicitly |
| `EMBABEL_SMITH_TRACE_DIR` | `embabel-smith.trace-dir` | where this boot's served runs land — the runtime's `ServedRunConfiguration` builds the process's `TraceStore` from it, defaulting to the shared `~/.embabel-smith/traces/runs.jsonl` the studio's run list reads |
| `OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`, `OPENAI_CUSTOM_MODELS`, `ANTHROPIC_API_KEY`, `EMBABEL_MODELS_DEFAULT_LLM` | the platform's model providers | the endpoint, its key and the model list. `application.yml` feeds an unconfigured provider an inert but well-formed sentinel (`sk-embabel-smith-no-endpoint`), so the host always boots — a real run needs a live endpoint |

## How a request becomes a run

The handler is `RunBackedA2ARequestHandler`, deliberately replacing the library's own, which
would have run the goal through Embabel Autonomy and skipped both the tier gate and the trace.

- **One run is one task, and the task id is the trace `runId`.** `tasks/get` reads the JSONL
  trace store, so no second task registry exists, a task survives a restart, and `tasks/get`
  never reports a `WORKING` task: the record is written after the run returns, so every stored
  task is already terminal.
- A success is a `COMPLETED` task carrying the goal output as an artifact; a failure — a
  missing goal, a tier block, an unreadable source, a lifecycle block — is a `FAILED` task
  carrying the run's error, because those are runs the service already reports, not HTTP
  errors.
- The goal and the planner *are* per-request, in the message `metadata` under `goal` and
  `planner`; the source and the tier are not.
- **Nothing stops a run.** `tasks/cancel` refuses and says so, and `message/stream` emits the
  task, its artifact and a terminal status, with no invented progress.

## The agent card

One skill per goal exported by the **configured source**, read lazily on the first card
request and never at boot. A source that cannot be read **fails the card** rather than serving
an empty skill list; a *readable* source that holds no specs still yields `skills: []` — a
`folder:` source reads the immediate subdirectories of the path it names, so pointing it at
one spec rather than at a directory of specs is a correct read of nothing, not a failure.
`tags` and `examples` are empty because a `goal.yml` declares neither.

**The agreement is tier-only.** `SpecSourceSkills.tierAllows` makes the same per-spec
tool-group check (declared groups × tier) the run gate makes, with one difference in scope: the gate
applies it source-wide, so one tier-refused spec refuses every run of the source and the card can
offer a compliant goal whose run is refused by the spec beside it. The card's filter never
consults `lifecycle.yml`: nothing in this module reads it. A goal exported only by a retired
spec therefore stays on the card, and `message/send` for it returns a `FAILED` task reading
`Run blocked by lifecycle state`. The card can advertise a goal the endpoint refuses.

## What the surface deliberately is not

It serves no endpoint beyond the three groups above: the studio's `/api` surface belongs to
the studio, and the module's three starters — `embabel-agent-starter-a2a` for the protocol,
`embabel-agent-starter-webmvc` and `spring-boot-starter-web` for the rest — plus one
controller of the module's own, the root page, are what the tables are built from.
It renders no presentation beyond that root page — a spec's `a2ui.yml` declaration is the
browser surface's concern. It offers no run-and-exit mode: one AOT-frozen artifact cannot both run-and-exit and
serve-and-stay-up, so the one-shot run is the CLI surface's (`runtime-cli`). And
the exclusion that keeps the library's own Autonomy-backed A2A auto-configuration out of the
process — its unconditional card handler would put a second mapping on `/a2a` — is added by
`EmbabelSmithA2aEnvironmentPostProcessor` wherever the library's classes are on the classpath,
not only when the surface is enabled.

The full page is `.wiki/features/a2a-endpoint.md`; `docs/architecture/runtime.md` §A2A surface
is the runtime-facing version of the same surface, deviation table and all.
