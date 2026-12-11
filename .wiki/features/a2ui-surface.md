---
title: "The A2UI surface"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/runtime/embabel-smith-runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/A2uiController.java"
  - "modules/runtime/embabel-smith-runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/A2uiEmitter.java"
  - "modules/runtime/embabel-smith-runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/ActionRequest.java"
  - "modules/runtime/embabel-smith-runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/A2uiSurfaceApplication.java"
  - "modules/runtime/embabel-smith-runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/A2uiRunConfiguration.java"
  - "modules/runtime/embabel-smith-runtime-a2ui/src/main/java/org/iromu/embabel/smith/a2ui/A2uiTheme.java"
  - "embabel-smith-common/src/main/java/org/iromu/embabel/smith/common/theme/SmithPalette.java"
  - "modules/runtime/embabel-smith-runtime-a2ui/src/main/resources/application.yml"
  - "modules/runtime/embabel-smith-runtime-a2ui/src/main/resources/static/app.js"
  - "modules/runtime/embabel-smith-runtime-a2ui/pom.xml"
  - "modules/runtime/embabel-smith-runtime-a2ui/src/test/resources/poc-parity/emitted-detail.json"
  - "modules/runtime/embabel-smith-runtime-common/src/main/java/org/iromu/embabel/smith/runtime/AgentSpecRunService.java"
  - "embabel-smith-common/src/main/java/org/iromu/embabel/smith/common/model/Presentation.java"
  - "agent-specs/topic-brief/a2ui.yml"
  - "docs/concepts/presentation-declaration.md"
  - "docs/architecture/runtime.md"
updated_at: "2026-12-11"
---

# The A2UI surface

`modules/runtime/embabel-smith-runtime-a2ui` is the product's browser UI: one page that renders a run of **any**
installed pack, composed from the pack's presentation declaration and the run's own trace record, and
presented by the unmodified official A2UI renderers. The runtime stays **surfaceless** — it owns no
browser-facing endpoint of its own, and every browser-facing endpoint lives in this module (the module
pom's own description says so, and `docs/architecture/runtime.md` §A2UI surface is the durable
statement). The A2A surface is JSON-RPC for programs ([[a2a-endpoint]]); this is the surface for a
person, and it rides the same engine: the module depends on `embabel-smith-runtime-common` and runs the
engine in-process, so the page and its run request are same-origin and need no cross-origin grant
and no second service.

## How you run it

`A2uiSurfaceApplication` boots a servlet host (web type stated as a system property, the same route the
runtime's and the studio's launchers take) and serves `static/index.html` plus the three endpoints
the controller registers. Its `application.yml` decides three things: the spec source
(`embabel-smith.a2ui.source`, default `folder:./agent-specs` — a `folder:` source resolves against the
process's working directory, so the committed default reads the packs only from a repo-root CWD; under
`spring-boot:run` or the test JVM the CWD is the module's directory, where that default fails with
`folder source root does not exist`, which is why the source-dependent ITs pin `folder:../../agent-specs`,
the module-directory form, in their own `@SpringBootTest` properties),
the tier every run executes under (`embabel-smith.a2ui.trust-tier`, default **HIGH** — because the tier gate is
source-wide, sibling packs in the same folder such as `arithmetic`'s math or `shell-runner`'s shell
block the whole run under STANDARD even when the pack being run declares no tool groups), and the port
(**18029** by default, `SERVER_PORT` overrides — 18090 belongs to the A2A surface). There is no `make`
target and no CI leg for this module; the run book is `spring-boot:run` on the module or the module's
native binary (see below). It carries **no authentication and no TLS**: anyone who can reach the port
can start a real run and pay for its model calls, so exposure is a deployment decision, not something
the module opens on its own. The surface also carries a theme that is not in the file: `A2uiTheme`
(prefix `embabel-smith.a2ui.theme`) is a configuration record — the palette and the welcome banner,
each key defaulting to the deep-space palette `embabel-smith-common`'s `SmithPalette` holds, the same
one the TUI surface mirrors and the studio frontend's `tokens.css` defines.

Traces of surface runs land under the module's `target/a2ui-traces/runs.jsonl`, not the shared
`~/.embabel-smith` default (`A2uiRunConfiguration`): a surface run is evidence for this module, not a record
of the machine's runs. The configuration also shows the seam the whole module hangs on — the runtime
ships no `AgentSpecRunService` bean of its own (its `ServedRunConfiguration` is imported by the
runtime's launcher and never component-scanned), so a host that depends on the runtime wires its own.

## The declaration reaches the surface by riding the run result

A pack declares how its result is presented in its own `a2ui.yml` — flat top-level keys: a `flow`
(`detail`, `list`, `compare`, `form` or `timeline`) and `bindings` from binding names to types the
flow presents
([[agent-spec-format]]; the full contract is `docs/concepts/presentation-declaration.md`). The
wiring from declaration to rendered flow is one link long:

1. `AgentSpecRunService.run(...)` resolves the goal's pack from the ingested source and carries that
   pack's declaration on `RunResult.presentation` — `null` for a goal no installed pack exports or a
   pack that declares none ([[runtime-run]]).
2. `A2uiController` hands the emitter three things: the run's `TraceRecord`, the declaration, and the
   **full goal output** (not the trace's excerpt, so the surface shows what the run produced rather
   than a cut of it).
3. `A2uiEmitter.emit(...)` is a **pure function** of those three inputs — no model call, no
   pack-specific branch. The flow name selects one of the fixed patterns; a null declaration selects
   the surface's own default, `detail`. The pack's data enters only
   through the data model, never through the component graph. Rendering adds no cost beyond the run
   it renders, and one run rendered twice presents byte-identical messages — which
   `A2uiEmitterTest` pins by comparing each rendering whole against a golden JSON under
   `src/test/resources/golden/`, the determinism claim included.

`agent-specs/topic-brief` is the catalog's one declaring pack: its `a2ui.yml` declares the `detail`
flow (`agent-specs/topic-brief/a2ui.yml`). `DeclaringPackSharesTheSurfacePathIT` walks it through the
whole path — validation, ingest, run, render — beside an undeclared pack that travels the same
endpoint and the same rendering path, because a declaration selects a flow, it never opens a second
one.

## What the surface offers

`GET /api/goals` answers with the goals **this deployment would accept**, filtered by the same
per-pack checks a run applies: the lifecycle exclusion `RuntimeCore.ingest` makes before a pack is
ever read, and the tier predicate on declared tool groups. The page therefore cannot offer a goal
whose run the module would refuse (`SurfaceOffersOnlyWhatARunWouldAcceptTest`, and
`OfferingAgreementTest` diffs the offering against the canonical `OfferingContract` library in
`embabel-smith-common`'s test-jar at both tiers, so this surface cannot drift into disagreeing with
[[cli-surface]]). The source is
resolved lazily on the first call — not in the constructor, or an unreachable source at startup would
fail a boot that has nothing to do with it, and not per request, or a `git:` source would re-clone on
every page load — and only a successful read is cached, so a source that arrives later is offered.
`GET /api/run?goal=&input=` runs the goal and returns the emitter's wire messages; `POST /api/action`
takes a dispatched action (below). `ServesNothingBeyondTheSurfaceIT` reads the boot's mapping
registry: the module's own package registers exactly those endpoints, and the only CORS source in the
context is Spring MVC's own introspection machinery — a grant of nothing, with
`SurfaceIsServedSameOriginIT` proving a preflight is granted nothing behaviourally.

One Jackson seam is worth knowing: the emitter composes **Jackson 2** nodes (embabel-smith-common's line),
but Spring Boot 4 renders responses with Jackson 3, which would serialize a Jackson 2 node as a bean;
the controller's `convertValue` hands Jackson 3 a plain structure it serializes natively.

## The flows, and the closed component set

The accepted flow set is `{detail, list, compare, form, timeline}` — the set the surface renders;
a pack naming a flow outside it is refused at validation rather than deploying into a run-time
failure ([[validation-codes]]). `detail` presents the run — the goal, what was asked for,
the executed steps with their status and duration, and the output — and it is the surface's
**default**: a pack that declares nothing renders it. `list`
needs the goal output to be an array and renders one row per item, one column per binding;
`compare` needs the goal output to be an array and renders the bindings as rows against the items
as columns; `form` renders one text field per binding; `timeline` renders the run as a sequence of
step cards, each carrying the step's output excerpt. A run that did not succeed renders its reason
(the block or failure message the trace carries) instead of an empty result, so a blocked run states
why it was blocked.

Every component the emitter names is checked against the closed Basic Catalog — the 18 components
every official renderer implements — before the messages are returned (`A2uiEmitter.assertComponentsApproved`,
called on the emitter's own output), so a rendering can never reach a renderer with a component
outside the approved set. The page presents it through the pinned official `@a2ui/lit` and
`@a2ui/web_core` renderers at 0.17.0, **unmodified** (`frontend/package.json`), wired by
`frontend/src/renderer-entry.js`, which does the two wirings the catalog expects and does not do
itself: a Markdown renderer for `Text`, and adoption of the Light DOM components' CSS. A pack
contributes no interface code, and a pack that joins the source renders with no change to the
surface.

## Actions are new runs, never resumes

The form's submit button gates itself on the fields' required checks: each `TextField` carries an
`@checks` entry with a `required` condition, and the `Button` carries the same checks, so the catalog
disables it on an empty form and the visible message stays on the field's check — `interactive.test.js`
drives the real renderer and proves an empty form dispatches nothing and no request leaves the page
(`fe1a6c2`'s addition; the emitter's `submitButton` comment records why the gating sits on the Button
rather than as separate validation text).

When the form is submitted, the page posts the action's `userMessage` and its resolved selections to
`POST /api/action` as an `ActionRequest` (`ActionRequest.java`: message, context of binding-name to
value, metadata). The controller turns that into **one fresh run**: the message and the selections
(sorted by key, joined `key: value` lines) become the run's input, and the goal and planner travel
under the metadata keys `RunBackedA2ARequestHandler` already reads (`goal`, `planner`), so a source
exporting several goals can name the one to run. A finished run is **never resumed** — the
continuation asks the engine for exactly one fresh run and touches nothing else:
`FinishedRunIsNeverResumedTest` mocks the run service and asserts the one call plus
`verifyNoMoreInteractions`, because the action carries no run identity to resume with and the service
exposes no resume to call; `ActionStartsANewRunIT` proves the same mapping against the real engine,
where the answering run carries its own identifier. The fresh run's messages replace the surface,
and **every generation of the surface gets its own action subscription** — `goal-flow.test.js` pins
the regression the page once carried: an earlier page subscribed once at boot, so the surface a run
replaced was never subscribed and chained actions were silently dropped. Each run's surface also
keeps its own state — two runs rendered through one processor hold their own data models, so a form's
typed value stays the form's and nothing is resumed through surface state either
(`surface-state.test.js`).

## The parity bar: byte-identical to the POC

The surface is the productization of POC 28's renderings, and the parity is proven against frozen
fixtures rather than a live comparison: `src/test/resources/poc-parity/emitted-{detail,form,list}.json`
hold what the POC's emitter produced for fixed inputs (a topic-brief trace, `BriefRequest` bindings,
the brief as goal output), and `ShippedSurfaceMatchesThePocResultTest` renders the same inputs through
the product emitter and requires byte equality everywhere except the three additions the product
tests pin — the step durations the detail flow carries, the form labels derived from the binding name
(the binding's value names a type, not a label, so the label is the binding name with its first
letter capitalised), and the submit button's required-check gating. Nothing else gained, nothing
lost. The fixtures are frozen because both emitters carry the same fully-qualified class name — the
POC's is historical and never edited — so no one classpath holds both; they are regenerated by
rendering the same inputs through the POC module's emitter, which still compiles under the `poc`
profile. The live leg is `LiveTopicBriefSurfaceRunIT` (`@Tag("live")`, skipped unless
`OPENAI_CUSTOM_BASE_URL` is set): a real brief through the declaring pack, its step's wall duration
asserted positive and rendered on the surface.

## The native binary leg

The module declares the same `native` opt-in the runtime uses — the three executions
(`process-aot`, the `fold-aot-output` copy, `native-image` with `imageName` `embabel-smith-runtime-a2ui` and
`mainClass org.iromu.embabel.smith.a2ui.A2uiSurfaceApplication`) — and carries one reflection entry of its
own: the `Presentation` record. That entry exists because the image's boot proved the gap: the
catalog's declaring pack is the only one carrying an `a2ui.yml`, and without the record's
constructor registered the image fails to parse exactly that pack — the validator answers
`PARSE_ERROR`, the folder source drops the pack with a warning no surface endpoint shows, and the
binary serves the catalog minus one goal. The runtime jar's own native-image metadata travels with
this module's binary, so the entry covers only the gap this module's own build reported
([[native-binary]]). The runtime's own binary still serves no surface: the browser endpoints live
here and nowhere else.

## What the surface deliberately is not

Four boundaries were recorded when the change closed and now live in
`docs/evidence/backlog.md` §Runtime and storage: **a model composing layout during a run** (the
model's place is at build time; the builder emitting the presentation declaration at generation time
is the named follow-on, not a first step), **a custom component or anything outside the approved
catalog** (that is per-pack renderer work by another name), **authentication or TLS on the served
surface** (the development posture `docs/architecture/runtime.md` already states), and **an
interactive step kind** (presentation never enters the planner's search space — a submission starts a
new run, which is the rule the action path above implements). Routing the UI over A2A `DataPart`s is
a separate open item: the A2A inbound handler drops `DataPart`s silently today, and the routing was
ruled out on the condition that a named refusal lands first.
