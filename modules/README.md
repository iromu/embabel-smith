# modules/

The product. The modules here do what the project claims: generate an agent spec from a
description, publish it into a spec source, ingest that source with zero compilation and run a GOAP
plan to an exported goal, and operate the trace-driven loop that improves the pack — with a browser UI,
an A2UI surface, two terminal surfaces and an A2A endpoint as the surfaces over all of it.

`modules/` is an aggregator POM (`embabel-smith-modules`) with two nested aggregators — `builder/`
for the builder and its supporting modules, `runtime/` for the engine and its served surfaces — so it
builds as one reactor and carries the one rule that holds the product apart from the POCs. The agent-spec format itself is not here: it is
[`../embabel-smith-common`](../embabel-smith-common), the framework-free data model and validator that both the
producer and the consumer depend on.

## Modules

| Module | What it is | Its own page | The detail |
| --- | --- | --- | --- |
| `embabel-smith-specsource` | `folder:` and `git:` spec sources — discovery, ref pinning, local cache, content hashes | [README](builder/embabel-smith-specsource/README.md) | [`docs/architecture/spec-sources.md`](../docs/architecture/spec-sources.md) |
| `embabel-smith-runtime-common` | the no-code engine: ingest a source, deploy its step definitions, plan, execute, write a JSONL trace. It is a library, not an application — every served surface runs it in-process | [README](runtime/embabel-smith-runtime-common/README.md) | [`docs/architecture/runtime.md`](../docs/architecture/runtime.md) |
| `embabel-smith-runtime-a2a` | the runtime's served surface: it runs the engine in-process and serves the runs it performs over A2A 0.3 at `/a2a` and over the platform's own webmvc endpoints. A long-lived web application whose own launcher sets `embabel-smith.a2a.enabled` | [README](runtime/embabel-smith-runtime-a2a/README.md) | [`docs/architecture/runtime.md`](../docs/architecture/runtime.md) §Served surface |
| `embabel-smith-runtime-a2ui` | the runtime's browser surface: it runs the engine in-process and renders a run of any installed pack as a generated UI | — | [`docs/architecture/runtime.md`](../docs/architecture/runtime.md) §A2UI surface |
| `embabel-smith-runtime-cli` | the runtime's terminal surface: it runs the engine in-process and puts its goals at a person's command line — bare text routes itself to the goal that fits, with `run` and `goals` commands beside it. It has no web layer and binds no port | [README](runtime/embabel-smith-runtime-cli/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Module map |
| `embabel-smith-runtime-tui` | the runtime's full-screen terminal surface: it runs the engine in-process and shows the same goals in a TUI | [README](runtime/embabel-smith-runtime-tui/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Module map |
| `embabel-smith-builder` | generation and the gates after it: two candidates, validate, eval and refine, security scan, lifecycle stamp, publish | [README](builder/embabel-smith-builder/README.md) | [`docs/architecture/builder.md`](../docs/architecture/builder.md) |
| `embabel-smith-skillevaluator` | the Tier 1 static skill validator — a port of a Python `tier1` pipeline; no model call, and SnakeYAML and Jackson are its only dependencies | — | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Module map |
| `embabel-smith-skill-scripts` | the in-JVM GraalJS engine for skill scripts, shared by the builder and the runtime | — | [`docs/architecture/modules.md`](../docs/architecture/modules.md) §Module map |
| `embabel-smith-studio` | one Spring Boot app and a Vue 3 + Quasar SPA: run, build, inspect, govern, operate, configure | [README](embabel-smith-studio/README.md) | [`docs/architecture/studio.md`](../docs/architecture/studio.md) |
| `embabel-smith-tools` | an aggregator of tool addons, one submodule per capability family (`-tools-coding`: `file`, `shell`) | [README](embabel-smith-tools/embabel-smith-tools-coding/README.md) | [`docs/architecture/modules.md`](../docs/architecture/modules.md) |

## The dependency shape

Everything here depends on `embabel-smith-common`. Above that the graph is deliberately sparse:

- `specsource` is the only module with more than one consumer — the runtime reads it, the builder
  publishes into it, the studio browses it. It holds no Embabel agent code, which is what keeps it
  offline-testable.
- **The runtime and the builder do not depend on each other, in either direction.** They are siblings.
  Where they need to share a type, the type moves down to `embabel-smith-common` rather than an edge appearing
  between them — that is why `TraceRecord` and `TraceStore` live there.
- The studio depends on the runtime and the builder, and implements neither; the code it owns is
  persistence and view glue. It declares no A2A starter: A2A hosting moved out to runtime-a2a, and the
  studio serves none of the surface.
- The A2A surface is its own module — `embabel-smith-runtime-a2a` — a sibling that depends on the
  runtime and runs it in-process, the same shape the A2UI and CLI surfaces carry. Its request handler
  calls `AgentSpecRunService`, and because the edge points down at the engine there is no
  runtime-to-surface edge that could cycle, which is what the deleted `embabel-smith-a2a-starter`
  eventually proved cannot be hidden by `provided` or `optional`. The gate stayed a property rather
  than becoming a classpath accident: `embabel-smith.a2a.enabled` has no `matchIfMissing`, and the
  surface's own launcher is the only configuration that sets it.
- A tool addon depends on **no** product module, so one can be added to or removed from a deployment
  without host code. runtime-a2a declares the coding addon at `provided` scope: the served boot —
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
`make docker-build` the two container images, both documented in
[`docs/architecture/containers.md`](../docs/architecture/containers.md).

The whole design rationale — the module map, the freeze, the gating taxonomy, the model layer, and
where each module keeps its local state under `~/.embabel-smith/` — is
[`docs/architecture/modules.md`](../docs/architecture/modules.md).
