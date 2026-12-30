---
title: "The embabel-smith studio web product: REST surface and UI"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/run/RunController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/improve/ImproveController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/improve/ImproveTextController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/improve/ImproveTextService.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/improve/ImproveTextRequest.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/improve/ImproveTextResponse.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/improve/LoopService.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/improve/LoopScheduler.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/config/StudioConfiguration.java"
  - "modules/studio/src/test/java/org/iromu/embabel/smith/studio/StudioArchitectureTest.java"
  - "modules/studio/frontend/src/api/client.ts"
  - "modules/studio/frontend/src/panes/AutoImprovePane.vue"
  - "modules/studio/frontend/src/panes/RetrievePane.vue"
  - "modules/studio/frontend/src/components/SplashScreen.vue"
  - "modules/studio/frontend/src/components/WelcomeScreen.vue"
  - "modules/studio/frontend/src/components/ImproveDialog.vue"
  - "modules/studio/frontend/src/components/SkillFileEditor.vue"
  - "modules/studio/frontend/src/components/FlowInspector.vue"
  - "modules/studio/frontend/src/components/FileToolbar.vue"
  - "modules/studio/frontend/src/composables/useSpecFiles.ts"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/settings/StorageSettingsController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/build/BuildController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/build/BuildStreamController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/build/BuildResponse.java"
  - "modules/studio/frontend/src/__tests__/author.build.component.test.ts"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/docs/DocsUploadController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/status/StatusController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/config/SpaWebConfig.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/retrieve/RetrieveController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/remote/RemoteController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/skill/SkillController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/retrieve/RetrieveResponse.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/store/StoredSpecInfo.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/store/ProcessStore.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/PromptTemplates.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/retrieval/SpecScorer.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/retrieval/LexicalScorer.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/retrieval/SpecRanker.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/retrieval/RetrievalCuration.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/retrieval/SpecEntries.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/retrieval/SpecEntry.java"
  - "modules/studio/src/main/resources/prompts/improve_prompt_system.jinja"
  - "modules/studio/src/main/resources/prompts/improve_prompt_user.jinja"
  - "modules/studio/src/main/resources/prompts/improve_script_system.jinja"
  - "modules/studio/src/main/resources/prompts/improve_script_user.jinja"
  - "modules/studio/src/main/resources/prompts/improve_skill_system.jinja"
  - "modules/studio/src/main/resources/prompts/improve_skill_user.jinja"
  - "modules/studio/frontend/src/panes/ScalePane.vue"
  - "modules/studio/frontend/src/router.ts"
  - "modules/studio/frontend/vite.config.ts"
  - "modules/studio/frontend/src/composables/useStudioData.ts"
  - "modules/studio/pom.xml"
  - "modules/studio/README.md"
updated_at: "2026-12-25"
---

# The embabel-smith studio web product

Change 06 turns the studio's self-improvement loop ([[embabel-smith-studio]]) into a web app: a Spring Boot
application that hosts the production cores — run a goal ([[embabel-smith-runtime]]), build a specification
([[embabel-smith-builder]]), and operate the loop — behind a JSON REST surface, with a Vue 3 + Quasar front
end. It is the production counterpart of POC 22's unified builder UI, re-pointed at the production
cores instead of POC launchers. The module depends on `modules/runtime/runtime-common` for the engine, but
hosts no served surface of its own: A2A hosting moved out when the runtime became the engine alone —
the studio never named `embabel-agent-starter-a2a` itself; the classes had reached it through the
runtime's declaration, which moved out too — so they are not on the studio's classpath at all and
`embabel-smith.a2a.enabled` on a studio boot opens nothing
([[a2a-endpoint]]). What the studio serves is its own `/api` surface and UI; the platform's
introspection routes (`/api/v1/*`) are not answered here either — they arrived transitively via
`embabel-agent-starter-webmvc`, which the runtime used to name and which now lives in
`modules/runtime/runtime-a2a`.

## Thin controllers, cores do the work

Each REST controller is a thin `@RestController` that delegates to a production core
(`AgentSpecRunService`, `BuilderService`, `ImprovementLoop`). Model-backed collaborators are injected
as narrow functional seams (`GenerateFn`, `SimulateFn`, …) so the controllers are offline-testable
without a live model. Beyond the run / build / sources / specifications / traces / candidates / loop endpoints,
the authoring surface added `/api/discover`, `/api/generate`, `/api/simulate`, `/api/extract`,
`/api/compose`, `/api/store/*`, `/api/docs/upload`, `/api/goals`, `/api/status` and `/api/skills`, and
the Improve surface added `/api/improve/text` — see [[studio-process-workspace]] and
[[studio-compose-editor]].

`GET /api/skills` (`skill/SkillController.java`) is the newest of those and the smallest: it lists the
published skills shown in the workspace's publish panel by delegating to the builder's
`PublishedSkillHost`, which reads a directory named by `embabel-smith.studio.skills-dir`
(`EMBABEL_SMITH_STUDIO_SKILLS_DIR`) and defaults to nothing configured, so the list answers empty rather than
failing. It **lists** skills; nothing in the studio loads one into a flow, and this is separate from
the skill *build target* below, which the Author pane's target switch now chooses.

`StudioConfiguration` wires the `BuilderService` with the multi-agent specification generator
(`SingleShotMultiAgentSpecGenerator`) too, so a studio build
runs the full [[two-candidate-build]]. `BuildController` no longer pins the target: it reads `target`
from the request, an empty one defaulting to `AGENT_SPEC` (`BuildController.java:67-68`), an unknown
one refused (`:70-71`), and `skill` routed to the skill builder through its own seam (`:88-89`,
`StudioConfiguration.java:206`). The Author pane's target switch — an agent spec or a skill — is how
the UI chooses ([[skill-output-target]]). Its input is a description or a docs path, never both, and a
docs corpus resolves through the builder's `BlueprintLoader`; with `extract` set the discovery prompt
reconstructs the process first, as the CLI's `--extract` does (`:108`). The output source is optional:
a blank one passes a null `PublishTarget` (`:74-75`) and both builder services skip the publish step,
so a studio build can end built and gated but published nowhere — the Author pane's source select is
gone, and Build enables with just a description or docs path.

The pane's selects emit the **value**, not the option object (98b85faa): a `q-select` over
`{ label, value }` options without `emit-value` emits the whole option, so the target picker posted
`"target": {"label": "Skill + scripts", ...}` where `BuildRequest.target` is a String and the build died
a deserialization 400 before it started; the same wiring defect sat in the process workspace's
source-kind and technique selects, and a guard test (`frontend/src/__tests__/author.build.component.test.ts`)
pins the pickers to emitting the kind the backend reads. The build itself streams (e215c376):
`build/BuildStreamController` runs the same build on its own thread as an SSE stream — the model's tokens
as they are produced, riding the boot's reply-streaming switch, one frame per stage motion beside them,
the answer as the last event, a 30-minute ceiling for slow endpoints — and a built agent-spec answer
carries **both candidates** (`spec` and `multiAgentSpec`, each null when only one was made) with
`recommended` naming the pick, so the pane offers the choice rather than only the recommendation. A
built skill answer carries the specification itself: `BuiltSkill` maps the SKILL.md and every script, and the pane
lists them with SKILL.md leading ([[skill-output-target]]).

The module owns **no model caller of its own**. Beans built from the builder's seams do all the model
work: `specPromptCaller(Ai)` for the workspace's Extract step (12 000-token budget, temperature 0.2 —
the budget the studio's own caller used to carry), `promptRewriter(Ai)` for the Eval pane's
refinement and the self-improvement loop, and the builder's generators — which call the same `Ai` —
for Generate ([[studio-process-workspace]]). The studio's raw chat-completions caller is deleted, and
a source-level test fails the build if anything under `src/main/java` reintroduces a direct endpoint
call ([[model-calls-go-through-ai]]).

## Improve: revising a prompt, skill document or script

`POST /api/improve/text` (`improve/ImproveTextController.java`) revises one text on demand. The
request carries the text, a **kind** — `prompt`, `skill` or `script` (`ImproveTextService.KINDS`) —
and an optional model. A refusal comes back as a 200 carrying an `error`, matching the studio's other
model endpoints, and with no endpoint configured the structured `MODEL_NOT_CONFIGURED` answer
([[model-endpoint]]). Each kind has its own revision goal — a prompt keeps its template variables, a
script keeps its interface — and each kind's system and user prompt is a classpath jinja template
(`src/main/resources/prompts/improve_prompt_*.jinja`, `improve_script_*.jinja`,
`improve_skill_*.jinja`), rendered by builder-common's `core/PromptTemplates`: Jinjava over
`{{ variable }}` slots, failing on an unknown token and keeping the trailing newline (`8066d15c`
moved the prompts that used to be hardcoded in Java into resources; the user prompts tell the model
to preserve literal `{{...}}` spec variables, written inside `{% raw %}` so Jinjava does not eat
them). The model is pinned per request — a blank one uses the platform default — and an empty model
answer falls back to the input text rather than clearing the editor.

The UI is one dialog, `components/ImproveDialog.vue`: the original beside the revision, the model
selector re-running the revision on change, and **Accept** emitting the revision — the caller decides
where it lands. The Improve button meets the reader in the canvas inspector beside a step's prompt
(`components/FlowInspector.vue`) and in the skill editor beside a stored skill's document or script
(`components/SkillFileEditor.vue` — `script` kind for a JavaScript file, `skill` otherwise)
([[studio-compose-editor]]).

## Retrieve and Remote: two panes whose logic lives elsewhere

Both were POC-only capabilities that are now wired, and neither pane holds any of its own logic —
which is the point of listing them next to the cores.

**Retrieve** (`/retrieve`, `POST /api/retrieve`). `retrieve/RetrieveController` lists a source's specifications,
reads each into a lightweight index entry (`retrieval/SpecEntries.of`), ranks them against the task
query, and only then returns the top-k. Before that it curates the ranking with each specification's recorded
lifecycle state, applying the two rules POC 18 measured (`builder/retrieval/RetrievalCuration.java`):
a `retired` specification is **dropped** (only retirement removes a specification from the library), and a `degraded`
specification's score is **halved** — after which the list is re-ordered, because a halved score can sink below
a specification that had ranked under it. A specification with no `lifecycle.yml` sidecar reports `UNKNOWN` and is
surfaced with its score unchanged; a specification that cannot be read contributes no entry rather than failing
the query, so an empty source is an empty result and not a fault. See [[spec-lifecycle]] for where
that state comes from and [[retrieval-shadowing]] for the POC this was copied from.

Scoring sits behind a one-method seam — `builder/retrieval/SpecScorer` is a `@FunctionalInterface`
with a single `score(query, entry)` — and `LexicalScorer` (cosine over term-frequency vectors of
`name + description`) is the one implementation that ships. The controller names that scorer as
`"lexical"` on every successful response, so swapping in a denser scorer is a wiring change rather
than a contract change; the structured-error response carries no scorer value at all
(`retrieve/RetrieveResponse.java` — the field is documented as null on failure). Ranking (`SpecRanker`),
entry-shaping and the curation arithmetic all live in the **builder's** `retrieval/` package; the
controller contributes the source read and the DTO shaping and none of the arithmetic.

**Remote** (`/remote`, `GET /api/remote/bridges` + `POST /api/remote/execute`). The controller reads
the `embabel-smith.studio.remote-bridges` configuration, probes each configured sidecar, and runs one action a
request names — every line of the wire protocol is the runtime's `remote/` package
([[embabel-smith-runtime]]). Three studio-side rules are load-bearing:

- **A request names a bridge; it never supplies an address.** The controller matches on the
  *configured* name only, and a name configuration does not define is refused before anything is
  contacted — `RemoteControllerTest` proves that by asserting the stub sidecar's request count is
  zero on the refusal path. Without the rule the pane is an open proxy: anyone who can reach it could
  point this host at any URL.
- **An unreachable sidecar is a state inside a `2xx`**, never a failed request — one sidecar being
  down is not a fault in this application.
- **Nothing gets started, nothing else gets invoked.** No sidecar process is ever spawned (a
  browser-reachable tool that launches processes is a remote-code-execution surface, and spawning
  would make Docker a product dependency), and the configured MCP endpoint is displayed as configured
  but never probed — this product is not an MCP client, so a reachable badge on it would lie. The
  product also does not *plan* over a remote action; the three reasons are on [[embabel-smith-runtime]].

That last split is enforced, not stylistic: the module-wide ArchUnit rule
(`StudioArchitectureTest.noProductionClassDependsOnTheJdkHttpClient`) fails the build
if any studio production class depends on `java.net.http`, which is why neither controller talks to
anything itself.

## The front end

Evolved from POC 22's SPA (Vue 3.5 + Quasar 2.17 + Vue Flow + Vite + TypeScript under
`modules/studio/frontend/`; `npm run build` runs `vue-tsc --noEmit` then emits into
`src/main/resources/static`, which is gitignored and served from the classpath — Maven drives the
build via `frontend-maven-plugin`, pinning node in `frontend/.nvmrc`). The app is **dark by
construction**, in exactly one way: `main.ts` boots Quasar with `config.dark = true`, which is what makes
`$q.dark.isActive` true so every component appends its own `--dark`/`q-dark` class and picks up its
compiled dark colors. Toggling the `body--dark` class by hand does not do it — that leaves the flag false and the components light on a dark page; `index.html`'s body class only prevents a flash before mount.
The palette still comes from `quasar-variables.sass`, injected ahead of Quasar's own.

**The frame is a fixed workspace shell, not a sidebar app.** `App.vue` is the shell: a header (specification / agent
crumbs, the Canvas ↔ Simplified switch, a file cluster, run-queue count, shortcuts) mounting
`components/FileToolbar.vue` at `App.vue:81`, a status bar, an icon rail — three panel toggles (loaded
specification, run history, trust & skills) above a strong separator, and an app-navigation foot carrying Build
and the studio's **Settings** (model layer, storage, price per step; `App.vue`) — and the canvas, which
**boots empty** (`d30de68e`): the hand-written demo coding agent left the UI code entirely, so the
agent picker, the specification panel's type list and the plan rows all derive from the loaded specification
([[studio-workspace-shell]], [[studio-compose-editor]]). It replaced a `q-layout` app whose global
settings lived in `components/GlobalSettings.vue` inside a nav drawer; that file no longer exists,
and its arrangement became header and status-bar controls — the storage half of it now lives in that
Settings panel, which replaced the old routed Storage pane ([[embabel-smith-studio-storage]]). The shared pane chrome is `components/PageHeader.vue`,
`SectionCard.vue` and `EmptyState.vue`. See [[studio-workspace-shell]] for how the shell is built. The
standalone prototype this design was modeled on (`frontend/proto.html` plus `frontend/proto/`) was deleted
in `19f68c2` — the ruling was that it had to be integrated, not duplicated.

Fourteen routes over thirteen panes (`frontend/src/router.ts` — `/` and `/process` are the same
pane), of which **twelve are backed** and one is a stub:

- **Process** (`/`, aliased `/process`) — the home wizard: discover, generate, simulate, publish.
  The studio boots onto a splash curtain that checks the model and the database and hands off to a
  welcome screen before this route (`components/SplashScreen.vue` at `App.vue:116`,
  `components/WelcomeScreen.vue` at `:119`); `/` is the wizard's canvas behind them, not a dashboard. See
  [[studio-process-workspace]].
- **Compose** (`/compose`) — a Vue Flow GOAP editor that exports an assembled flow. See
  [[studio-compose-editor]].
- **Six panes re-pointed at the studio REST:** Run, Author, Eval, Lifecycle, Security, Trust.
- **Traces** — per-spec trace history (most-recent-first), step drill-down, failure reason.
- **Auto-improve** — loop status, pending candidates with their evidence, approve/reject,
  auto-publish toggle, lifecycle badges.
- **Retrieve** — before you search it lists the source's specifications **unranked** (`panes/RetrievePane.vue`
  keeps `searched`/`rows` with `score: null`), over `GET /api/specs?source=` (`api/client.ts:195`); a task
  query then ranks them by lexical score with lifecycle curation, offline, through `POST /api/retrieve`
  (`retrieve/RetrieveController.java`).
- **Remote** — lists the sidecars this installation configured, whether each answers, and the output
  of running one of its actions, over `GET /api/remote/bridges` and `POST /api/remote/execute`
  (`remote/RemoteController.java`).
- **Scale** — the one POC-only pane: a wrapper around `PocOnlyPane.vue` (POC 12), carried as a
  disabled reference stub because the production core has no such feature.

**The store lists one kind-list, and every selector sorts it.** `GET /api/store/specs` returns the
saved agent specs and the multi-agent specifications side by side, each entry carrying the goal name, step count,
agent count and skill count derived from the stored content (`store/StoredSpecInfo.java`); the welcome
dialog and the header's open menu read that one list (`composables/useStudioData.ts` — `storedSpecs`).
Every studio selector lists alphabetically at the loader or computed that feeds it — stored specs,
multi-agent specifications, skills, sources, specs, bridges, actions, canvas agents, domain types, the model
catalog — while pipeline steps, run history and fixed vocabularies keep their own order (`fb6fa872`).
The header's specification picker lists the spec kind alone: a multi-agent specification is navigated by the agent picker
once loaded, not switched between like specifications (`a84b6727`); the open menu marks the kinds with the
store's icon language — `hub` for a multi-agent specification, `inventory_2` for a spec, `check_circle` on the
loaded one (`de0082e1`).

Two small endpoints feed the chrome rather than a pane: `GET /api/status`
(`status/StatusController.java:22`) reports model-endpoint readiness, and `GET /api/goals?source=`
(`source/SourceController.java:47`) lists the exported goals so the Run pane can pick one and auto-select
it when exactly one exists (`panes/RunPane.vue:115-133`). The status read lands in the shell's header and
status bar ([[studio-workspace-shell]]). A third, `GET /api/storage-status`, feeds the shell's
H2-fallback warning strip and the splash's database line ([[embabel-smith-studio-storage]]).

Pure logic (trace-table filtering, candidate evidence formatting, loop state, the compose graph
model) lives in non-`.vue` modules (`traces/model.ts`, `improve/model.ts`, `compose/model.ts`); there
is one fetch site (`api/client.ts`) and a TypeScript contract (`types.ts`) mirroring the DTOs,
checked by `vue-tsc --noEmit` + Vitest. The workspace's reads sit one layer above it in
`composables/useStudioData.ts`, which calls into `client.ts` — `client.ts` stays the only place that builds
a request.

## Serving an SPA from Spring

The router uses HTML5 history mode, so a deep link like `/improve` arrives at Spring with no
controller behind it. `config/SpaWebConfig.java:34-47` forwards unknown paths to the SPA shell — with
`api/` deliberately **excluded** (`:41`), so a mistyped endpoint still returns a real 404 instead of the
index page. `/assets/**` answers with a year-long `immutable` cache (`:27-29`) because every build's
fingerprinted names are new URLs; everything else is `noCache` (`:32`) — pinned by
`StaticCacheHeadersIT`. The other half of that rule matters to a guard rather than to a user: every unmapped path
outside `api/` answers **200** with the shell (405 to a `POST`), so a status code cannot prove an
endpoint is absent in this application — a check on whether a surface is served has to inspect the
registered request mappings, not a response code. Separately,
`EmbabelSmithStudioApplication.main` forces `spring.main.web-application-type=SERVLET`
as a *system property*; the reason is non-obvious enough that it is documented on the storage page
([[embabel-smith-studio-storage]]).

Dev runs use Vite on 5173 proxying `/api` to the backend, and the target follows the environment:
`frontend/vite.config.ts:45` builds it as `http://localhost:${process.env.SERVER_PORT ?? '8080'}`, the
same fallback the app itself uses (`src/main/resources/application.yml:2`, `${SERVER_PORT:8080}`). So
setting `SERVER_PORT` moves both sides together — the case the POC run book's `SERVER_PORT=18080` habit
needs, 8080 being commonly taken on developer machines — and with nothing set the pair meets at 8080.

## Loop scheduling

The interval scheduler is a `@Scheduled` tick gated by `LoopSchedulerState`, **off by default**. It
calls `ImprovementLoop.runOnce()` every `embabel-smith.studio.loop.interval` (default 60s) only while the
schedule is running. The UI starts/stops the schedule and can trigger a single on-demand iteration.
`LoopService` also implements auto-publish: when the toggle is on, each iteration immediately
approves the candidates it produced. The `ApprovalQueue` is thread-safe (the scheduler tick and the
REST threads can touch it at once), and `approve()` publishes before removing so a failed publish
leaves the candidate pending rather than silently losing it.

## Model-not-configured degradation

If `OPENAI_CUSTOM_*` is absent the app still boots and the offline panes (sources, traces,
lifecycle, loop status, candidate review) work. Model-backed actions (run, build, loop iterations
that re-evaluate) return a structured `MODEL_NOT_CONFIGURED` error the UI renders as a banner
([[model-endpoint]]).

**Tests:** controller tests
(`Run/Build/Source/Trace/Improve/ImproveText/Eval/Security/Trust/Retrieve/Remote/Docs/CostSettings ControllerTest`)
with faked cores — the Remote one against the unified `SidecarStub` fixture from
`testsupport`'s test-jar — `ImproveTextServiceTest` (the three kinds, the refusal shapes, the
empty-answer fallback), `DtoFixtureTest` (every REST DTO round-trips and its response
matches a golden JSON under `src/test/resources/golden/` — the store listing's golden now carries
`stored-specs.json`), `LoopSchedulerTest` (fresh-start quiet / start / stop), `ModelNotConfiguredIT`
(full app boots without an endpoint, and the model-backed run, build and extract endpoints each
return the structured error — `ExtractController` was the last one without such a test),
`StudioArchitectureTest` (no production class depends on `java.net.http`),
`ApprovalQueueConcurrencyTest` + `ApprovalQueueTest`
(publish-failure recovery), the endpoint-gated `RestIntegrationIT`, and the front-end Vitest
suite.
