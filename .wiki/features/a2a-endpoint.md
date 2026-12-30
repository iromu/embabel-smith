---
title: "The A2A endpoint (make run-a2a)"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/runtime/runtime-a2a/src/main/java/org/iromu/embabel/smith/a2a/EmbabelSmithA2aApplication.java"
  - "modules/runtime/runtime-a2a/src/main/java/org/iromu/embabel/smith/a2a/EmbabelSmithA2aAutoConfiguration.java"
  - "modules/runtime/runtime-a2a/src/main/java/org/iromu/embabel/smith/a2a/EmbabelSmithA2aEnvironmentPostProcessor.java"
  - "modules/runtime/runtime-a2a/src/main/java/org/iromu/embabel/smith/a2a/RunBackedA2ARequestHandler.java"
  - "modules/runtime/runtime-a2a/src/main/java/org/iromu/embabel/smith/a2a/SourceDerivedAgentCardHandler.java"
  - "modules/runtime/runtime-a2a/src/main/java/org/iromu/embabel/smith/a2a/AgentCardPageController.java"
  - "modules/runtime/runtime-a2a/src/main/java/org/iromu/embabel/smith/a2a/SpecSourceSkills.java"
  - "modules/runtime/runtime-a2a/src/main/java/org/iromu/embabel/smith/a2a/A2aConfiguration.java"
  - "modules/runtime/runtime-a2a/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports"
  - "modules/runtime/runtime-a2a/src/main/resources/META-INF/spring.factories"
  - "modules/runtime/runtime-a2a/src/main/resources/application.yml"
  - "modules/runtime/runtime-a2a/src/main/resources/a2a/agent-card.jinja"
  - "modules/runtime/runtime-a2a/README.md"
  - "modules/runtime/runtime-a2a/src/test/java/org/iromu/embabel/smith/a2a/EmbabelSmithA2aEnvironmentPostProcessorTest.java"
  - "modules/runtime/runtime-a2a/src/test/java/org/iromu/embabel/smith/a2a/A2aAgentCardIT.java"
  - "modules/runtime/runtime-a2a/src/test/java/org/iromu/embabel/smith/a2a/A2aSurfaceDisabledByDefaultIT.java"
  - "modules/runtime/runtime-a2a/src/test/java/org/iromu/embabel/smith/a2a/AgentCardPageControllerTest.java"
  - "modules/runtime/runtime-a2a/src/test/java/org/iromu/embabel/smith/a2a/PlatformEndpointsGateIT.java"
  - "modules/runtime/runtime-a2a/src/test/java/org/iromu/embabel/smith/a2a/EmbabelSmithA2aLiveIT.java"
  - "modules/runtime/runtime-a2a/src/test/resources/application-local.yaml"
  - "modules/runtime/runtime-a2a/pom.xml"
  - "modules/studio/pom.xml"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/AgentSpecRunService.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/EmbabelSmithProperties.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/LifecycleBlockedException.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ServedRunConfiguration.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/web/PlatformEndpointsAutoConfiguration.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/web/PlatformEndpointsGate.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/web/PlatformEndpointsProperties.java"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/AdminClientAutoConfiguration.java"
  - "docker/docker-compose.yml"
  - "docs/architecture/runtime.md"
  - "docs/evidence/backlog.md"
  - "docs/evidence/blockers.md"
  - "Makefile"
updated_at: "2026-12-30"
---

# The A2A endpoint (`make run-a2a`)

The served surface is `modules/runtime/runtime-a2a`: a sibling module that depends on the engine
([[embabel-smith-runtime]]) and runs it in-process, another front door onto the same run the product
makes in-process — an agent-to-agent endpoint so a *different process* can ask this product to run one
of a spec's goals. The module **hosts** the surface: the `org.iromu.embabel.smith.a2a` classes live there, and
its launcher, `EmbabelSmithA2aApplication`, boots a servlet host that serves it and stays up (it reads no
arguments — see [[embabel-smith-runtime]]). `embabel-agent-starter-a2a` is declared by the `runtime-a2a` module
alone — the studio dropped it when A2A hosting moved out of the runtime, and the surface's own pom
names `spring-boot-starter-web` beside the starter. On the `runtime-a2a` module's own boot the surface is **on by
default**: `EmbabelSmithA2aApplication.main` sets `embabel-smith.a2a.enabled` as a system property, default
`true`, and `EMBABEL_SMITH_A2A_ENABLED` overrides it. The studio serves no part of the surface at all:
it declares no A2A starter, so the flag has nothing to open there. The old
`modules/embabel-smith-a2a-starter` module is gone — its classes moved into the runtime, and then into
`runtime-a2a` when the runtime became the engine alone. The surface holds no model call of its own
([[model-calls-go-through-ai]]).

**Read this before starting it.** It is a local development surface: an explicit non-default port
(18090), **no authentication, no TLS, no localhost bind**. Anyone who can reach the port can start a
real GOAP run and pay for its model calls ([[model-endpoint]]).

## What is served

`GET /` renders the agent card as a human-readable page — the module's own controller, and the one
path the library registers nothing on — from the Jinjava template
`src/main/resources/a2a/agent-card.jinja`: the controller hands the card's fields to the template
and writes no HTML itself, every interpolation escapes, and a readable source exporting no goals
reads "No skills" (`AgentCardPageControllerTest` pins the page, the escaping and the empty state).
The page follows the system theme through CSS `light-dark()` colours, with a toggle that persists a
light or dark override in `localStorage` under `smith-a2a-theme` — a pre-paint script applies the
saved choice before the first render, and the dark ramp is the studio's deep-space palette kept in
step by hand; the controller is unchanged, the whole theme rides the template (85aa6df1; the test now
pins `data-theme` and `theme-toggle` in the page).
The protocol surface is
`GET /a2a/.well-known/agent.json` (the agent card) plus `POST /a2a` (JSON-RPC), over **A2A protocol
0.3** — the card's own `protocolVersion` is `0.3.0`, which is what `embabel-agent-starter-a2a` 1.5.6
implements. Two consequences for a client written against the current 1.0 specification: discovery lives
at `/a2a/.well-known/agent.json`, not 1.0's `/.well-known/agent-card.json`, so a 1.0 client does not find
this endpoint by looking where its specification says; and dispatch keys off the 0.3 method names.
Reaching 1.0 means `io.github.a2asdk` 1.0.0 leaving Alpha or hand-writing the binding, which the reuse
ruling already rejected — so it is a **non-goal** that waits on an upstream release, not open work here
(`docs/evidence/blockers.md` §2, `docs/evidence/backlog.md`). `make run-a2a` first runs
`install -DskipTests -pl modules/runtime/runtime-a2a -am` — `spring-boot:run` cannot be given `-am`, because Maven
would then run the goal on the aggregator and every library too, so the reactor dependencies have to be
installed for the boot to resolve them — and only then boots the `runtime-a2a` module with `spring-boot:run` under
`SERVER_PORT` (18090 by default), `EMBABEL_SMITH_SOURCE` and `EMBABEL_SMITH_TRUST_TIER` —
nothing baked. The `runtime-a2a` module's `application.yml`
reads those as `embabel-smith.source: ${EMBABEL_SMITH_SOURCE:folder:./agent-specs}` and `embabel-smith.trust-tier:
${EMBABEL_SMITH_TRUST_TIER:HIGH}` — the committed default reads the repository's own `agent-specs/`
folder, but a relative `folder:` resolves against the process's working directory, so it reads only from
a repo-root CWD; `make run-a2a` passes an absolute `folder:$(CURDIR)/agent-specs` and never depends on
that. The source, tier and trace location are the product's own keys (`embabel-smith.source`,
`embabel-smith.trust-tier`, `embabel-smith.trace-dir`) — fields of one shared record,
`EmbabelSmithProperties` (`modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/EmbabelSmithProperties.java:20-21`),
the one key set every surface reads instead of a copy under its own name — the same ones a host that
merely embeds the surface sets. For a boot of this launcher `embabel-smith.trace-dir` (`EMBABEL_SMITH_TRACE_DIR`) decides
where its runs land, and it does so by bean rather than by precedence: the runtime's
`core/ServedRunConfiguration` — `@Import`ed by name, because the launcher scans nothing — declares this
process's `TraceStore` from that key, so the store the A2A wiring would otherwise contribute backs off.
The served runs
are the product's own, so `docs/architecture/runtime.md` §"A2A surface" is the runtime-facing version of
the same page, and the module's own `README.md` lists the boot's endpoint groups — the A2A
surface's own, the inherited introspection paths and the process trio — in one table per group. The same binary runs as a container service (`docker/docker-compose.yml`, host port
18090, image `embabel-smith-runtime-a2a`), and a caller drives it over `POST /a2a` with a
`message/send`.

**Five operations, never six:** `message/send`, `message/stream`, `tasks/get`, `tasks/cancel`, plus the
card. **Listing tasks is not one of them**: protocol 0.3 has no `tasks/list`, so the library's facade
rejects it before any handler runs and the client gets the JSON-RPC method-not-found error (`-32601`)
over HTTP 200. That is a ruling, not a gap — the
alternative was a route outside the reused library's dispatch, recorded as decided in
`docs/architecture/runtime.md` §A2A surface's deviation table — and a client does not need it:
`message/send` returns the task and `tasks/get`
reads it back by id, and a caller that lost an id can read the trace file directly. Two more 0.3 artefacts
travel with it, both differently since 1.5.6: `historyLength` is no longer **required** on `tasks/get`
(omitting it reaches the handler, which answers the task's error), and a method the facade does not route
answers method-not-found over HTTP 200 rather than 500.

The **introspection half of the host** is not this module's code: the platform's
`/api/v1/platform-info` and its `/agents /goals /actions /conditions /models /tool-groups` come from
`embabel-agent-starter-webmvc`, which `modules/runtime/runtime-a2a`'s pom names beside
`spring-boot-starter-web`, declared so that `docker/docker-compose.yml`'s healthcheck, `docker/smoke.sh`
and the CI native check have something to probe. The one controller `src/main` writes maps `/`, not
those paths, so the only thing between this module and a 404 on every one of them is a dependency
line — invisible to a compile, and visible only as a request failing. `a2a/PlatformEndpointsIT` guards it: the introspection
paths by their answers, the process-status/kill/SSE trio by the registered handler mappings, because a
404 from `/api/v1/process/x` carries the same body an unmapped path does.

The paths now carry switches the library gives none of them: the runtime's `web/` gate
(`embabel-smith.platform-endpoints`) is **open by default**, but `enabled=false` refuses every path
the webmvc starter serves, `platform-info.<id>` refuses one introspection path at a time, a stated
path outranks the family default, and a refused path answers the server's own 404 with the mappings
still registered — the switch decides what a request meets rather than what the boot registers
(9cf03332). `PlatformEndpointsGateIT` pins it over HTTP on a served boot: with the whole starter
switched off every introspection path 404s while the module's own root page keeps answering.

The `POST /a2a` and the card
are this module's own; the rest of the servlet host's surface is inherited. A dependency on the runtime
hands no part of the table to a dependent: the runtime declares no web starter, and the studio — which
depends on the runtime — serves none of these paths.

A fourth group rides along: the module installs the admin client
(`modules/admin/admin-client`, a compile dependency at `modules/runtime/runtime-a2a/pom.xml:44-45`,
with the admin server itself test-scoped beside it at `:52-53`), and with its flag on the served runs
gain a read-only listing, `GET /api/admin/runs`, that an admin observer pulls
([[admin-surface]], `docs/architecture/admin.md`). The launcher sets that flag beside the surface's
own, from `EMBABEL_SMITH_ADMIN_CLIENT_ENABLED`, default `true`
(`EmbabelSmithA2aApplication.java:32-33`); the auto-config behind it is opt-in with no
`matchIfMissing` (`AdminClientAutoConfiguration.java:30`), so a host that merely depends on the
engine registers nothing. The native CI smoke curls the listing on the compiled image
(`.github/workflows/binary.yml:184`), because the controller and record types answer only if the
image's reachability metadata carries them. A plain dev run reads the developer's gitignored
`application-local.yaml` — where a developer names the admin server — through the default `local`
profile (`spring.profiles.default: local` in `application.yml`); a packaged run sets its own
profile, so the file never applies there. The module's ITs stay out of the real registry through a
test-resources `application-local.yaml` shadow that keeps the client off unless a test enables it
inline and names its own server URL — `AdminSurfaceEndToEndIT` does exactly that, against an
in-process admin server.

## How a request becomes a run

The handler is `RunBackedA2ARequestHandler`, deliberately replacing the library's own, which would
have run the goal through Embabel Autonomy and skipped both the tier gate and the trace
([[trust-tiers]]).

- **One run is one task, and the task id is the trace `runId`.** `tasks/get` reads the JSONL trace
  store, so no second task registry exists and a task survives a restart.
- A success is a `COMPLETED` task carrying the goal output as an artifact; a failure (tier block,
  unreadable source, or a goal-less message the boot cannot rank) is a `FAILED` task carrying the
  run's error.
- The **trust tier** and the **spec source** are configured once for the endpoint
  (`embabel-smith.trust-tier`, default `HIGH`; `embabel-smith.source`) because the protocol request carries
  no caller identity and no source. Goal and planner *are* per-request, in the message `metadata` under
  `goal` and `planner` ([[spec-sources]]); a message that names no goal is not refused outright — the
  engine's `Ranker` ranks the source's goals against the message and the top one runs, where the boot
  carries a ranker bean, and a boot without one keeps the multi-goal refusal.
- **Nothing stops a run.** The trace record is written after the run returns, so every stored task is
  already terminal: `tasks/cancel` refuses and says so, and `message/stream` emits the task, its
  artifact and a terminal status, with no invented progress.
- **A streamed run leaves the request thread.** `message/stream` dispatches the run on a
  virtual-thread executor, as the a2ui sibling handler does: ran inline it pinned a container worker
  for the run's whole life and no SSE byte went out until it finished, so the emitter's timeout could
  never fire and a hung run plus a client that never disconnects accumulated forever. The streaming
  error path logs the failure's detail and puts a stable message on the wire — this surface is
  unauthenticated, so internals do not ride the client ([[adversarial-bug-hunt-2026-12]]).

## The agent card

One skill per goal exported by the **configured source**, filtered by `SpecSourceSkills.tierAllows` —
the same per-spec tool-group check (declared groups × tier) the run gate makes. `tags` and
`examples` are empty because a `goal.yml` declares neither. The source is read lazily, on the first
card request, never at boot; a source that cannot be read **fails the card** rather than serving an
empty skill list. A *readable* source that simply holds no specifications still yields `skills: []`, and it
should: a `folder:` source reads the immediate subdirectories of the path it names, so pointing it at
one specification (`folder:…/agent-specs/explainer`) rather than at a directory of specifications is a correct read of
nothing, not a failure.

**The agreement is tier-only, and the tier check diverges in scope.** The card's filter never
consults `lifecycle.yml` — nothing in this module reads it — so a goal exported only by a retired
specification stays on the card, and `message/send` for it returns a `FAILED` task reading `Run blocked by
lifecycle state` ([[spec-lifecycle]]). The card can advertise a goal the endpoint refuses. The tier
check diverges the same way but differently: the card filters **per specification** with the same tool-group
check the run gate makes, but the gate applies it **source-wide** — one tier-refused specification refuses
every run of the source — so a source holding one compliant and one shell-declaring specification advertises
the compliant goal and fails every run naming the other. Whether the filter and the gate must agree
is a pending owner ruling (`docs/architecture/runtime.md` §A2A surface, the module README).

The live IT now proves the card against the surface it describes: `EmbabelSmithA2aLiveIT` asserts the
card's capability claims (streaming on; push notifications and state-transition history off) and that
the advertised skills are exactly the source's exported goals, then runs the second advertised goal
end to end and reads its task back `completed` with the artifact (0f89ceeb).

## Two traps

- **The flag is the surface, and who sets it differs by host.** On the `runtime-a2a` module's own boot the surface
  is **on by default** — `EmbabelSmithA2aApplication.main` sets `embabel-smith.a2a.enabled` as a system property
  (default `true`, `EMBABEL_SMITH_A2A_ENABLED` overrides) before the context reads its config, because
  serving runs is what this product is for, and because the native build evaluates the surface's
  conditions from that property at build time. `EmbabelSmithA2aAutoConfiguration` stays behind that flag with no
  `matchIfMissing`, so a host that merely *depends* on the engine and never sets the flag — the studio,
  which declares no A2A starter at all, so the surface's classes are not even on its classpath —
  registers nothing and opens no A2A endpoint; `A2aSurfaceDisabledByDefaultIT` pins the flag-off host
  from the other side: no card-handler bean, no root-page controller, no mapping under `/a2a`, neither the
  embabel-smith beans nor the library's own. When the flag is `true`, `EmbabelSmithA2aEnvironmentPostProcessor` adds one lowest-precedence source (`addLast`)
  carrying servlet mode and the `18090` default, so a host's own config files, `SERVER_PORT` and
  `SPRING_APPLICATION_JSON` all outrank it — and for a host that merely embeds the surface, one whose own
  file states `spring.main.web-application-type: none` keeps `none`. That reading holds for embedders
  only. It is **not** true of this product's own boot: `EmbabelSmithA2aApplication.main` sets the same key as
  a system property, and a system property outranks every config file,
  so the surface serves whatever its own files say — which is why its `application.yml` states no web type
  at all. The classes live in the `runtime-a2a` module — a sibling that depends on the engine and runs it
  in-process — so the edge points down at the runtime, and no surface-to-engine cycle exists for
  `provided` or `optional` to hide. `EmbabelSmithA2aEnvironmentPostProcessorTest` pins the
  contribution from the other side: servlet mode and the port with the flag on, neither with it off or
  absent, and a host's own configuration outranking it.
- The library's card handler is an unconditional `@Bean`, so declaring ours alongside it fails the
  boot with an ambiguous mapping. `AgentA2AAutoConfiguration` is appended to
  `spring.autoconfigure.exclude` by `EmbabelSmithA2aEnvironmentPostProcessor` — a library cannot say
  `@SpringBootApplication(exclude = …)`, so the exclusion comes from the environment — added `addFirst`,
  the opposite precedence to the surface source, so it outranks a host's own file — and it applies
  wherever the library's classes are on the classpath, not only when the surface is enabled. A host's
  own exclusions are carried through rather than replaced, and one it already listed is not listed
  twice. The library's
  own scan then runs from `EmbabelSmithA2aAutoConfiguration` with `A2AConfiguration` filtered out. Replace the
  handler by that route only.

Related: [[embabel-smith-runtime]], [[runtime-run]], [[trust-tiers]], [[build-tooling]].
