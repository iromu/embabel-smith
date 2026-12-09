---
title: "The A2A endpoint (make run-a2a)"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "prod/embabel-smith-runtime/src/main/java/com/embabel/smith/a2a/SmithA2aAutoConfiguration.java"
  - "prod/embabel-smith-runtime/src/main/java/com/embabel/smith/a2a/SmithA2aEnvironmentPostProcessor.java"
  - "prod/embabel-smith-runtime/src/main/java/com/embabel/smith/a2a/RunBackedA2ARequestHandler.java"
  - "prod/embabel-smith-runtime/src/main/java/com/embabel/smith/a2a/SourceDerivedAgentCardHandler.java"
  - "prod/embabel-smith-runtime/src/main/java/com/embabel/smith/a2a/SpecSourceSkills.java"
  - "prod/embabel-smith-runtime/src/main/java/com/embabel/smith/a2a/A2aConfiguration.java"
  - "prod/embabel-smith-runtime/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"
  - "prod/embabel-smith-runtime/src/main/resources/META-INF/spring.factories"
  - "prod/embabel-smith-runtime/src/main/java/com/embabel/smith/runtime/SmithRuntimeApplication.java"
  - "prod/embabel-smith-runtime/src/main/resources/application.yml"
  - "prod/embabel-smith-runtime/src/test/java/com/embabel/smith/a2a/SmithA2aEnvironmentPostProcessorTest.java"
  - "prod/embabel-smith-runtime/src/test/java/com/embabel/smith/a2a/A2aAgentCardIT.java"
  - "prod/embabel-smith-runtime/pom.xml"
  - "prod/embabel-smith-studio/pom.xml"
  - "prod/embabel-smith-studio/src/main/resources/application.yml"
  - "prod/embabel-smith-studio/src/test/java/com/embabel/smith/studio/NoA2aEndpointIT.java"
  - "prod/embabel-smith-studio/src/test/java/com/embabel/smith/studio/A2aEndpointWhenEnabledIT.java"
  - "prod/embabel-smith-runtime/src/main/java/com/embabel/smith/runtime/AgentSpecRunService.java"
  - "prod/embabel-smith-runtime/src/main/java/com/embabel/smith/runtime/core/LifecycleBlockedException.java"
  - "docker/docker-compose.yml"
  - "docker/smith-runner.sh"
  - "docs/architecture/runtime.md"
  - "docs/evidence/backlog.md"
  - "docs/evidence/blockers.md"
  - "Makefile"
  - "prod/embabel-smith-runtime/src/test/java/com/embabel/smith/runtime/web/PlatformEndpointsIT.java"
  - "prod/embabel-smith-runtime/src/main/java/com/embabel/smith/runtime/core/ServedRunConfiguration.java"
updated_at: "2026-12-09"
---

# The A2A endpoint (`make run-a2a`)

The `com.embabel.smith.a2a` package inside `prod/embabel-smith-runtime` is another front door onto the
same run the product makes in-process ([[smith-runtime]]): an agent-to-agent endpoint so a *different
process* can ask this product to run one of a spec's goals. The runtime **hosts** the surface — the
classes live there, and its launcher boots a servlet host that serves it and stays up (it reads no
arguments — see [[smith-runtime]]). `embabel-agent-starter-a2a` is declared by two `prod/` poms, the
runtime's and the studio's; the studio names the library half on its own pom because serving `/a2a` on
request is part of its contract, and the implementation rides in through its runtime dependency. That
dependency is what brings `spring-boot-starter-web` and a servlet engine. On the runtime's own boot the
surface is **on by default**: `smith.a2a.enabled` defaults to `true`, and `SMITH_A2A_ENABLED` overrides
it. The studio serves the same surface only when a run sets `smith.a2a.enabled=true` — its own
`application.yml` states nothing about the flag, and a dependency must not open a port on a host that did
not ask; the studio binds a port regardless, because that one is its UI. The old
`prod/embabel-smith-a2a-starter` module is gone — its classes moved into the runtime, which is the
process that serves runs. The surface holds no model call of its own ([[model-calls-go-through-ai]]).

**Read this before starting it.** It is a local development surface: an explicit non-default port
(18090), **no authentication, no TLS, no localhost bind**. Anyone who can reach the port can start a
real GOAP run and pay for its model calls ([[model-endpoint]]).

## What is served

`GET /a2a/.well-known/agent.json` (the agent card) and `POST /a2a` (JSON-RPC), over **A2A protocol
0.3** — the card's own `protocolVersion` is `0.3.0`, which is what `embabel-agent-starter-a2a` 1.5.4
implements. Two consequences for a client written against the current 1.0 specification: discovery lives
at `/a2a/.well-known/agent.json`, not 1.0's `/.well-known/agent-card.json`, so a 1.0 client does not find
this endpoint by looking where its specification says; and dispatch keys off the 0.3 method names.
Reaching 1.0 means `io.github.a2asdk` 1.0.0 leaving Alpha or hand-writing the binding, which the reuse
ruling already rejected — so it is a **non-goal** that waits on an upstream release, not open work here
(`docs/evidence/blockers.md` §2, `docs/evidence/backlog.md`). `make run-a2a` first runs
`install -DskipTests -pl prod/embabel-smith-runtime -am` (`Makefile:67`) — `spring-boot:run` cannot be given `-am`, because Maven
would then run the goal on the aggregator and every library too, so the reactor dependencies have to be
installed for the boot to resolve them — and only then boots the runtime with `spring-boot:run`
(`Makefile:70`) under `SERVER_PORT` (18090 by default), `SMITH_AGENT_SOURCE` and `SMITH_TRUST_TIER` —
nothing baked. The runtime's `application.yml`
reads those as `smith.a2a.source: ${SMITH_AGENT_SOURCE:}` and `smith.a2a.trust-tier:
${SMITH_TRUST_TIER:STANDARD}`; the surface's own keys (`SMITH_A2A_SOURCE`, `SMITH_A2A_TRUST_TIER`,
`SMITH_A2A_TRACE_DIR`) are what a host that merely embeds it sets. For a boot of this launcher
`smith.trace-dir` (`SMITH_TRACE_DIR`) decides where its runs land, and it does so by bean rather than by
precedence: `core/ServedRunConfiguration` declares this process's `TraceStore` from that key, so the
store the A2A wiring would otherwise contribute backs off and `smith.a2a.trace-dir` stops deciding
anything here. The served runs
are the product's own, so `docs/architecture/runtime.md` §"A2A surface" is the runtime-facing version of
the same page. The same binary runs as a container service (`docker/docker-compose.yml`, host port
18090), and `docker/smith-runner.sh`'s `agents` leg drives it over `POST $SMITH_RUNTIME_URL/a2a`.

**Five operations, never six:** `message/send`, `message/stream`, `tasks/get`, `tasks/cancel`, plus the
card. **Listing tasks is not one of them**: protocol 0.3 has no `tasks/list`, so the library's facade
rejects it before any handler runs and the client gets HTTP 500 reading
`Method tasks/list is not supported`. That is a ruling, not a gap — the
alternative was a route outside the reused library's dispatch, recorded as decided in
`docs/architecture/runtime.md` §A2A surface's deviation table — and a client does not need it:
`message/send` returns the task and `tasks/get`
reads it back by id, and a caller that lost an id can read the trace file directly. Two more 0.3 artefacts
travel with it: `historyLength` is **required** on `tasks/get` (omitting it answers HTTP 500 with
`Cannot map null into type int`, inside the facade and before this module's code runs), and a method the
facade does not route answers HTTP 500 rather than one of the specification's §9.5 error codes.

The **introspection half of the host** is not this module's code: the platform's
`/api/v1/platform-info` and its `/agents /goals /actions /conditions /models /tool-groups` come from
`embabel-agent-starter-webmvc` (`prod/embabel-smith-runtime/pom.xml:147`) plus `spring-boot-starter-web`,
declared so that `docker/docker-compose.yml`'s healthcheck, `docker/smoke.sh` and the CI native-image check
have something to probe. Nothing in `src/main` writes a controller, so the only thing between this module
and a 404 on every one of those paths is a dependency line — invisible to a compile, and visible only as a
request failing. `web/PlatformEndpointsIT` guards it: the introspection paths by their answers, the
process-status/kill/SSE trio by the registered handler mappings, because a 404 from `/api/v1/process/x`
carries the same body an unmapped path does. The `POST /a2a` and the card are this module's own; the rest of
the servlet host's surface is inherited.

## How a request becomes a run

The handler is `RunBackedA2ARequestHandler`, deliberately replacing the library's own, which would
have run the goal through Embabel Autonomy and skipped both the tier gate and the trace
([[trust-tiers]]).

- **One run is one task, and the task id is the trace `runId`.** `tasks/get` reads the JSONL trace
  store, so no second task registry exists and a task survives a restart.
- A success is a `COMPLETED` task carrying the goal output as an artifact; a failure (missing goal,
  tier block, unreadable source) is a `FAILED` task carrying the run's error.
- The **trust tier** and the **spec source** are configured once for the endpoint
  (`smith.a2a.trust-tier`, default `STANDARD`; `smith.a2a.source`) because the protocol request carries
  no caller identity and no source. Goal and planner *are* per-request, in the message `metadata` under
  `goal` and `planner` ([[spec-sources]]).
- **Nothing stops a run.** The trace record is written after the run returns, so every stored task is
  already terminal: `tasks/cancel` refuses and says so, and `message/stream` emits the task, its
  artifact and a terminal status, with no invented progress.

## The agent card

One skill per goal exported by the **configured source**, filtered by `SpecSourceSkills.tierAllows` —
the same per-pack tool-group check (declared groups × tier) the run gate makes. `tags` and
`examples` are empty because a `goal.yml` declares neither. The source is read lazily, on the first
card request, never at boot; a source that cannot be read **fails the card** rather than serving an
empty skill list. A *readable* source that simply holds no packs still yields `skills: []`, and it
should: a `folder:` source reads the immediate subdirectories of the path it names, so pointing it at
one pack (`folder:…/agent-specs/explainer`) rather than at a directory of packs is a correct read of
nothing, not a failure.

**The agreement is tier-only.** The card's filter never consults `lifecycle.yml` — nothing in this
module reads it — so a goal exported only by a retired pack stays on the card, and `message/send` for
it returns a `FAILED` task reading `Run blocked by lifecycle state` ([[spec-lifecycle]]). The card can
advertise a goal the endpoint refuses.

## Two traps

- **The flag is the surface, and who sets it differs by host.** On the runtime's own boot the surface
  is **on by default** — `SmithRuntimeApplication.main` sets `smith.a2a.enabled` as a system property
  (default `true`, `SMITH_A2A_ENABLED` overrides) before the context reads its config, because serving
  runs is what this product is for. `SmithA2aAutoConfiguration` stays behind that flag with no
  `matchIfMissing`, so a host that merely *depends* on the runtime and never sets the flag — the studio
  — registers nothing and opens no A2A endpoint; its own default is guarded by `NoA2aEndpointIT`, and
  `A2aEndpointWhenEnabledIT` the opt-in. (The studio's SPA catch-all answers 200, 405 to a `POST`, to
  any unmapped path, so those tests assert on the registered mappings rather than on a 404.) When the
  flag is `true`, `SmithA2aEnvironmentPostProcessor` adds one lowest-precedence source (`addLast`)
  carrying servlet mode and the `18090` default, so a host's own config files, `SERVER_PORT` and
  `SPRING_APPLICATION_JSON` all outrank it — and for a host that merely embeds the surface, one whose own
  file states `spring.main.web-application-type: none` keeps `none`. That reading holds for embedders
  only. It is **not** true of this product's own boot: `SmithRuntimeApplication.main` sets the same key as
  a system property (`SmithRuntimeApplication.java:58`), and a system property outranks every config file,
  so the runtime serves whatever its own files say — which is why its `application.yml` states no web type
  at all and leaves a comment saying the launcher states it. The classes moved into the runtime — the
  process that serves runs — rather than staying in a separate starter that depended on it; that was a
  reactor cycle waiting to happen, and it is gone. `SmithA2aEnvironmentPostProcessorTest` pins the
  contribution from the other side: servlet mode and the port with the flag on, neither with it off or
  absent, and a host's own configuration outranking it.
- The library's card handler is an unconditional `@Bean`, so declaring ours alongside it fails the
  boot with an ambiguous mapping. `AgentA2AAutoConfiguration` is appended to
  `spring.autoconfigure.exclude` by `SmithA2aEnvironmentPostProcessor` — a library cannot say
  `@SpringBootApplication(exclude = …)`, so the exclusion comes from the environment — added `addFirst`,
  the opposite precedence to the surface source, so it outranks a host's own file — and it applies
  wherever the library's classes are on the classpath, not only when the surface is enabled. A host's
  own exclusions are carried through rather than replaced, and one it already listed is not listed
  twice. The library's
  own scan then runs from `SmithA2aAutoConfiguration` with `A2AConfiguration` filtered out. Replace the
  handler by that route only.

Related: [[smith-runtime]], [[runtime-run]], [[trust-tiers]], [[build-tooling]].
