# Studio

`modules/studio` is one web application over the runtime and builder: a Vue 3 SPA and a
Spring Boot REST surface. It holds **no capability of its own** — every controller delegates to a proven
class from the runtime or builder. Module map: [`modules.md`](modules.md); commands:
[`../guides/operate-the-studio.md`](../guides/operate-the-studio.md).

## Two rules the module is built on

**Thin controllers, cores do the work.** One `@RestController` per pane, most 50–105 lines, delegating to
`AgentSpecRunService`, `BuilderService`, the improvement loop, or the store; the store's two heavy
controllers, `StoreController` (324 lines) and `AgentSpecUploadController` (329), are the outliers because spec
zipping and folder materialization live in them. Collaborators arrive as narrow
functional interfaces, so a controller is testable offline with fakes and no live model.

**Pure logic stays out of the views.** The flow-graph rules are pure modules — `compose/model.ts` owns
connection typing and the derived layout, and the workspace's vocabulary (`workspace/model.ts`) carries no
Vue and no fetch; the spec-to-graph mapping (`workspace/graph.ts`) maps in pure functions, with the canvas
refs and the two load wrappers that call the client living beside them; `src/api/client.ts` is the
**single** fetch site, so tests mock once; the DTO mirror in `src/api/types.ts` means a backend field
change is caught by `vue-tsc`. The pyramid is four layers: `vue-tsc --noEmit` as the type gate, Vitest on
pure logic, Vitest + `@vue/test-utils` on components, Spring Boot MockMvc per controller. The split exists
because the POC's single-file vanilla UI was untestable — logic and DOM were fused.

Vue 3 + Quasar, because thirteen panes are mostly dashboard chrome, which Quasar collapses into one-liners and
supplies a sortable table and dark mode for free. Dark mode has one mechanism: `main.ts` boots Quasar with
`config.dark = true`, which sets `$q.dark.isActive` so every component appends its own `--dark`/`q-dark`
class and picks up its compiled dark colors. Adding the `body--dark` class by hand does not do it — the
flag stays false and components keep their light text on a dark page; `index.html`'s body class exists only
to prevent a flash before mount. `src/main/resources/static/` is gitignored and produced
by `npm run build`; the Vite dev server proxies `/api` to the app, which avoids CORS. `dist` is not
committed.

## Frontend layout

Under `modules/studio/frontend/`. `src/App.vue` **is** the workspace shell: a frame fixed to the
window, carrying a header (spec and agent crumbs, a Canvas ↔ Simplified switch, the file cluster —
import, open from the database, save, export — the run-queue count, the shortcut list), an icon rail that
opens one floating panel at a time, a status bar, and the canvas. The studio boots onto neither view:
`components/StartSplash.vue` is the first screen — directions and doors (author a spec, open a stored
spec, continue to the canvas) — and no spec opens by itself at boot.

| Path | Role |
| --- | --- |
| `src/App.vue` | the shell: header, rail, status bar, canvas; binds `R` to the same `start()` the Run buttons call |
| `components/WorkspaceShell.vue` | pass-through (`display: contents`), so pane markup that wrapped its surface in a shell renders unchanged |
| `components/PaneSurface.vue` | floats the pane matching a route over the canvas, inside the same shell |
| `components/StartSplash.vue` | the boot screen: the doors out — author, open a stored spec, continue to the canvas; emits an open's report for the shell to say |
| `components/SimplifiedPanel.vue` | the simplified view; its `metric()` prints nothing for an absent or `NaN` value |
| `components/FileToolbar.vue` | the header's file cluster (import, open, save, export); it renders an action's result, it does not compute one |
| `main.ts` | boots Quasar in dark mode; imports `assets/shell.css` last |
| `router.ts` | all fourteen routes; `meta.canvas` marks `/` and `/process` |
| `composables/useWorkspace.ts` | the reactive half as module-level state plus the node and edge refs |
| `composables/useStudioData.ts` | every backend fetch behind an exported loader, so importing it performs no I/O |
| `composables/useModelCatalog.ts` | the shared model catalog, module-level for the same reason |
| `composables/useSpecFiles.ts` | the header's four file actions as module-level state; an action returns what to say rather than saying it |
| `workspace/model.ts` | the pure vocabulary: kinds, port kinds, glyphs, the model-role, tool-group and trust-tier lists |
| `workspace/graph.ts` | the stored-spec DTO mapped onto nodes and edges |
| `workspace/upload.ts` | the multipart body a picked folder becomes: one part per file, named by its path inside the folder |
| `workspace/docsUpload.ts` | the same body for the document pickers: one part per `.md`/`.markdown`/`.txt` file, named by its path |
| `workspace/keys.ts` | the shared keyboard guard |
| `assets/tokens.css` | design tokens, `@import`ed by `assets/global.css` |
| `assets/shell.css` | shell, canvas and inspector chrome plus the Quasar retunes |
| `src/panes/` | the pane components |
| `components/` | every other component, flat |

State has two owners and no third: `useWorkspace.ts` holds the reactive half, `useStudioData.ts` holds the
fetches, and `src/workspace/` holds what neither owns. Module-level state because both views and every
route read one workspace, the way `useModelCatalog` shares a catalog.

`workspace/graph.ts` classifies a stored spec's types by what the spec does with them: a framework type
(`UserInput`, `BackgroundMessage`, …) that some step reads and no step produces is the run's **entry**
node; one a step outputs — `BackgroundMessage` as a goal's output, the common case — is an ordinary type
node carrying an *embabel framework* origin line. Framework membership alone is not the rule; the
consumed-and-not-produced pair is, and the same rule runs across a multi-agent specification's members.

## Stylesheet order

Three things about the stylesheet are load-bearing rather than stylistic:

- **CSS order cannot be shuffled.** `assets/tokens.css` is `@import`ed by `assets/global.css`, which hoists
  its rules *above* global's own, so anything that must outrank a global retune belongs in
  `assets/shell.css`, which `main.ts` imports last.
- **The root class is `.frame`.** `App.vue`'s root element carries it and the frame rules in
  `assets/shell.css` are prefixed with it — the fixed full-window frame, whose sheet already names its
  regions `shell`/`rail`/`panel`/`surface`. Everything else is de-scoped onto `:root`, because a canvas pane
  adopts the token sheet without the shell.
- **One keyboard guard, shared.** `workspace/keys.ts` decides when a keypress is text rather than a command,
  and every window-level shortcut asks it. A letter typed into a field is never a shortcut.

Two behaviours are deliberate stances rather than defaults:

- **A metric appears only when the API supplies one.** The app prints a figure only when the backend
  response carries it. A `0 tok` / `$0.000` readout claims a measured free run; a blank makes no claim.
- **`R` runs.** `App.vue` binds `R` to the same `start()` the Run buttons call, guarded by
  `workspace/keys.ts`, by the modifier keys a browser already owns, and by a run already in flight. The
  shortcut menu advertises the key, so leaving it inert would be a broken promise.

The canvas view and the simplified view are projections of one graph, so a control moved in either moves
the other.

## Surfaces

`/` is the **process workspace**: describe → generate → edit → dry-run → publish.

| Route | Pane | Backed by |
| --- | --- | --- |
| `/`, `/process` | ProcessWorkspace | `GenerateController`, `SimulateController`, `DiscoverController`, `ExtractController`, `DocsUploadController`, `SkillController` |
| `/run` | RunPane | `RunController`, `SourceController` (the goal list) |
| `/author` | AuthorPane | `BuildController`, `BuildStreamController`, `DocsUploadController`, `SourceController` (the source list) |
| `/compose` | ComposePane | `ComposeController`, `SourceController` |
| `/eval` | EvalPane | `EvalController` |
| `/lifecycle` | LifecyclePane | `SourceController` (spec list) + the sidecar drift it reports |
| `/security` | SecurityPane | `SecurityController` |
| `/trust` | TrustPane | `TrustController` |
| `/traces` | TracesPane | `TraceController` |
| `/improve` | AutoImprovePane | `ImproveController` |
| `/retrieve` | RetrievePane | `RetrieveController`, `SourceController` (the source list) |
| `/remote` | RemotePane | `RemoteController` (the bridge client is the runtime's `RemoteActionBridge`) |
| `/scale` | ScalePane | **none — POC-only stub** |
| (chrome, all panes) | — | `StatusController`, `ModelsController` |

`SourceController` (`/api/sources`, `/api/specs`, `/api/goals`) backs five of the panes above rather than
owning one, which is why it appears in several rows.

**The Author pane's build streams.** `BuildStreamController` answers `POST /api/build/stream` as a
server-sent stream: a `delta` frame per model token, then the `done` frame carrying the same
`BuildResponse` the plain `/api/build` endpoint returns. The pane's Model stream console shows the
output as it is produced and keeps it on screen after the build. The endpoint runs the build on a
virtual thread and opens a thread-scoped sink on the runtime's `TokenDeltaRegistry` — the build's
generation makes direct `Ai` calls with no process of its own, so the process-keyed sinks would hear
nothing. With the runtime's `stream-replies` switch off the registry is absent, the stream carries
only the answer, and the build is unchanged. Reasoning content does not ride the stream: the
platform's streamer forwards the reply text alone.

**The result shows the unit it built.** A built agent-spec build's response carries the unit it stood
behind — `spec` or `multiAgentSpec`, exactly one, the recommended candidate — and the Result section draws
its nodes read-only in the canvas's own node vocabulary: the agent, its steps in order, the goal, or
each member of a multi-agent specification. **Edit on canvas** saves the unit to the spec store under its own name
and opens it there — the same save-then-open door the welcome screen takes; a save or an open the
backend refuses keeps the pane and says why. A skill build stands behind no canvas unit, so neither
the nodes nor the door appear.

**What is deliberately left POC-only.** The scale pane is a thin wrapper around `PocOnlyPane.vue`, which
renders the POC reference and a disabled badge, and there is no scale controller under
`modules/studio`. What it stands for is a benchmark over a large synthetic library, whose
measured P@1 lives in
[`../research/04-poc-run-results.md`](../research/04-poc-run-results.md) §7.1 — a harness result rather than
something a pane can offer a user, and not the retrieval capability it is grouped with, which *is* wired as
`/retrieve`. The type-checked canvas snap likewise survives only in the POC; the product's equivalent is
the Compose pane's editable flow.

## Published skills: built in Author, listed everywhere else

`/api/skills` returns the skills sitting in a directory of published skills — one folder per skill, the
shape `publish` writes ([`spec-sources.md`](../reference/spec-sources.md)).

- `SkillController` constructs the builder's `PublishedSkillHost` over that directory and reports what its
  loader accepted, so a folder Embabel's own reader refuses is absent from the response as well; the
  studio parses no `SKILL.md` itself.
- The directory arrives as `embabel-smith.studio.skills-dir` (`EMBABEL_SMITH_STUDIO_SKILLS_DIR`). No module names a default
  location, so an unconfigured studio answers `[]`.
- The publish panel lists them beside the saved-spec library. Listing is the whole of it: the compose flow
  model's node types stay `step` and `goal`, and no published skill becomes a canvas node. The workspace
  canvas does draw skills — a stored spec's step `references` become skill nodes the reading steps connect
  to — but those come from the spec, not from this directory.
- **The Author pane builds them.** `/api/build` with `target: skill` routes to the builder's
  `SkillBuilderService` — the CLI's `--target skill` — so a skill is authored in the studio through the
  same gate chain, and its report carries the with/without-skill lift instead of an eval score.
- The spec store (`/api/store/specs`) and the skill list are disjoint, and neither rail duplicates the
  other: `builder-skill-from-process` is a spec declared as `manifest.yml` plus `steps/` under the
  builder's `specs/`; `interpreter-escalate` has no repo source at all and exists only in the studio's
  database store; `skill-card-generator` is the shipped published skill and has no spec entry.

## Remote bridges are reported, never started

`/remote` lists the sidecars this installation configured, says whether each answers, shows the actions
each advertises, and returns the output of running one.

- **Sidecars are started by hand; the studio never spawns a process.** A browser-reachable, port-bound
  development tool that launches processes is a remote-code-execution surface, and spawning would make
  Docker a product dependency. An absent sidecar is *reported*, with the URL that was probed, and the pane
  carries no start affordance.
- **A request names a bridge; it never supplies an address.** `POST /api/remote/execute` carries the
  configured *name*, and a name `embabel-smith.studio.remote-bridges` does not define is refused before anything
  is contacted. Without that rule the pane is an open proxy: any client that can reach it could make this
  host send arbitrary requests to arbitrary URLs.
- **The controller holds no HTTP.** `RemoteController` reads configuration, selects a bridge and shapes
  DTOs; the three-endpoint contract, the timeouts and how a reply decides reachability live in the
  runtime's `remote/` package. Studio sources may not import `java.net.http.` —
  [`model-layer.md`](model-layer.md), pinned in this module by `NoDirectModelRequestTest`.
- An unreachable bridge is a *state* inside a `2xx` response, never a failed request. The configured MCP
  endpoint is displayed as configured and **not invoked** — this product is not an MCP client.

## Retrieval

`/retrieve` ranks a source's specs through `RetrieveController`, curated by each spec's recorded lifecycle
state ([`trust-and-lifecycle.md`](trust-and-lifecycle.md)). Two rules decide what it can find, and both are
the builder's:

- The text a spec is matched on is built once by `retrieval/SpecEntries`: the spec's name, its goal
  description, every step description, then its **external** input type names — every step input minus the
  types the spec itself produces — and its goal output type. Name and descriptions carry the meaning; the
  type names carry the plumbing a query rarely states but a planner keys on. A spec with no descriptions
  still yields an entry, so an undocumented spec is rankable rather than invisible.
- `k` is bounded: `dto/RetrieveRequest` defaults it to 10 and caps it at 50, so a blank or non-positive
  request asks for the default and a typo cannot ask for the whole library.

## The window

The frame is fixed and the pane scrolls inside it. `App.vue` owns that frame directly — header, status bar,
stage and footer are its own elements. Quasar pins the header and status bar and pads
`q-page-container` by their heights; `.q-layout { height: 100vh; overflow: hidden }` and
`.q-page-container { height: 100%; overflow-y: auto }` make that container the scroller, so `html` and
`body` stay one viewport tall and no route scrolls the document. Deep links survive the window rule:
`router.ts` marks `/` and `/process` with `meta.canvas`, and any other matched route is a pane that
`components/PaneSurface.vue` floats over the canvas inside the same shell — the header and status bar stay
the shell's, the pane scrolls in its own body, and Escape or close returns to the canvas. On the canvas
routes the surface element is absent from the DOM. Panes are rooted in `<q-page>`, which renders nothing
without a `QLayout`/`QPageContainer` above it, so the surface supplies that pair in `container` mode: layout
inside the box, not coupled to the window. The header sits at y=0 and the status bar at the window
bottom, and the fixed frame measures the full window width — with the scrollbar off the document, the
layout viewport is the full width. The twelve panes that are forms and tables were not re-laid-out: their region is the content
area, and only the owner of the scroll changed.

`make layout-check` drives headless Chrome over CDP across `/`, `/process`, `/compose`, `/retrieve` and
`/traces` and asserts document scroll zero, chrome fixed, canvas inside its region, canvas height
following the window, no per-pane hero band, chrome naming the pane. The boot lands on the welcome
screen and the canvas only exists after the welcome-to-canvas transition, so the run seeds the boot's
reads from `test-fixtures/api` and opens the stored `coding` spec through the welcome screen's door —
the same route into the workspace the E2E journey walks — before measuring the canvas routes. A route
whose shell chrome or canvas cannot be established fails the run rather than reporting a measurement
it did not take. Chrome is not provisioned in CI, so this is a make target rather than a workflow;
with the binary absent or the base unreachable it prints `skipped:` and exits non-zero instead of
reporting a pass it did not run. Its `BASE` must be the Vite dev server, since 8080 serves a stale
prebuilt bundle.

## The workspace surface

Two panes present a flow canvas — the process workspace on `/` and `/process`, and Compose on `/compose` —
and on those two the canvas is the page: a region takes whatever height the window leaves under the header
and the canvas fills it, with no canvas height declared.

- **The app owns the refit, not Vue Flow.** Vue Flow notices that its box changed size and refits nothing,
  so a canvas that grew would show the same zoom in a bigger frame. Both panes subscribe to `resize` and
  issue the same two-frame-deferred `fitView` that maximise needs — deferred because fit-to-view measures
  against the size Vue Flow last measured, one frame behind the swap.
- **Inputs open over the surface, not above it.** The blueprint form and the simulate-and-publish controls
  arrive as panels floating over the canvas region; the canvas keeps its rect, nodes and zoom throughout,
  because a closed panel is hidden with `v-show` rather than unmounted — `v-if` would drop the fields the
  canvas is bound to. A panel starts below the canvas's corner tools rather than over them, so maximise
  stays clickable while a form is open; in the process pane that clearance is 112px, because the card head
  and the body's padding push the tools that far into the region.
- **Pane identity lives in chrome.** The header crumb and the status bar name the active pane, so the
  shared title-and-description band is retired: `PageHeader` renders nothing, retiring fourteen bands in
  one edit and leaving fourteen call sites untouched. On `/`, `/compose` and `/traces` the name reads out
  of the status bar with nothing in the page corroborating it.
- Primitives live in `src/assets/global.css` under *Workspace surface*: `.page--surface` (Quasar gives
  `.q-page` a min-height, and a min-height is not a definite height, so nothing beneath it resolves a
  percentage until the page names one), `.pane--surface`, `.studio-region`, `.studio-surface`,
  `.studio-panel`, `.studio-tabs`, `.studio-strip`. The twelve form-and-table panes use none of them.

## What the surface reads live

Every readout comes from the backend, and the surface says which parts are live. No DTO carries token or
cost counts, so those readouts stay blank rather than becoming estimates; a loader that fails records the
reason once, in one shared value, so the UI shows an empty state rather than a stale fixture.

| Endpoint | Feeds | On an unconfigured dev box |
| --- | --- | --- |
| `GET /api/store/specs` | the spec picker, and via `/api/store/specs/{name}` the graph the canvas draws | real |
| `GET /api/store/specs` | the stored-specs selectors — agent specs and multi-agent specifications in one list, each row carrying its goal name, step count, agent count and skill count, derived from the stored content | real |
| `POST /api/simulate` | runs of the spec on screen — step statuses, durations, output excerpts | real |
| `POST /api/run` | a goal over a configured `folder:`/`git:` source | real when a source is configured |
| `GET /api/sources` | the source URI `/api/run` needs | empty until one is configured |
| `GET /api/skills` | published skills beside the specs | empty unless `EMBABEL_SMITH_STUDIO_SKILLS_DIR` is set |
| `POST /api/trust` | checks one named tier; it enumerates none | the canvas keeps its own tier list |

Running requires either a stored spec or a configured source with an exported goal. With neither, the run
reports that there is nothing to run. Durations are the backend's own — step durations from
`/api/simulate`, wall-clock otherwise — and no surface fabricates a token count, a cost, or a duration.

## The store validates at its doors

A spec enters the studio by import and leaves by load, and both doors run the spec-format module's own
validators through `store/SpecValidation` — `AgentSpecValidator` over a single spec, `MultiAgentSpecValidator`
plus each member's own findings over a multi-agent specification. The same deterministic rules that gate the builder's
write apply at the store's edges; the studio's own rule is `generate/FlowValidator`'s goal-output check,
which gates save and every imported agent before that validation.

- **Load warns, it does not refuse.** `GET /api/store/specs/{name}` and the multi-agent specification route answer with
  the spec plus a `warnings` list of every finding — a dangling type reference, an unknown key, a
  disconnected member. The canvas draws the spec either way, because a finding is a reason to look, not
  a block on editing; the shell turns the list into a notification when the spec opens.
- **Import refuses.** Both import routes — the path route and the multipart upload — run the same
  validation before storing and refuse a spec that does not validate clean, every finding named. An
  invalid spec never becomes a stored row, and in a folder upload one invalid agent fails its own entry
  and never aborts the rest of the folder.
- **Save keeps the narrower rule.** `POST /api/store/specs` still refuses only an unreachable goal
  output — `generate/FlowValidator`, the rule the Compose canvas enforces while you draw.

## The process workspace

- **Ingestion is the builder's.** Loading documents, assembling the corpus and extracting a description
  live in `modules/builder/builder-common`'s `blueprint/` package ([`builder.md`](builder.md)).
  `DiscoverController`, `ExtractController` and `GenerateController` delegate to those three stages and
  keep the stepwise interaction the UI depends on: each endpoint calls the one stage it is named for and
  never runs the next. `generate/FlowValidator` stayed here because it is static, makes no model call and
  mirrors the Compose editor's client-side rule — UI validation, not build core.
- **Uploads land as server-side docs dirs.** `DocsUploadController` (`/api/docs/upload`) materialises the
  picked files under a temp directory and answers with that path, so discover, extract, generate and build
  read an upload by path exactly as they read a server path; non-document parts are set aside and named
  in the response. The directory outlives the request — every later stage reads it — and is removed when
  the studio shuts down.
- **One spec, not "skills + tools."** The no-code format has no LLM-tool concept, and *tool* already means
  a trust-tier group ([`trust-and-lifecycle.md`](trust-and-lifecycle.md)). A second artifact type would be
  a generative process with no consumer.
- **The model proposes the step split.** The user's job is to describe, not decompose. Steps are wired by
  typed data: a step's output type is a later step's input, the first steps take `UserInput`, and the
  goal's output must be produced by some step.
- **Prompt-variable canonicalisation is a generator duty, not a validator relaxation.** Models habitually
  emit `{{technical_report}}`; the runtime contract binds the decapitalized input-type name
  (`{{technicalReport}}`), so such a spec fails `PROMPT_UNDECLARED_INPUT`, is silently excluded by the
  folder source, and surfaces as "contains no agent specs". The generator rewrites each variable to the
  canonical form case- and underscore-insensitively and **leaves unrecognised variables untouched**, so a
  genuine error still fails.
- **Simulate is a throwaway run.** The spec is written to a fresh named subdirectory of a temp dir (the
  folder source scans immediate subdirectories), run on an isolated platform, then cleaned.
  `RuntimeCore.ingest` is isolated per call, so a dry-run cannot affect a real source. The in-memory
  model carries no skills, so the skill files the studio stored for the spec are restored under the
  rewritten copy — without them a step's `references` declare skills the copy does not carry, and the
  source refuses the spec.
- **The flow layout is derived, never stored** — a pure function of the spec: a node's column is one past
  the maximum of its producers, the goal is rightmost, edges come from type-name wiring. Edits re-derive
  it, so nothing stale persists.

## Degradation without a model

With no `OPENAI_CUSTOM_*` set, the application boots and every disk-backed pane works. Model-backed actions
return a structured `MODEL_NOT_CONFIGURED` that the UI renders as a banner, not a 500; the message names
the provider the environment resolved to and the variables still outstanding.

- `/api/status` (`StatusController`) says whether an endpoint resolved and which model a request naming
  none would use. `/api/models` (`ModelsController`) feeds the **model picker** every model-launching pane
  offers: for an OpenAI-compatible endpoint that is the declared `OPENAI_CUSTOM_MODELS` list, because a
  gateway that does not serve the bundled catalog would otherwise offer names it cannot honour; for a
  catalog provider (OpenAI, Anthropic) it is the LLMs Embabel registered. The picker is clearable, its
  placeholder reads *Platform default*, and a cleared selection sends no `model` field at all.
- **A request that names a model runs everything it does on that model** — generation, the eval run, and
  any refinement. Every model-launching request DTO carries an optional `model`, pinned as `llm.model`
  onto the step specs staged for that request rather than onto the spec: the spec on disk keeps exactly
  what it had, and a step that already named an `llm` keeps its other settings with only the model
  replaced.

## Loop settings

The `embabel-smith.studio.loop.*` properties below, together with the source they publish to, are bound in
`StudioConfiguration` and decide what the Auto-improve pane may do on its own; what they govern is in
[`self-improvement-loop.md`](self-improvement-loop.md).

- `embabel-smith.studio.loop.auto-publish` (default `false`) — whether an iteration publishes the candidates it
  gates instead of holding them for approval. Toggleable at runtime from the pane.
- `embabel-smith.studio.loop.push` (default `false`) — whether a published candidate is pushed to the improve
  source's git remote. Deliberately **not** toggleable at runtime: pushing is a shared-state action
  needing credentials and intent ([`modules.md`](modules.md)). A `git:` improve source with
  pushing off is refused rather than committed into a clone the publisher deletes, and the candidate stays
  pending.
- `embabel-smith.studio.loop.interval` — the scheduler's period; its value and the schedule's default state are in
  [`self-improvement-loop.md`](self-improvement-loop.md) §Scheduling.
- `embabel-smith.studio.improve-source` (default empty) — the source the loop watches and, when it names one,
  where an approved candidate is written: a `folder:` or `git:` destination, falling back to the first
  configured `embabel-smith.source` entry. Empty with no source configured, the loop **refuses to
  publish** and names this setting rather than defaulting to the system temporary directory — a folder
  there is overwritten by the next iteration and may be discarded by the operating system. The candidate
  stays pending.
- What it does not decide is what the loop *reads*: with nothing set, `StudioConfiguration.improveSource`
  falls back to `BuilderAgentSpecSurface.specSource()` — the builder's spec sources in the checkout — so an
  unconfigured studio runs its loop over the specs that actually ship, and a studio started with no
  checkout fails at that bean rather than booting inert. An explicit value still wins for both readings.

## Storage

Durable storage arrived after the file-backed v1, and its shape follows from one requirement: **the
endpoint must be rebindable at runtime**.

- **A programmatic `StorageContext`, with zero Spring-managed JPA beans.** Datasource, JPA and Spring Data
  auto-configurations are *excluded*, so the app boots with no datasource at all — which also solves the
  "nothing configured yet" startup. Plain JDBC (cheaper) and restart-to-apply were the alternatives
  weighed; the first loses the capability, the second the requirement.
- **Rebind order:** build the pool → run a test query to verify connectivity → build the entity-manager
  factory → atomic swap → destroy the previous. Verification happens *before* the factory exists, so a bad
  endpoint closes the half-built pool and throws, and the caller keeps its previous binding.
  `ProcessStore`'s public API never changed, so no controller ever sees a binding.
- **Settings live in a local document, not the database** — `~/.embabel-smith/studio/storage.json`, mode `0600`;
  the settings configure the database. Startup resolution order is document → `embabel-smith.studio.storage.url`
  property → unbound.
- **A spec is stored as one serialized JSON blob, not one row per step** — reconstructing a deployable
  directory from normalized rows duplicates structure the YAML already carries.
- **Traces are pluggable through the runtime's `TraceStore` SPI** — JSONL by default, the same database,
  or a separate one. The record shape is unchanged.
- **Tests need no Postgres.** An in-memory H2 is selected by a test-profile property so the full-context
  tests boot without Docker. Only column types both engines share are used: short `VARCHAR` for name and
  goal, an `INTEGER` step count, `TIMESTAMP` for the save time, `LONGVARCHAR` for the spec body — chosen
  *over* `@Lob`, because a CLOB does not map cleanly across the two. `ddl-auto=update`; the H2 suite is the
  drift detector.
- **Two accepted risks, documented rather than fixed, because this is a local development tool:** the
  settings document holds the database password in plaintext, and a request mid-transaction on the old
  binding can fail during a rebind, since the old factory is destroyed after the swap. Both surface as
  clear errors.
- The development compose file is `docker/docker-compose-infra.yml` at the repository root, not in the
  studio module as the original spec said. The code is authoritative; the difference is accepted.

## Predecessor: POC 22's unified UI

`poc/poc-22-unified-ui` proved that every proven capability could sit behind one browser surface with ten
panes over a thin REST layer, and established the patterns the studio kept verbatim — thin controllers,
the offline / endpoint-gated split, graceful "endpoint not configured" states, the single API client. Only
the delegates changed.

## Evidence

- Controller shape, delegation, per-pane endpoints — Spring Boot MockMvc per controller. Frontend —
  `vue-tsc --noEmit`, Vitest on pure logic, Vitest + `@vue/test-utils` on components.
- Validation at the store's doors and the canvas's entry rule — load warnings (`StoreControllerTest`,
  `MultiAgentSpecControllerTest`), import refusals (`StoreControllerTest`, `AgentSpecUploadControllerTest`), the
  consumed-and-not-produced entry rule (`proto.graph.component.test.ts`, `graph.multi-agent-spec.test.ts`),
  the warnings surfaced on open (`shell.file.toolbar.component.test.ts`).
- Frame invariants at 1440×900 — document scroll 0 on every route (previously 1287px on `/`, 257px on
  `/compose`), header pinned at the top, status bar pinned to the window bottom, chrome naming the
  pane — `make layout-check`, which measures the canvas routes with a stored spec opened through the
  welcome door over fixture-seeded boot reads; **not run in CI**, Chrome is not provisioned there.
- Canvas geometry is measured in the state that produces it — the spec-open canvas view, not the
  welcome screen's hidden shell canvas: the canvas fills its region, a 200px smaller window removes
  the same height from it (`canvasTracksWindow`), and no canvas corner is covered. Neither pane
  declares a canvas height; the 560px and 460px they once carried are absent from both. Resize refit,
  live-verified with a real flow from the store: 1108×691 at zoom 1.71 became 1588×991 at zoom 2.0
  for 1440×900 → 1920×1200.
- No studio production source imports `java.net.http.` — `NoDirectModelRequestTest`.
- Published-skill listing is the builder loader's answer, not a studio parse — `SkillController` over
  `PublishedSkillHost`. **An unconfigured `skills-dir` answering `[]` is the ordinary state, not a tested
  failure.**
- Rebind path — bind `mem:one`, write, rebind `mem:two`, assert the new one serves, the old database is
  untouched, the old pool reports closed; H2, no Docker.
- Plaintext settings password and mid-transaction rebind failure — **accepted, unpinned risks**.
