# runtime-a2ui

The product's browser surface: one page that renders a run of any installed pack. The module
depends on the runtime's `runtime-common` module and runs the engine in-process, so the runtime
stays surfaceless and every browser-facing endpoint lives here. The page and its requests share
the module's one address, so no cross-origin grant and no second service are needed; the rendering
is composed by a deterministic emitter from the run's trace record and the pack's presentation
declaration, and presented by the unmodified official `@a2ui/lit` renderer — no interface code is
written for any pack, and a pack that joins the source renders with no change to the surface.

```bash
./mvnw -q install -DskipTests -DskipITs -pl modules/runtime/runtime-a2ui -am
EMBABEL_SMITH_SOURCE=folder:$PWD/agent-specs \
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
| `/a2a` | POST | the run traffic: JSON-RPC 2.0 — `message/send` and `message/stream` (SSE) run a goal, `tasks/get` and `tasks/cancel` read back a recorded run. One run per request; the goal names itself in the request's `params.metadata` under `goal` |
| `/a2a/.well-known/agent.json` | GET | the agent card — one skill per goal this deployment would accept, retired packs excluded and the tier gate applied, and the A2UI extension advertised. The goals the page offers travel here; `/a2a/.well-known/agent-card.json` serves the same card |
| `/api/layout` | GET | the layout the shell renders — the layout spec name, the resolved layout document, and the greeting the landing shows |
| `/api/status` | GET | readiness without raising — `UP`, the source URI, whether the source reads; what the container's healthcheck probes |

`ServesNothingBeyondTheSurfaceIT` pins this set: the module's own code registers the page's chrome
and nothing beyond it, the A2A leg's paths ride alongside them, and no cross-origin source is
configured anywhere. `SurfaceIsServedSameOriginIT` proves the page and the A2A endpoint answer on
the one context, and that a preflight from a foreign origin is granted nothing.

## How a run reaches the page

The page boots by reading the agent card's skill list — the goals this deployment would accept. A
source that exports one goal runs it at once; a source that exports several offers one button per
goal, because a goal-less run is refused there — the run service names the multiple exports and
asks for one. The chosen run crosses the module's A2A leg as a JSON-RPC `message/send` or
`message/stream` whose request metadata names the goal and the input, and the handler drives the
same gated `AgentSpecRunService` every surface uses, so the tier gate, the lifecycle exclusion and
the trace bind a browser run as they bind any run. The run's trace record, the goal's output and
the pack's presentation declaration go to the emitter, whose wire messages ride the task's
artifact as an A2A DataPart under the extension's MIME type, and the renderer mounts them as a
surface.

A message that offers no renderer capabilities for the extension's version gets no A2UI payload —
the run answers as plain text, per the extension's scoping rule. The renderer's capabilities ride
on the message's own metadata, `a2uiRendererCapabilities`, so a plain A2A client and the surface's
renderer differ only in what they offer.

A surface's dispatched action arrives as an A2UI DataPart on the message, carrying the action's
message and its resolved context; the handler folds the context into the new run's input beside
the message's text, and the run that answers replaces the surface, and that surface dispatches in
turn. It is a new run, never a resume of the run that produced the surface — the action's run
carries its own task id.

## The emitter

`A2uiEmitter` is a pure function of the run's trace record, the pack's presentation declaration and
the goal output — no model call of its own, so rendering costs nothing beyond the run it renders,
and one run rendered twice presents the same messages. It lives in the shared `a2ui-render` module
(`modules/a2ui/a2ui-render`), with the Jinja flow templates it renders through
(`src/main/resources/a2ui/flows/` there): the five flows — `detail`, `list`, `compare`, `form`,
`timeline` — with `detail` as the default for a pack that declares nothing. A flow the format owns
but the contract does not render is refused, and every component the output names is asserted
against the approved Basic Catalog set before the messages leave the module.

A run that produced nothing renders as a refusal carrying its reason — a tier or lifecycle block
states it was blocked and why, a mid-run failure shows which steps ran, which one failed and the
failure reason, a run that found no goal states that outcome — never as an empty or successful
result. The renderings are the golden fixtures under
`modules/a2ui/a2ui-render/src/test/resources/golden/`, which this module's headless frontend tests
(vitest, run by the build's `test` phase) read across the tree and render against.

The declaration the surface renders and the flows it owns:
[`docs/concepts/presentation-declaration.md`](../../../docs/concepts/presentation-declaration.md).

## The renderer bundle

The served page needs no hand-run npm and no network at runtime: `frontend-maven-plugin` binds the
frontend leg's `npm install` and `npm run build` to `generate-resources` and `npm test` to the
`test` phase, and the build is gated — `scripts/frontend-gate.mjs` runs npm only when the tree's
inputs changed since the last successful build. Vite bundles the app into `static/` — the page
and its hashed assets. The renderers are the pinned official packages — `@a2ui/lit` and
`@a2ui/web_core`, unmodified — with `@a2ui/markdown-it` supplying the markdown renderer the
catalog leaves to the host.

## Customizing the layout and the style

The shell's shape is data; its look is source. The two knobs sit at different depths.

**The layout** — `EMBABEL_SMITH_LAYOUT` (property `embabel-smith.layout`, `chat` by default) names
what `/api/layout` serves: the built-in chat document, or a document of your own through a `file:`
or `classpath:` URI. The document is the emitter's own wire shape — a JSON array of a2ui
operations (`createSurface`, `updateComponents`, `updateDataModel`); the built-in at
`modules/a2ui/a2ui-render/src/main/resources/a2ui/layouts/chat.json` is the template to copy. Every component it names must
be in the approved catalog the emitter asserts against, so a document naming a component outside
it is refused. A document that will not load or will not validate never blanks the page: the
surface logs a warning and serves the built-in chat instead — and the first successful read is
cached for the life of the process, so editing a served document takes a restart. The shell binds
behavior to reserved role ids and reads the rest out of the document: the landing's `starters`
prompts, the composer's `draft` placeholder and the `sendLabel` label. The landing's heading is
not in the document at all — `/api/layout` serves a `greeting` picked at random per request from
the `embabel-smith.greetings` list in `application.yml`, falling back to three built-in sentences
when the list is unset or empty.

**The style** — compiled into the bundle, with no runtime override. The page chrome lives in
`frontend/src/App.vue` (the body grounds and the `--a2ui-font-family-title` variable the
catalog's titles draw from); the workbench — landing, bubbles, composer, writes pane — in
`frontend/src/layouts/ShellLayout.vue`'s scoped styles; and the surface's own widgets in
`frontend/src/catalog.js`, whose markup classes the renderer's own stylesheet supplies. Changing
the look means editing those sources: the next Maven build rebuilds the bundle, because the
frontend gate hashes the frontend's inputs — an edit is enough, no hand-run npm. The headless
vitest suite under `frontend/test/` pins the shell's rendering contracts across a change.

Neither knob styles a pack's answer: that is the pack's presentation declaration (`a2ui.yml`) —
see [The emitter](#the-emitter) above and
[`docs/concepts/presentation-declaration.md`](../../../docs/concepts/presentation-declaration.md).

## Configuration

| Variable | Property | Purpose |
| --- | --- | --- |
| `EMBABEL_SMITH_SOURCE` | `embabel-smith.source` | the spec source every run executes against — `folder:<path>` or `git:<url>[#ref]`. Defaults to `folder:./agent-specs`, resolved against the working directory — point it at a folder whose immediate subdirectories are the packs, as the command above does |
| `EMBABEL_SMITH_TRUST_TIER` | `embabel-smith.trust-tier` | `STANDARD` or `HIGH`, case-insensitive; defaults to `HIGH`, because the gate is source-wide — sibling packs in the same folder (arithmetic's `math`, shell-runner's `shell`) block the whole run under `STANDARD`, even when the pack the surface runs declares no tool groups |
| `EMBABEL_SMITH_LAYOUT` | `embabel-smith.layout` | the layout `/api/layout` serves — `chat` by default, or a `file:`/`classpath:` URI naming a layout document; a document that will not load or validate falls back to the built-in. The landing's greeting list is `embabel-smith.greetings` in `application.yml` (a list, so no environment variable) |
| `EMBABEL_SMITH_STREAM_REPLIES` | `embabel-smith.stream-replies` | whether the shell types the reply as the model produces it — on by default; the run's model tokens stream to the surface as draft text while it runs, and the run's answer replaces the draft when it lands |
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
through the default. It resumes no finished run: a submission starts a new one, never a resume of
the run that produced the surface. And it adds no engine of its own — the runtime stays
surfaceless, and this module is the engine's in-process host.

The runtime-facing version of the same surface:
[`docs/architecture/runtime.md`](../../../docs/architecture/runtime.md) §A2UI surface. The full
page is `.wiki/features/a2ui-surface.md`; the engine, its gates and the trace schema live in
[`runtime-common`](../runtime-common/README.md).
