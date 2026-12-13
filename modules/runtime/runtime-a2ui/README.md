# runtime-a2ui

The product's browser surface: one page that renders a run of any installed pack. The module
depends on the runtime's `runtime-common` module and runs the engine in-process, so the runtime
stays surfaceless and every browser-facing endpoint lives here. The page and its requests share
the module's one address, so no cross-origin grant and no second service are needed; the rendering
is composed by a deterministic emitter from the run's trace record and the pack's presentation
declaration, and presented by the unmodified official `@a2ui/lit` renderer — no interface code is
written for any pack, and a pack that joins the source renders with no change to the surface.

```bash
./mvnw -q install -DskipTests -pl modules/runtime/runtime-a2ui -am
EMBABEL_SMITH_A2UI_SOURCE=folder:$PWD/agent-specs \
  ./mvnw -q -pl modules/runtime/runtime-a2ui spring-boot:run
```

The install line is what makes the module's dependencies resolvable to a single-module
`spring-boot:run` (which cannot be given `-am`); the second line points the surface at this
checkout's packs — the default source resolves against the forked JVM's working directory, which
under `spring-boot:run` is the module's own. The boot binds `SERVER_PORT` — 18029 by default — and
reads the source and the trust tier from the environment, nothing baked. The same launcher builds
as a native image (`embabel-smith-runtime-a2ui`, the `native` profile) and runs as the
`docker/docker-compose.yml` `a2ui` service (`docker/Dockerfile` target `a2ui`, host port 18029 by
default, health-checked against `/api/status`).

**Read this before starting it.** It is a local development surface: no authentication, no TLS.
Anyone who can reach the port can start a real GOAP run and pay for its model calls. Exposure
stays a deployment decision; the module does not widen it on its own.

## The endpoints

| Path | Method | What answers it |
| --- | --- | --- |
| `/index.html` | GET | the page — goal choice, run rendering, action dispatch |
| `/api/goals` | GET | the goals this deployment would accept — retired packs excluded, the tier gate applied; offered after the first successful read, then cached |
| `/api/run?goal=…&input=…` | GET | runs the goal and returns its wire messages — the full goal output, not the trace's excerpt |
| `/api/action` | POST | starts a new run from a dispatched action — never a resume of the run that produced the surface |
| `/api/status` | GET | readiness without raising — `UP`, the source URI, whether the source reads; what the container's healthcheck probes |

`ServesNothingBeyondTheSurfaceIT` pins this set: the module's own code registers exactly these
handlers and nothing beyond them, and no cross-origin source is configured anywhere.
`SurfaceIsServedSameOriginIT` proves the page and the run endpoint answer on the one context, and
that a preflight from a foreign origin is granted nothing.

## How a run reaches the page

The page boots by asking `/api/goals`. A source that exports one goal runs it at once; a source
that exports several offers one button per goal, because a goal-less run is refused there — the
run service names the multiple exports and asks for one. The chosen run goes to `/api/run`, and
the controller drives the same gated `AgentSpecRunService` every surface uses, so the tier gate,
the lifecycle exclusion and the trace bind a browser run as they bind any run. The run's trace
record, the goal's output and the pack's presentation declaration go to the emitter, whose wire
messages the renderer mounts as a surface.

A surface's dispatched action posts back to `/api/action` with the action's message, its resolved
context and the goal the surface belongs to; the run that answers replaces the surface, and that
surface dispatches in turn. The request's `metadata` keys — `goal` and `planner` — mirror the A2A
surface's, so one request shape drives either surface.

## The emitter

`A2uiEmitter` is a pure function of the run's trace record, the pack's presentation declaration and
the goal output — no model call of its own, so rendering costs nothing beyond the run it renders,
and one run rendered twice presents the same messages. It renders through Jinja flow templates
(`src/main/resources/a2ui/flows/`): the five flows the surface owns — `detail`, `list`, `compare`,
`form`, `timeline` — with `detail` as the default for a pack that declares nothing. A flow the
format owns but the surface does not render is refused, and every component the output names is
asserted against the approved Basic Catalog set before the messages leave the module.

A run that produced nothing renders as a refusal carrying its reason — a tier or lifecycle block
states it was blocked and why, a mid-run failure shows which steps ran, which one failed and the
failure reason, a run that found no goal states that outcome — never as an empty or successful
result. The renderings are the golden fixtures under `src/test/resources/golden/`, which the
headless frontend tests (vitest, run by the build's `test` phase) render against.

The declaration the surface renders and the flows it owns:
[`docs/concepts/presentation-declaration.md`](../../../docs/concepts/presentation-declaration.md).

## The renderer bundle

The served page needs no hand-run npm and no network at runtime: `frontend-maven-plugin` binds the
frontend leg's `npm install` and `npm run build` to `generate-resources` and `npm test` to the
`test` phase, and the build is gated — `scripts/frontend-gate.mjs` runs npm only when the tree's
inputs changed since the last successful build. esbuild bundles `frontend/src/renderer-entry.js`
into `static/renderer-bundle.js`, which exposes `window.renderA2ui` to the page. The renderers are
the pinned official packages — `@a2ui/lit` and `@a2ui/web_core` at 0.17.0, unmodified — with
`@a2ui/markdown-it` supplying the markdown renderer the catalog leaves to the host.

## Configuration

| Variable | Property | Purpose |
| --- | --- | --- |
| `EMBABEL_SMITH_A2UI_SOURCE` | `embabel-smith.a2ui.source` | the spec source every run executes against — `folder:<path>` or `git:<url>[@ref]`. Defaults to `folder:./agent-specs`, resolved against the working directory — point it at a folder whose immediate subdirectories are the packs, as the command above does |
| `EMBABEL_SMITH_A2UI_TRUST_TIER` | `embabel-smith.a2ui.trust-tier` | `STANDARD` or `HIGH`, case-insensitive; defaults to `HIGH`, because the gate is source-wide — sibling packs in the same folder (arithmetic's `math`, shell-runner's `shell`) block the whole run under `STANDARD`, even when the pack the surface runs declares no tool groups |
| `SERVER_PORT` | `server.port` | the port the surface binds; defaults to `18029` — a known-free port, distinct from the A2A surface's 18090 |
| `OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`, `OPENAI_CUSTOM_MODELS`, `ANTHROPIC_API_KEY`, `EMBABEL_MODELS_DEFAULT_LLM` | the platform's model providers | the endpoint, its key and the model list. `application.yml` feeds an unconfigured provider an inert but well-formed sentinel (`sk-embabel-smith-no-endpoint`, model `embabel-smith-a2ui-no-endpoint`, `http://127.0.0.1:9/v1`), so the host always boots — a real run needs a live endpoint |

The `local` profile is the default, so a plain dev run picks up the gitignored
`application-local.yaml` beside `application.yml`; a packaged run sets its own profile, so that
file and the container it starts never apply there.

## Traces

`A2uiRunConfiguration` produces the run service with a module-local trace store: runs append to
`target/a2ui-traces/runs.jsonl` under the process's working directory — not the shared
`~/.embabel-smith/traces/runs.jsonl` the terminal surfaces write and the studio reads. A surface
run is evidence for this module, not a record of the machine's runs.

## What the surface deliberately is not

It is not the studio: the studio's `/api` surface belongs to the studio, and this module registers
nothing beyond the table above and the static page. It renders no presentation of its own
choosing — the pack's declaration decides the flow, and a pack that declares nothing renders
through the default. It carries no streaming and resumes no finished run: a run is one request
that returns when the messages are in hand. And it adds no engine of its own — the runtime stays
surfaceless, and this module is the engine's in-process host.

The runtime-facing version of the same surface:
[`docs/architecture/runtime.md`](../../../docs/architecture/runtime.md) §A2UI surface. The full
page is `.wiki/features/a2ui-surface.md`; the engine, its gates and the trace schema live in
[`runtime-common`](../runtime-common/README.md).
