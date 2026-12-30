# modules/

The product. The modules here do what the project claims: generate an agent spec from a
description, publish it into a spec source, ingest that source with zero compilation and run a GOAP
plan to an exported goal, and operate the trace-driven loop that improves the spec — with a browser UI,
an A2UI surface, two terminal surfaces, an MS Teams surface, a CopilotKit chat surface and an A2A
endpoint as the surfaces over all of it.

`modules/` is an aggregator POM (`modules`) with nested aggregators — `spec/` for the agent-spec
contract (the format and its sources), `skills/` for the skill machinery, `builder/` for the builder
application, `runtime/` for the engine and its served surfaces, `a2ui/` for the render contract the
rendering surfaces share, `tools/` for the tool addons, and `admin/` for the operator's fleet view —
so it builds as one reactor and carries the one rule that holds the product apart from the POCs. The
agent-spec format is framework-free and lives here: [`spec/spec-format`](spec/spec-format) is the data
model and validator that both the producer and the consumer depend on.

## Modules

| Module | What it is | Its own page | The detail |
| --- | --- | --- | --- |
| `spec-format` | the agent-spec format contract: data model, YAML I/O, validation, sample specs — framework-free and fully offline-testable | [README](spec/spec-format/README.md) | [`docs/reference/spec-format.md`](../docs/reference/spec-format.md) |
| `spec-sources` | `folder:` and `git:` spec sources — discovery, ref pinning, local cache, content hashes | [README](spec/spec-sources/README.md) | [`docs/reference/spec-sources.md`](../docs/reference/spec-sources.md) |
| `trace` | the run-trace contract — `TraceRecord` and `TraceStore`, the shared type that keeps the runtime and the builder siblings instead of an edge between them | [README](trace/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Where a shared type goes |
| `model-endpoints` | the env-driven endpoint gate — `ModelEndpointConfig` detects the provider from the environment; no artifact hardcodes an endpoint | [README](model-endpoints/README.md) | [`docs/architecture/model-layer.md`](../docs/architecture/model-layer.md) §Provider detection |
| `testsupport` | the shared test fixtures, published as a test-jar — the sidecar stub and the offering-contract library the surfaces diff against | [README](testsupport/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Test gating taxonomy |
| `skill-scripts-js` | the in-JVM GraalJS engine for skill scripts, shared by the builder and the runtime | [README](skills/skill-scripts-js/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Module map |
| `skill-scripts-py` | the in-JVM GraalPy engine — the Python sibling, the same SPI; the `graalpy` choice is refused in a native binary | [README](skills/skill-scripts-py/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Module map |
| `skill-evaluator` | the Tier 1 static skill validator — a port of a Python `tier1` pipeline; no model call, and SnakeYAML and Jackson are its only dependencies | [README](skills/skill-evaluator/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Module map |
| `runtime-common` | the no-code engine: ingest a source, deploy its step definitions, plan, execute, write a JSONL trace. It is a library, not an application — every served surface runs it in-process | [README](runtime/runtime-common/README.md) | [`docs/architecture/runtime.md`](../docs/architecture/runtime.md) |
| `runtime-a2a` | the runtime's served surface: it runs the engine in-process and serves the runs it performs over A2A 0.3 at `/a2a` and over the platform's own webmvc endpoints. A long-lived web application whose own launcher sets `embabel-smith.a2a.enabled` | [README](runtime/runtime-a2a/README.md) | [`docs/architecture/runtime.md`](../docs/architecture/runtime.md) §Served surface |
| `runtime-a2ui` | the runtime's browser surface: it runs the engine in-process and renders a run of any installed spec as a generated UI | [README](runtime/runtime-a2ui/README.md) | [`docs/architecture/runtime.md`](../docs/architecture/runtime.md) §A2UI surface |
| `a2ui-render` | the shared A2UI render contract: the emitter that turns a run's trace record and the spec's presentation declaration into A2UI v1.0 wire messages, the layout resolver, the flow templates and the golden fixtures — the surfaces that render depend on it, the engine does not | [README](a2ui/a2ui-render/README.md) | [`docs/architecture/runtime.md`](../docs/architecture/runtime.md) §A2UI surface |
| `runtime-cli` | the runtime's terminal surface: it runs the engine in-process and puts its goals at a person's command line — bare text routes itself to the goal that fits, with `run` and `goals` commands beside it. It has no web layer and binds no port | [README](runtime/runtime-cli/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Module map |
| `runtime-tui` | the runtime's full-screen terminal surface: it runs the engine in-process and shows the same goals in a TUI | [README](runtime/runtime-tui/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Module map |
| `runtime-msteams` | the MS Teams surface: runs the engine in-process and serves its runs to Microsoft Teams as Bot Framework activities at a single `POST /api/messages` endpoint — a message activity becomes a run of `AgentSpecRunService` and its report rides back as text or an Adaptive Card 1.5 attachment; it speaks the Bot Framework HTTP contract directly because Microsoft ships no maintained Java SDK line | [README](runtime/runtime-msteams/README.md) | [`docs/architecture/runtime.md`](../docs/architecture/runtime.md) §MS Teams surface |
| `runtime-copilotkit` | the chat surface: a Vue chat plus the `/api/copilotkit` endpoint surface the `@copilotkit/vue` client speaks, from one process running the engine in-process; a spec that declares a presentation answers with its widget, a spec that declares none with the engine's text reply | [README](runtime/runtime-copilotkit/README.md) | [`docs/concepts/presentation-declaration.md`](../docs/concepts/presentation-declaration.md) |
| `builder-common` | the builder machinery as a library: two candidates, validate, eval and refine, security scan, lifecycle stamp, publish — hosted by the CLI and the studio alike | [README](builder/builder-common/README.md) | [`docs/architecture/builder.md`](../docs/architecture/builder.md) |
| `builder-cli` | the builder's CLI surface: the launcher, the picocli commands and the native binary over that library | [README](builder/builder-cli/README.md) | [`docs/architecture/builder.md`](../docs/architecture/builder.md) |
| `studio` | one Spring Boot app and a Vue 3 + Quasar SPA: run, build, inspect, govern, operate, configure | [README](studio/README.md) | [`docs/architecture/studio.md`](../docs/architecture/studio.md) |
| `admin-client` | the opt-in library a web-serving runtime installs: an event ledger and a trace reader behind the run listing and its steps read, plus a configurable push that registers the runtime with an admin server | [README](admin/admin-client/README.md) | [`docs/architecture/admin.md`](../docs/architecture/admin.md) §admin-client |
| `admin-server` | the application an operator runs: registers runtimes by URL and by self-registration, probes them for inventory and health, pulls their run listings and follows their runs over the buffered event stream — read-only, pinned by IT | [README](admin/admin-server/README.md) | [`docs/architecture/admin.md`](../docs/architecture/admin.md) §admin-server |
| `tools` | an aggregator of tool addons, one submodule per capability family (`tools-coding`: `file`, `shell`) | [README](tools/tools-coding/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) |

## The dependency shape

The shared contracts sit below the product: the `spec` family (the format and its sources), `trace`,
`model-endpoints` and `testsupport`. Above them the graph is deliberately sparse:

- `spec-sources` is the only module with more than one consumer outside its family — the runtime reads
  it, the builder publishes into it, the studio browses it. It holds no Embabel agent code, which is
  what keeps it offline-testable.
- **The runtime and the builder do not depend on each other, in either direction.** They are siblings —
  enforced, not merely kept clean: the runtime tree bans every `org.iromu.embabel.smith.builder`
  artifact. Where they need to share a type, the type moves down to a shared contract (`trace`, the
  `spec` family) rather than an edge appearing between them — that is why `TraceRecord` and `TraceStore`
  live in `trace`.
- The studio depends on the runtime and the builder, and implements neither; the code it owns is
  persistence and view glue. It declares no A2A starter: A2A hosting moved out to `runtime-a2a`, and the
  studio serves none of the surface.
- The A2A surface is its own module — `runtime-a2a` — a sibling that depends on the
  runtime and runs it in-process, the same shape the A2UI and CLI surfaces carry. Its request handler
  calls `AgentSpecRunService`, and because the edge points down at the engine there is no
  runtime-to-surface edge that could cycle, which is what the deleted `embabel-smith-a2a-starter`
  eventually proved cannot be hidden by `provided` or `optional`. The gate stayed a property rather
  than becoming a classpath accident: `embabel-smith.a2a.enabled` has no `matchIfMissing`, and the
  surface's own launcher is the only configuration that sets it.
- The A2UI render contract sits below the rendering surfaces: `runtime-a2ui` and
  `runtime-copilotkit` depend on `a2ui-render`, and the engine bans the family — `runtime-common`
  carries neither the dependency nor jinjava, so no engine consumer renders. Where the contract and
  the engine meet is one property string, `embabel-smith.layout`, which the engine carries and the
  contract's resolver reads.
- A tool addon depends on **no** product module, so one can be added to or removed from a deployment
  without host code. The `runtime-a2a` module declares the coding addon at `provided` scope: the served boot —
  the one process that serves A2A — gets the `file` role, while the studio, which reaches the runtime
  as a dependency, resolves neither role, because a provided edge stops at the module that declares
  it. The runtime itself carries the addon at `test` scope only.

## What this POM enforces

`maven-enforcer-plugin` runs `ban-poc-dependencies` here, banning `org.iromu.embabel.smith:poc-*` for
this module and every module below it. Product logic is *extracted* from a POC — copied and
generalized — never depended on, because a POC is a Spring Boot launcher whose configuration would
leak into a product, and because the POCs are frozen evidence whose fate must not entangle the
product.

Two things make that rule weaker than it looks, and both are properties of `bannedDependencies`
rather than of this file. It matches the group **literally**, so a `groupId` rename voids the ban
silently and the build stays green; re-check the exclude against the root POM's `<groupId>` after any
rename and prove it with a temporary POC dependency. And it only ever fires on a violation, so nothing
about a passing build says the rule is wired at all. Since the POCs moved behind the `poc` profile,
this ban is the only thing standing between a product module and a stale `poc-*` jar resolved from the
local repo.

## Conventions every module here holds

- **Green with no model.** Every test that needs an endpoint carries `@Tag("live")`, and the root
  POM's Surefire config excludes that group through `test.excludedGroups`, inherited by every module
  so a new one cannot forget the policy. `make test` runs the offline suite whether or not an endpoint
  is configured.
- **No endpoint is hardcoded.** Base URL, key and model list come from the environment
  (`OPENAI_CUSTOM_*`, `EMBABEL_MODELS_DEFAULT_LLM`); no artifact ships a URL or a credential, and
  every model call goes through Embabel's `Ai` layer rather than an HTTP client of its own.
- **Anything with an external dependency is gated, and fails with a named configuration error** —
  endpoint-, local-model- or docker-gated — never an opaque model error. Git behaviour is tested
  against local bare repos, HTTP round-trips against an in-process server.

## Building it

From the repository root, `make help` lists the targets; `make build`, `make test` and `make lint` are
the three that CI runs on every pull request, with no endpoint and no secrets. `make test-live` is the
only supported opt-in to the live group. `make native` builds the builder's `embabel-smith` binary and
`make docker-build` the three container images, all documented in
[`docs/architecture/containers.md`](../docs/architecture/containers.md).

The whole design rationale — the module map, the freeze, the gating taxonomy, the model layer, and
where each module keeps its local state under `~/.embabel-smith/` — is
[`docs/architecture/modules.md`](../docs/architecture/modules.md).
