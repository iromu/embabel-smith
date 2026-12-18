---
title: "The A2UI surface"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/runtime/runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/A2uiController.java"
  - "modules/runtime/runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/A2uiEmitter.java"
  - "modules/runtime/runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/AguiController.java"
  - "modules/runtime/runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/ActionRequest.java"
  - "modules/runtime/runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/A2uiSurfaceApplication.java"
  - "modules/runtime/runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/A2uiRunConfiguration.java"
  - "modules/runtime/runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/LayoutDocuments.java"
  - "modules/runtime/runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/RunProgressEvents.java"
  - "modules/runtime/runtime-a2ui/src/main/resources/application.yml"
  - "modules/runtime/runtime-a2ui/src/main/resources/a2ui/layouts/chat.json"
  - "modules/runtime/runtime-a2ui/pom.xml"
  - "modules/runtime/runtime-a2ui/frontend/src/catalog.js"
  - "modules/runtime/runtime-a2ui/frontend/src/layouts/ShellLayout.vue"
  - "modules/runtime/runtime-a2ui/frontend/src/layouts/WritesPane.vue"
  - "modules/runtime/runtime-a2ui/src/test/resources/golden/response-detail.json"
  - "modules/runtime/runtime-a2ui/src/test/java/org/iromu/embabel/smith/a2ui/ServesNothingBeyondTheSurfaceIT.java"
  - "modules/runtime/runtime-a2ui/src/test/resources/application-local.yaml"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/AgentSpecRunService.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/Presentation.java"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/ResponseWidget.java"
  - "agent-specs/topic-brief/a2ui.yml"
  - "agent-specs/auto-ontology/a2ui.yml"
  - "docs/concepts/presentation-declaration.md"
  - "docs/architecture/runtime.md"
updated_at: "2026-12-18"
---

# The A2UI surface

`modules/runtime/runtime-a2ui` is the product's browser UI: it renders a run of **any** installed
pack, composed from the pack's presentation declaration and the run's own trace record. The runtime
stays **surfaceless** — it owns no browser-facing endpoint of its own, and every browser-facing
endpoint lives in this module (`docs/architecture/runtime.md` §A2UI surface is the durable
statement). The A2A surface is JSON-RPC for programs ([[a2a-endpoint]]); this is the surface for a
person, riding the same engine: the module depends on `runtime-common` and runs it in-process, so
the page and its run request are same-origin and need no cross-origin grant and no second service.
A CopilotKit chat can mount the same runs through the AG-UI endpoint ([[copilotkit-surface]]).

## How you run it

`A2uiSurfaceApplication` boots a servlet host (web type stated as a system property, the same route
the runtime's and the studio's launchers take). Its `application.yml` decides three things: the spec
source (`embabel-smith.source`, default `folder:./agent-specs` — resolved against the process's
working directory, so the committed default reads the packs only from a repo-root CWD; under
`spring-boot:run` or the test JVM the CWD is the module's directory, where that default fails with
`folder source root does not exist`, which is why the source-dependent ITs pin `folder:../../agent-specs`),
the tier every run executes under (`embabel-smith.trust-tier`, default **HIGH** — because the tier gate
is source-wide, sibling packs in the same folder such as `arithmetic`'s math or `shell-runner`'s shell
block the whole run under STANDARD even when the pack being run declares no tool groups), and the app
layout the shell renders (`embabel-smith.layout`, default `chat`). The port is **18029** by default
(`SERVER_PORT` overrides — 18090 belongs to the A2A surface). There is no `make` target for this
module; the run book is `spring-boot:run` on the module or its native binary. It carries **no
authentication and no TLS**: anyone who can reach the port can start a real run and pay for its model
calls, so exposure is a deployment decision.

Traces of surface runs land under the module's `target/a2ui-traces/runs.jsonl`, not the shared
`~/.embabel-smith` default (`A2uiRunConfiguration`): a surface run is evidence for this module, not a
record of the machine's runs.

## Two doors onto the same run

`A2uiController` serves the standalone page: `GET /api/goals`, `GET /api/run?goal=&input=` and
`POST /api/action`, returning the emitter's wire messages, plus `GET /api/layout` — the layout
document below — and `GET /api/status`, the readiness line. A run that names no goal is ranked, not
refused: the engine's `Ranker` picks the top goal for the message, where the boot carries a ranker
bean (`A2uiRunConfiguration` wires it through an `ObjectProvider`); a boot without one keeps the
multi-goal refusal. `AguiController` is the CopilotKit door: `POST /api/agui/agent/{agentId}/run` streams
AG-UI events over SSE. A pack **with** a declaration answers with an `ACTIVITY_SNAPSHOT` carrying
`content.a2ui_operations` under `activityType: "a2ui-surface"` — the rendered surface rides the
activity message; a pack with none answers with the plain text-message triple, so an undeclared pack
still chats. `RunProgressEvents` is a per-process listener appending one line per notable event
(action start/result, model call/answer, tool call, plan formulated, retries, re-plans); the
controller wraps those lines into `STATE_SNAPSHOT` events, and the shell renders the last eight live
while a run is in flight.

`GET /api/goals` answers with the goals **this deployment would accept**, filtered by the same
per-pack checks a run applies — the lifecycle exclusion and the tier predicate ([[runtime-run]]).
`SurfaceOffersOnlyWhatARunWouldAcceptTest` and `OfferingAgreementTest` (diffing against the canonical
`OfferingContract` library at both tiers) pin that the surface cannot offer a goal its own run would
refuse, and cannot drift from [[cli-surface]]. One Jackson seam is worth knowing: the emitter composes
**Jackson 2** nodes (spec-format's line) but Spring Boot 4 renders with Jackson 3, which would
serialize a Jackson 2 node as a bean; the controller's `convertValue` hands Jackson 3 a plain
structure it serializes natively.

## Beyond the module's doors

The host serves more than the module's own doors: the pom names `embabel-agent-starter-webmvc`
beside `spring-boot-starter-web`, the same dependency that puts the platform's introspection and
event endpoints — `/api/v1/platform-info` and the process trio — on the A2A surface's host
([[a2a-endpoint]]), and the enabled admin client adds the run listing and the steps endpoint an
admin observer pulls ([[admin-surface]]). `ServesNothingBeyondTheSurfaceIT` counts the module's web
footprint at nine handlers — the surface's five, the AG-UI pair and the admin client's two — and
nothing rides past them. A plain dev run reads the developer's gitignored `application-local.yaml`
through the default `local` profile; the ITs keep the client off through a test-resources
`application-local.yaml` shadow unless a test enables it inline, so no test registers with a real
admin server.

## The response renders as widgets

A pack declares how its result is presented in its own `a2ui.yml` — `flow` (`detail`, `list`,
`compare`, `form` or `timeline`), `bindings`, and `response`: a mapping from the goal output type's
properties to widgets (`text`, `code` or `graph`, optionally with a chart `kind` and `collapsible`)
([[agent-spec-format]]; the full contract is `docs/concepts/presentation-declaration.md`). The
wiring is one link long: `AgentSpecRunService` carries the declaration on the run result, the
controller hands the emitter the trace, the declaration and the **full goal output**, and
`A2uiEmitter.emit(...)` is a **pure function** of those — no model call, no pack-specific branch.

The response mapping renders **only through the `detail` flow**: each declared field becomes a label
plus a widget bound to `/fields/<name>`, in declaration order, replacing the flow's output section.
`text` reads the value as itself (structured values render as pretty JSON, never `toString`);
`code` renders a collapsible monospace block; `graph` renders a Chart whose kind is inferred — a
temporal label column draws `line`, a single series of ≤12 rows draws `pie`, otherwise `bar`, a
declared kind overrides, and nothing numeric degrades the graph to text. The validator refuses a
widget or chart kind outside its sets and a response field that is not a property of the goal's
output type (`PRESENTATION_UNKNOWN_WIDGET`, `PRESENTATION_UNKNOWN_CHART_KIND`,
`PRESENTATION_DANGLING_RESPONSE_FIELD` — [[validation-codes]]).

Two packs declare today: `topic-brief` (the `detail` flow, no response mapping) and `auto-ontology`
(all eight `OntologyAnswer` attributes mapped — the SQL as collapsible code, the rows as an inferred
graph). `DeclaringPackSharesTheSurfacePathIT` walks a declaring pack through validation, ingest, run
and render beside an undeclared one, because a declaration selects a rendering, it never opens a
second path; `ReplyFollowsThePackDeclarationIT` proves the same split on the AG-UI door.

## The layout is a served document, and the shell is a workbench

The app shell is an **a2ui surface document**, not compiled Vue: `embabel-smith.layout` names a
built-in (`chat`, at `src/main/resources/a2ui/layouts/chat.json`) or a `file:`/`classpath:` URI;
`LayoutDocuments` validates any served document through the emitter's own approved-components gate
and falls back to the built-in on any failure, so an unloadable document never blanks the page. The
frontend binds behavior to reserved role IDs (`root`, `header`, `thread`, `composer`, `starters`, …)
and reads all content out of the served document — changing the shell's shape means editing the
document, not rebuilding. `chat.json` is three operations (createSurface, updateComponents,
updateDataModel): the layout is the same wire shape as a response.

The shell (`ShellLayout.vue`) is the playground's workbench: conversation scrolling above a pinned
composer, a landing state with starter prompts until the first prompt, and surface turns that gain
the chip selecting them. `WritesPane.vue` shows the selected surface's operations as pretty-printed
JSON beside the conversation from 900px (collapsed to a rail below, state in localStorage under
`smith-writes-pane`).

## The closed component set

Every component the emitter names — and every component a served layout names — is checked against
`APPROVED_COMPONENTS`, **28 names**: the 18 basic-catalog components plus `Code` and `Chart` (the
response widgets) plus nine ported playground components (a `Column` override adding `gap`, `Grid`,
`Caption`, `Heading`, `Section`, `Stat`, `BarChart`, `DataTable`, `ProfileCard`). The gate lives only
in Java (`A2uiEmitter.assertComponentsApproved`); the frontend's `catalog.js` carries the matching
Vue renderers. A rendering can never reach a browser with a component outside the approved set.

## Actions are new runs, never resumes

A form submission posts its resolved selections to `POST /api/action`; the controller turns that into
**one fresh run** — the message and the selections (sorted, joined `key: value` lines) become the
input, and goal and planner travel under the metadata keys the A2A handler already reads. A finished
run is **never resumed**: `FinishedRunIsNeverResumedTest` mocks the run service and asserts the one
call, and `ActionStartsANewRunIT` proves the mapping against the real engine.

## The parity bar and the native leg

The surface is the productization of POC 28's renderings: `src/test/resources/poc-parity/` holds
frozen POC emitter output, and `ShippedSurfaceMatchesThePocResultTest` requires byte equality
everywhere except the three additions the product tests pin (step durations, form labels derived from
the binding name, the submit button's required-check gating). The response rendering is pinned by the
`golden/response-detail.json` fixture and the emitter suite. The module declares the `native` opt-in
(`imageName` `embabel-smith-runtime-a2ui`) and carries one reflection entry of its own — the
`Presentation` record — because the image's boot proved the gap: without it the image fails to parse
exactly the declaring packs ([[native-binary]]).

## What the surface deliberately is not

The boundaries recorded when the change closed, now in `docs/evidence/backlog.md`: **a model composing
layout during a run** (the declaration is a build-time artifact), **a custom component or anything
outside the approved catalog** (per-pack renderer work by another name), **authentication or TLS on
the served surface** (the development posture `docs/architecture/runtime.md` states), and **an
interactive step kind** (presentation never enters the planner's search space — a submission starts a
new run, which is the rule the action path implements).

See [[tui-surface]] — the terminal renders the same declaration — [[agent-spec-format]],
[[copilotkit-surface]], [[cli-surface]] and [[a2a-endpoint]].
