# Modules

The module map and the structural rules every module follows. Per-module contracts:
[`runtime.md`](runtime.md), [`builder.md`](builder.md), [`studio.md`](studio.md),
[`spec-sources.md`](../reference/spec-sources.md), [`trust-and-lifecycle.md`](trust-and-lifecycle.md).
Commands: [`../guides/quickstart.md`](../guides/quickstart.md).

## Module map

```mermaid
graph TB
    subgraph surfaces["runtime — engine + surfaces"]
        a2a("runtime-a2a\nA2A + webmvc :18090")
        a2ui("runtime-a2ui\nA2UI page :18029")
        copilotkit("runtime-copilotkit\nCopilotKit chat :18030")
        shell("runtime-cli\nShell REPL")
        tui("runtime-tui\nfull-screen TUI")
        rcommon("runtime-common\nthe engine")
        a2a --> rcommon
        a2ui --> rcommon
        copilotkit --> rcommon
        shell --> rcommon
        tui --> rcommon
    end

    subgraph builder["builder"]
        buildercli("builder-cli\npicocli, native binary")
        buildercommon("builder-common\ngenerate · validate · eval")
        buildercli --> buildercommon
    end

    subgraph admin["admin — observation only"]
        adminserver("admin-server\nfleet view :18091")
        adminclient("admin-client\nthe runs library")
        adminserver --> adminclient
    end

    subgraph tools["tools addon"]
        toolscoding("tools-coding\ncoding tool groups")
    end

    subgraph skills["skills family"]
        skillevaluator("skill-evaluator\nTier 1 validation")
        skilljs("skill-scripts-js\nGraalJS")
        skillpy("skill-scripts-py\nGraalPy")
    end

    subgraph contracts["shared contracts"]
        specformat("spec-format\nthe agent-spec format")
        specsources("spec-sources\nfile:/git: — shared by all three")
        trace("trace\nTraceRecord + TraceStore SPI")
        modelendpoints("model-endpoints\nthe endpoint gate")
        testsupport("testsupport\ntest-jar only")
    end

    studio("studio\nVue 3 + Quasar + Spring Boot")

    specsources --> specformat
    buildercommon --> trace
    buildercommon --> specformat
    buildercommon --> specsources
    buildercommon --> skillevaluator
    buildercommon --> skilljs
    buildercommon --> skillpy
    rcommon --> trace
    rcommon --> specformat
    rcommon --> specsources
    rcommon --> skilljs
    rcommon --> skillpy
    a2a --> adminclient
    a2ui --> adminclient
    copilotkit --> adminclient
    shell --> adminclient
    tui --> adminclient
    a2a -->|provided| toolscoding
    studio -->|builds specs| buildercommon
    studio --> rcommon
    studio --> trace
    studio --> specformat
    studio --> specsources
    studio --> modelendpoints
    adminclient --> trace
    adminserver -.->|observes over HTTP| surfaces

    subgraph poc["poc/ — frozen evidence, outside the reactor"]
        pocmod("33 POCs + poc-support\ndepend on no product module")
    end

    surfaces ==>|banned| builder
    surfaces -.->|banned| pocmod

    classDef entry fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef engine fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef build fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    classDef observe fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    classDef tool fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef skill fill:#173627,stroke:#5fe3a1,color:#e8edf6
    classDef contract fill:#3b2809,stroke:#f5a524,color:#e8edf6
    classDef studioN fill:#0b3221,stroke:#2fd08a,color:#e8edf6
    classDef frozen fill:#141a35,stroke:#6f7f97,color:#a6b2c6
    class a2a,a2ui,copilotkit,shell,tui entry
    class rcommon engine
    class buildercli,buildercommon build
    class adminserver,adminclient observe
    class toolscoding tool
    class skillevaluator,skilljs,skillpy skill
    class specformat,specsources,trace,modelendpoints,testsupport contract
    class studio studioN
    class pocmod frozen
```

The root POM (`pom.xml`) aggregates the `modules/` tree by default and the POC tree behind the `poc` profile.

| Tree | Contents |
| --- | --- |
| `modules/` | The shared contracts — the `spec` family (`spec-format`: the agent-spec format, data model, YAML I/O, validation, sample specs; `spec-sources`: the file:/git: sources those specs live in), `trace` (the run-trace record and store), `model-endpoints` (the env-driven endpoint gate), `testsupport` (the shared test fixtures, published as a test-jar) — and the product: the `skills` family (`skill-scripts-js`, `skill-scripts-py`, `skill-evaluator`), `runtime-common`, `runtime-a2a`, `runtime-a2ui`, `runtime-cli`, `runtime-tui`, `runtime-msteams`, `runtime-copilotkit`, the `a2ui` family (`a2ui-render`: the A2UI render
contract — the emitter, its flow templates, the built-in layout and the golden fixtures the
rendering surfaces depend on, the engine not), `builder` (`builder-common`, `builder-cli`), `studio`, the `admin` family (`admin-client`: the run-listing library all six runtime surfaces carry but only the web-served ones load; `admin-server`: the read-only fleet view), the `tools` addon tree (`tools-coding`). |
| `poc/` | 33 numbered proof-of-concept modules. Frozen evidence; outside the default reactor — they build with `-Ppoc`, and depend on no product module: `poc-support` carries verbatim copies of what they consume. |

- `spec-sources` is the only piece shared across the builder, runtime and studio trees: the runtime reads it, the builder
  publishes into it and runs the improvement loop against it, the studio browses sources and drives that loop
  from it. It holds no Embabel agent code, so it stays offline-testable.
- The A2A surface has a module of its own, `runtime-a2a` — the third sibling over the engine:
  it depends on the runtime's `runtime-common` module and runs it in-process, then serves the runs it performs over the A2A
  protocol at `/a2a` and over the Embabel platform's own webmvc endpoints (introspection, process status and
  SSE under `/api/v1/*`). It is a long-lived web application, not a command: its launcher takes no run
  arguments. The surface used to live inside the runtime itself — the module that owned the services it
  calls — and moved out when the runtime became the engine alone; the studio dropped A2A hosting in the same
  pass, so the `runtime-a2a` module is the dedicated A2A server. What it serves: [`runtime.md`](runtime.md) §A2A surface.
- The A2UI surface is the other way round: it has a module of its own, `runtime-a2ui`, which
  depends on the runtime's `runtime-common` module for the engine and runs it in-process, and
  renders every run through the shared `a2ui-render` contract in the `a2ui` family — the emitter,
  its flow templates and the built-in layout — so the engine stays flow-agnostic and carries no
  jinjava; the engine keeps carrying the `embabel-smith.layout` property string the contract's
  resolver reads. It serves one page and an
  A2A leg of its own — `POST /a2a`, JSON-RPC over A2A protocol 0.3, the goals travelling on the agent card's
  skill list — plus the page's chrome, `GET /api/layout` and `GET /api/status`, from a single origin, so the page
  needs no cross-origin grant and no second service, and the runtime stays surfaceless — every
  browser-facing endpoint lives in this module. It binds port `18029` by
  default (`SERVER_PORT` overrides), carries no authentication and no TLS, and leaves exposure a deployment
  decision rather than opening a port on its own. Its own code registers exactly those endpoints plus the
  `admin-client` run listing the host enables, pinned by
  `ServesNothingBeyondTheSurfaceIT`. What it serves: [`runtime.md`](runtime.md) §A2UI surface.
- The Spring Shell surface is the A2UI surface's sibling: `runtime-cli` depends on
  the runtime's `runtime-common` module for the engine and runs it in-process, but puts the same goals in front of a
  person through a terminal REPL instead of a browser page — the shape the Embabel examples carry for a
  command-line agent, via `embabel-agent-starter-shell` (Spring Shell 4 with JLine), which the root POM's
  `dependencyManagement` names. It has **no web layer**: the starter's own environment post-processor pins
  `spring.main.web-application-type` to `none`, the launcher states the same as a system property, and
  `CliBootsWithoutAWebLayerIT` proves the booted context holds no `WebServer`. Its two commands are `run`
  — the retired runtime `smith run` command's work, driving the same `AgentSpecRunService` the other
  surfaces drive — and `goals`, which lists the goal names a source exports that this deployment would
  accept, filtered by the same per-spec checks a run applies. Its deployment defaults mirror the A2UI
  surface's — the spec source (`embabel-smith.source`, default `folder:./agent-specs`) and the tier every
  run executes under (`embabel-smith.trust-tier`, default **HIGH**) — but it binds no port, serves no
  endpoint, and its traces land at the shared default (`~/.embabel-smith/traces/runs.jsonl`) rather than under
  the module's `target/` as the A2UI surface's do: the shell's runs are the machine's runs, readable by
  the studio's run list.
- The full-screen terminal UI is the shell surface's sibling: `runtime-tui` depends on
  the runtime's `runtime-common` module for the engine and runs it in-process, but puts the same goals in front of a
  person as a full-screen rich TUI built on [Tamboui](https://github.com/tamboui/tamboui) — one chat:
  a transcript of turns over a pinned composer, goals picked through `/` autocomplete. The toolkit
  layer over the JLine 3 backend is pinned to GA 0.7.0 by the root POM's `tamboui-bom` import. It has
  **no web layer**, like the shell: the launcher pins
  `spring.main.web-application-type` to `none` as a system property, and `TuiBootsWithoutAWebLayerIT`
  proves the booted context holds no `WebServer`. Runs execute off the render thread on a single-thread
  daemon executor, so the screen keeps drawing while a run is in flight; the engine reports no per-step
  progress, so the turn holds a pending assistant message until the run completes and the outcome
  lands in it, inventing no step content. The session's state lives in terminal-free plain Java,
  which is what lets the view's behavior be unit-tested without a terminal — the view itself is
  verified by rendering it headlessly into a buffer. Its deployment defaults mirror the shell surface's — the spec source
  (`embabel-smith.source`, default `folder:./agent-specs`) and the tier every run executes under
  (`embabel-smith.trust-tier`, default **HIGH**) — and its traces land at the shared default, the
  machine's runs again. Logging never touches the console: `logback-spring.xml` routes every line to
  `~/.embabel-smith/logs/embabel-smith-tui.log`, and the engine's own `System.err` posture announcements
  are redirected to a file beside it for the life of the UI, because Tamboui renders directly in the
  terminal and a second console writer would corrupt the screen.
- The MS Teams surface is the runtime engine behind a Teams bot: `runtime-msteams` depends on
  the runtime's `runtime-common` module for the engine and runs it in-process, and serves the runs
  it performs to Microsoft Teams as Bot Framework activities at a single `POST /api/messages`
  endpoint — a message activity becomes a run of `AgentSpecRunService` and its report rides back as
  text or as an Adaptive Card 1.5 attachment, a `conversationUpdate` that added the bot earns a
  greeting, and an invoke carrying a message starts a run. The layer is thin because Microsoft's
  current SDKs — the Teams SDK, the Microsoft 365 Agents SDK — ship TypeScript, C# and Python lines
  only, and the Bot Framework Java SDK has been unmaintained since 2022: the module speaks the Bot
  Framework HTTP contract directly — activity routing, the signed-activity-token verification
  (the Bot Framework's static OpenID metadata, RS256 against its JWKS document, the connector
  contract's claim checks), the Adaptive Card JSON, and the connector REST send.
  `embabel-smith.msteams.delivery` picks where the reply travels — `echo` answers inside the HTTP
  response, which is what the Microsoft 365 Agents Playground local loop reads; `connector`
  acknowledges at once and sends through the connector off a virtual thread, which is what a real
  Teams channel needs of a run slower than its patience. It binds port `18031` by default, carries
  auth off by default for the Playground loop, and its own code registers exactly those endpoints.
  What it serves: [`runtime.md`](runtime.md) §MS Teams surface.
- The CopilotKit surface is the runtime engine behind a chat page: `runtime-copilotkit` depends on
  the runtime's `runtime-common` module for the engine and runs it in-process, and serves the Vue
  chat plus the endpoint surface the `@copilotkit/vue` client speaks — the `/api/copilotkit` info
  handshake and the agent's AG-UI run route — from one process, so the page needs no cross-origin
  grant and no second service. A chat turn becomes a run of the gated `AgentSpecRunService` every
  surface uses, and a run answers through the spec's presentation declaration: a spec that declares
  one answers with its widget beside the chat bubbles, a spec that declares none with the engine's
  text reply. It binds port `18030` by default, and carries no authentication and no TLS — anyone
  who can reach the port can start a real run through the chat, so it is a local development
  surface. Its endpoints and configuration are in its own
  [README](../../modules/runtime/runtime-copilotkit/README.md), and the first run in
  [`quickstart-copilotkit.md`](../guides/quickstart-copilotkit.md).
- The admin family is the fleet's read-only view, and the only product modules whose whole purpose is
  observation: `admin-client` is a library that adds a run listing — `GET /api/admin/runs` — to
  whichever web-serving host enables it, built from an event ledger plus a trace reader because the
  platform API exposes no enumeration; `admin-server` is the application that registers runtimes
  (manually and by self-registration, merged by identity), probes their standard surface, pulls their
  listings and follows their buffered event streams, and renders it all read-only on a Vue 3 + Quasar
  frontend at port 18091. Neither module carries an edge to `runtime-common`, the builder or the
  studio — the family observes the platform and runs no engine. What it serves:
  [`admin.md`](admin.md).
- The opt-in is `EmbabelSmithA2aAutoConfiguration`, listed in the `runtime-a2a` module's
  `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`, and conditional on
  `embabel-smith.a2a.enabled` with no `matchIfMissing` — so a module that merely depends on the runtime opens
  no endpoint and no port, carrying no surface class at all, and the surface's own launcher sets the flag
  itself. The servlet mode and the `18090` default those beans need arrive from
  `EmbabelSmithA2aEnvironmentPostProcessor`, registered in that module's `META-INF/spring.factories` under
  `org.springframework.boot.EnvironmentPostProcessor`, as one property source added with `addLast` — the
  lowest precedence, so the host's own config files, `SERVER_PORT` and `SPRING_APPLICATION_JSON` all outrank
  it, and with the flag absent the source contributes nothing.
  Pinned by `EmbabelSmithA2aEnvironmentPostProcessorTest`.
- The engine each product module listens on is named in its own pom: the `runtime-a2a` module declares
  `spring-boot-starter-web` outright rather than inheriting one, and the studio declares its own because it
  is the UI. The runtime itself declares no web starter — it is a library, and every servlet engine in the
  product is declared by the module that serves on purpose. the `runtime-a2a` module also names
  `embabel-agent-starter-webmvc`, which is what answers the platform's introspection paths of a compiled
  image. The studio's `main` still sets the web type as a system property, because a
  transitive jar ships a classpath `application.properties` saying `none`.
- `skill-evaluator` is the **Tier 1 skill validator**: a static pipeline (`Tier1Runner`) over a
  skill or a folder of skills, with one `ValidationResult` per validator — schema, license, hygiene, version,
  quality score, script lint, Python syntax, code risk, and the security family (secrets, PII, Unicode
  smuggling). It is a port of a Python `tier1` validator: no model call, and it depends only on SnakeYAML and
  Jackson. Its consumer is the builder's `skill` target — `skill/SkillInspector` is the only production class
  outside the module that imports `org.iromu.embabel.smith.skill.evaluator`; the root POM's
  `dependencyManagement` names it and the builder depends on it. Which checks block:
  [`builder.md`](builder.md) §`skill`.
- `skill-scripts-js` and `skill-scripts-py` are the shared homes of the in-JVM skill-script engines:
  `GraalJsSkillScriptExecutionEngine` runs a skill's `scripts/*.js` on GraalJS and
  `GraalPySkillScriptExecutionEngine` its `scripts/*.py` on GraalPy — no Node, no Python interpreter, no
  container, no GraalVM distribution. The builder and the runtime both depend on it; the builder publishes
  the bean under `embabel-smith.builder.skill-scripts.enabled` (off by default) with
  `embabel-smith.builder.skill-scripts.engine` picking one language per builder instance, the runtime
  selects through `embabel-smith.tools.scripts.engine`, `graaljs` and `graalpy` being two of six selectable
  values. GraalPy has no native-image support, so `graalpy` is refused in a native binary. The surface a
  script is written against: [`skill-scripts.md`](../concepts/skill-scripts.md).

### The coding tool addon

The served surface depends on the coding addon (`tools:tools-coding`) at **provided** scope, so the `runtime-a2a` module's
own boot answers the `file` role — the one process in the repository that registers it — while a module that
depends on `runtime-a2a` inherits none of it: a provided edge stops at the module that declares it. The runtime
itself carries the addon at **test** scope only, as a fixture for the engine's tool-group resolution tests; no
main source imports its types.

- Provided in the `runtime-a2a` module and re-declared at `runtime` scope in its native profile: process-aot reads the
  compile classpath, where `provided` is visible, but native-image builds from the runtime classpath, where it
  is not — the classes the AOT pass decides to wire have to be in the image too.
- `CodingToolGroupsAbsentIT` (studio) and `CodingToolGroupsOnThisBootIT` (runtime-a2a) boot a host with its
  existing property set and assert, from opposite sides of the same edge: what the resolver answers for
  `file`; whether the addon's auto-configuration class is on the classpath; that a role nothing registers is
  answered with a blank group and a non-blank failure message rather than a group; and that upstream's `math`
  still resolves — the live-resolver control that stops an absence from passing because the resolver was never
  populated.
- Adding the addon to the studio's pom at `test` scope turns three of that test's four assertions red — the
  classpath check, the registered-role list, and the blank-group-and-explanation answer, which then yields a
  real `file` group whose provider is `embabel-smith` — while the `math` control stays green.
- The two product poms carry no `bannedDependencies` entry for the addon: that pair is the pin, and a ban
  would harden against a change the pair cannot see.
- The addon's switches and refusals: `modules/tools/tools-coding/README.md`.

## Extract, do not depend

Product modules copy-and-generalize POC logic rather than depending on `poc-*` artifacts. A POC module is a
Spring Boot *launcher* — fat with web starters and demo mains whose configuration would leak into the product
— and POCs are frozen evidence whose fate must not entangle the product.

- `maven-enforcer-plugin` runs a `bannedDependencies` rule on `modules/pom.xml`: execution
  `ban-poc-dependencies`, banning `org.iromu.embabel-smith:poc-*`.
- The rule matches the group literally, so a `groupId` rename voids the ban silently and the build stays green.
  Re-check the exclude against `pom.xml`'s `<groupId>` after any rename and prove it with a temporary POC
  dependency.
- With the POCs outside the default reactor, this ban is the only thing between a product module and a stale
  `poc-*` jar resolved from the local repo.

## POCs are frozen evidence

- Product work never edits anything under `poc/`. A POC's job was to de-risk exactly one claim, in its own
  module; folding new behavior into one changes its identity and makes it unclear which claim it still
  evidences.
- The profile exists because the POCs are evidence, not shipped code: they are slow to build (POC 17's ONNX
  bundle, POC 20's encoder) and their model-dependent tests are endpoint-gated, so a default build of the
  product pays for neither.
- `-pl poc/…` therefore needs `-Ppoc` — Maven can only select a module that is in the reactor. `POC=1` on a
  `make` target adds it; a `MODULE` under `poc/` implies it.
- The model-layer guard is prod-only for the same reason: the POCs keep raw callers, being the legitimate
  comparison arms POC 24 and POC 25 measured against — [`model-layer.md`](model-layer.md).

### Where a shared type goes

When two product modules need one type, it moves down to a shared contract module — `spec-format` or `trace` — rather than becoming an edge between
them. `TraceRecord` and `TraceStore` live in the `trace` module (`org.iromu.embabel.smith.trace`): importing the record from the
runtime would have made the builder depend on the runtime, the two would have stopped being siblings, and the
runtime's fate would have become the builder's. The same rule settles the lifecycle state — a second reader
of it is the trigger for moving those types down, not for adding an edge between the modules that read it.

## Test gating taxonomy

Every module separates what runs offline from what needs an external resource. A gated test fails with a clear
configuration error, never an opaque model error.

| Gate | Needs | Offline behaviour |
| --- | --- | --- |
| offline | nothing | always runs |
| endpoint-gated (`@Tag("live")`) | an OpenAI-compatible endpoint via `OPENAI_CUSTOM_*` | skipped |
| local-model-gated | a one-time model download (POC 17's ONNX bundle, POC 20's encoder) | logic mocked, build green |
| docker-gated | a container the app manages (POC 19's llama.cpp server) | endpoint stubbed, build green |

- Extraction keeps the discipline: logic pulled from a POC into `modules/` keeps the POC's offline
  unit-testability, and anything touching the model stays endpoint-gated.
- **No model endpoint is ever hardcoded.** Base URL, key and model list come from the environment (Embabel's
  `openai.custom`). A committed config would leak credentials and stop the project running elsewhere.
- Where an external service would otherwise be mocked at the HTTP level, the code injects a transport seam
  (`EmbeddingTransport`, injectable gate probes) or runs a real `com.sun.net.httpserver.HttpServer`
  in-process, so the round-trip is exercised offline.
- Git behaviour is tested against local bare repos (`git init --bare`): clone, fetch, ref-pinning and
  unknown-ref errors, with no network.

## The live group is opt-in

The split between unit and integration tests is physical, not nominal: surefire runs the `*Test` units
(no endpoint, no model) at the `test` phase, failsafe runs the `*IT` integration tests at the
`integration-test` phase, and `mvn verify` runs both. Every test needing a real model endpoint carries
`@Tag("live")` and is an `*IT` integration test: it boots the shipped application and spends real model
calls, which is why it sits apart from the unit suite. The root `pom.xml` excludes the group through
`test.excludedGroups`, which defaults to `live` and configures both plugins in `pluginManagement`, so
every module inherits the policy — a new module cannot forget it. A plain `mvn verify` runs no live test
whether or not an endpoint is configured, which is what makes the default reactor green on a machine with
no model.

- Each live test keeps `@EnabledIfEnvironmentVariable(named = "OPENAI_CUSTOM_BASE_URL")` *beside* the tag: the
  tag answers "should this run by default", the env condition answers "can it run here". An opted-in run with
  no endpoint is a wall of skips, not failures. Removing the env condition turns skips into failures; removing
  the tag makes `make test` depend on a model agreeing.
- Enumerate the live tests against the tree, not against a list in a page:
  `grep -rn '@Tag("live")' modules/*/src/test | grep -v '\*'`. The `grep -v` is load-bearing — two builder tests
  (`tools/ExposedToolGroupsIT`, `tools/ValidationToolGroupIT`) carry the tag's *name* in a comment
  explaining why they deliberately do not carry the tag, so a plain `grep -rln` counts two tests that never
  run live. The builder's example suites are not in it: removed on 2026-11-17, and building against a live
  model is now hand-started scripts under `examples/` that the live target does not run
  ([`builder.md`](builder.md) §Live verification).
- The `live` Maven profile is the only opt-in: it clears `test.excludedGroups` and sets `test.groups=live`
  together, so an activated profile runs exactly the `@Tag("live")` tests. `make test-live` is the supported
  entry point; on a bare Maven the whole opt-in is `-Plive verify` — failsafe runs the `*IT`s at `verify`, so
  `-Plive test` alone runs nothing. Do not reach for the two properties by hand — clearing the exclusion alone
  would let live tests join every run, and selecting the group alone selects nothing while the exclusion still
  applies. Commands: [`../guides/quickstart.md`](../guides/quickstart.md).

## Cross-cutting invariants

- **Validate before write.** A generated spec is never written unless the deterministic `AgentSpecValidator`
  passes it. The throwaway-platform deploy comes later, as the eval: the write gate is static, so an invalid
  spec is blocked before anything lands on disk. This is the guardrail that makes "generate with no code"
  safe.
- **The static security scan gates publication.** A `CRITICAL` finding blocks the publish; `WARN` findings
  force review without blocking. The scale is `INFO` / `WARN` / `CRITICAL` — there is no `HIGH`.
- **Trust tiers are recorded in the trace**, so a policy block is never mistaken for a bad spec —
  [`trust-and-lifecycle.md`](trust-and-lifecycle.md).
- **A `git:` publish pushes or it is refused.** A no-push commit would live only in the publisher's
  temporary clone and die with `close()`, so pushing takes an explicit `--push`; folder publishes never
  push; name collisions need `--overwrite` — [`spec-sources.md`](../reference/spec-sources.md) §Publishing.
- **Every run emits a trace record.** The improvement loop has no other evidence source.
- **The runtime never depends on the builder.** ADR 0002 is enforced, not merely true:
  `modules/runtime/pom.xml` carries a `bannedDependencies` rule banning every
  `org.iromu.embabel.smith.builder` artifact across the runtime tree — scoped there because the
  studio's builder edge is legitimate.

## Local state

| Path | Owner | Notes |
| --- | --- | --- |
| `~/.embabel-smith/spec-sources/<uri-hash>` | `GitSpecSource` | one subdirectory per source, so two repositories cannot collide; re-resolve is `fetch` + `checkout`; a cache with no `.git` is replaced by a fresh clone — [`spec-sources.md`](../reference/spec-sources.md) |
| `~/.embabel-smith/traces/runs.jsonl` | `JsonlTraceStore` | default trace file; `--trace-dir` overrides the directory |
| `~/.embabel-smith/studio/` | `StorageSettingsService` | holds `storage.json` at mode `0600` — [`studio.md`](studio.md) §Storage |

The admin server writes no local state: its registry and telemetry ring live in memory only
([`admin.md`](admin.md)).

## Ports

Port 8080 is held by an unrelated local service, so the POCs and the studio take explicit ports.

| Port | What |
| --- | --- |
| 18080 | POC 13's MCP server |
| 18081 | POC 19's llama.cpp container |
| 18090 | the A2A surface — the port `EmbabelSmithA2aEnvironmentPostProcessor` contributes as that surface's default, the port `make run-a2a` passes as `SERVER_PORT` when it boots the `runtime-a2a` module, and the port `docker/docker-compose.yml` publishes for the runtime service |
| 18029 | the A2UI surface — the port `runtime-a2ui` serves its page and its run endpoint on by default, overridable with `SERVER_PORT` |
| 18030 | the CopilotKit surface — the port `runtime-copilotkit` serves its chat and run endpoint on by default, overridable with `SERVER_PORT` |
| 18031 | the MS Teams surface — the port `runtime-msteams` serves its messaging endpoint on by default, overridable with `SERVER_PORT` |
| 18091 | the admin server — the port `admin-server` binds by default, overridable with `SERVER_PORT` |
| `SERVER_PORT` | anything else |

POC 16's sidecar also defaults to 18090, so running that launcher and the A2A endpoint at the same time needs
one of the two moved.

## Build proof surface

- Checkstyle runs in Maven's `validate` phase, so a style violation fails `make build` and `make test`, not
  only the lint target. The reactor stops at the first failing module, so one violation early in the build
  hides every module behind it — read the *first* error, not the last.
- The pre-commit hook installed by `make setup` runs `make lint`; a clone without it commits unchecked.
- `make lint` runs the project's SpringChecks across the reactor; `make checkstyle-module MODULE=…` runs the
  same checks against one module. Entry points: [`../guides/quickstart.md`](../guides/quickstart.md).
- `make module` appends `-DskipTests`, so `make module … GOAL=test` compiles without running anything —
  running a POC module's tests needs `make test-module MODULE=poc/poc-1-no-code-runtime` instead.
- Four architecture invariants run under `make test` as `*Test` units: the runtime never touches the
  compilation API, `builder.core` reaches no feature package, the evaluator's lower layers depend
  back on nothing above them, and no studio production class touches the JDK `HttpClient` —
  `RuntimeArchitectureTest`, `BuilderArchitectureTest`, `SkillEvaluatorArchitectureTest`,
  `StudioArchitectureTest`.
- `make coverage`, `make mutation`, `make bugs` and `make dead` are manual measurement targets, not CI steps:
  coverage runs under the opt-in `coverage` profile with no floor yet, PIT covers runtime-common and
  spec-sources, SpotBugs gates at High priority only — the product's existing Medium findings are
  measured, not gated — and PMD's unused-code scan is report-only, its findings measured, not gated.
- `.github/workflows/offline-verification.yml` runs `make build`, `make test`, `make test-frontend` and
  `make lint` on every pull request and every push to the default branch — the same four commands, no
  endpoint and no secrets, so a failure there reproduces locally. Style violations and broken
  test-compiles in any module of the default reactor therefore fail on the change itself rather than
  depending on someone's local hooks.
- Its scope is the default reactor and no wider: not `poc/`, and the live group excluded — so the
  live-only paths listed under Evidence stay unproven by CI exactly as they are by a local run. The
  exclusion is the pom's `test.excludedGroups`, not the workflow — `make test` sources
  `~/.config/env/llm.env` **when that file exists** and exports the endpoint vars, and a CI runner simply has
  no such file. Since 2026-11-17 that export no longer decides whether live tests run; it is there so a
  module's own endpoint-aware *wiring* configures the same way it does in production.

## Evidence

- Module map, the provided edge in both directions, and the coding addon's absence from the studio —
  `CodingToolGroupsAbsentIT`, `CodingToolGroupsOnThisBootIT`; the addon's absence from the reactor —
  `ban-poc-dependencies` in `modules/pom.xml`.
- `skill-evaluator` as a framework-free, model-free port — the module's own tests; its blocking/advisory split —
  `builder/skill/SkillInspector` and [`builder.md`](builder.md) §`skill`.
- Gating taxonomy, in-process `HttpServer` round-trips, git behaviour against bare repos — the per-module
  offline suites.
- No hardcoded endpoint — `ModelEndpointConfig` detects the provider from the environment's endpoint
  variables; the `openai.custom` property binding is the runtime `application.yml`'s;
  [`model-layer.md`](model-layer.md).
- Live-group exclusion and the env condition beside it — the root `pom.xml`'s `test.excludedGroups`
  (default `live`, configuring surefire and failsafe alike) plus each live test's
  `@EnabledIfEnvironmentVariable`.
- The four architecture invariants and the measurement targets' gates — `RuntimeArchitectureTest`,
  `BuilderArchitectureTest`, `SkillEvaluatorArchitectureTest`, `StudioArchitectureTest`, and the
  `coverage` profile, the PIT module slice and the SpotBugs `failThreshold`, all declared in the root
  `pom.xml`.
- `bannedDependencies` matched the group literally and was voided silently by a `groupId` rename for a whole
  rename cycle, unnoticed because the rule is visible only when violated — **unpinned**; the re-check after a
  rename is a manual step.
- What a green `make test` does not prove — every item below is **live-only**, executed only by the `@Tag("live")`
  tests, and everywhere else it runs against a substituted generator, caller, platform or publisher:
  - the builder's pipeline on real model output through to a **published** spec — offline build tests cover
    validation, scoring, recommendation, the security gate and the publish mechanics, never a spec the model
    produced. `LiveBuildIntegrationIT`, `LiveExampleBuildIT`,
    `eval/DeployedBuilderSpecCallsValidateSpecIT`, one method of `eval/ToolGroupBindingTest`. This is also
    where the `embabel` technique's known upstream limit is evidenced, at its generation seam —
    [`builder.md`](builder.md).
  - the runtime's **successful** run — source resolved, specs ingested, a goal planned and achieved, its trace
    record written. The offline runtime tests say so in their own javadoc: they cover the failure paths, and
    "the success path is covered by the endpoint-gated integration test". `LiveRunIntegrationIT`.
  - the studio's three production REST surfaces (run a goal, build a spec, one loop iteration) with the real
    model-backed cores wired — offline, the controller tests substitute those cores.
    `improve/RestIntegrationIT`, `improve/LiveLoopIntegrationIT`, `storage/SpecsKeyMigrationPostgresIT`.
  - the improvement loop's full iteration — real refine, real re-eval, publishing an improved spec — rather
    than the queue and gate mechanics the offline `ImprovementLoopTest` drives with fakes.
  - the A2A endpoint answering a real task: a `message/send` that runs the goal and returns a completed task
    carrying the output as an artifact, and the streaming form closing with a terminal `completed` status
    update. Offline, `RunBackedA2ARequestHandlerTest` stubs the run service, so it proves the handler drives
    the runner correctly — never that a goal actually runs behind it. `a2a/EmbabelSmithA2aLiveIT`.
  - `LiveExampleBuildIT` builds one hand-written 1.5 KB blueprint through both targets and asserts the shape
    the document dictates — the goal's output type is the deliverable it names, the stages are there, the
    skill carries a gradeable suite. It is asserted, not recorded, which is what the `examples/` scripts
    cannot be.
