# a2ui-render

The shared A2UI render contract: `A2uiEmitter` turns a run's `TraceRecord`, the pack's presentation
declaration and the goal output into A2UI v1.0 wire messages, and `LayoutDocuments` resolves the
surface's layout document. A pure library — no auto-configuration, no launcher, no model call:
rendering costs nothing beyond the run it renders, and one run rendered twice presents
byte-identical messages.

## What it owns

| Piece | What it is |
| --- | --- |
| `A2uiEmitter` | the pure function — `emit(TraceRecord, Presentation, JsonNode)` answers the operation array. The pack's declaration picks the flow; a pack that declares nothing renders through `DEFAULT_PRESENTATION` (`detail`), so every rendering surface resolves the default identically and the engine stays flow-agnostic |
| `LayoutDocuments` | the layout resolver: the `embabel-smith.layout` property's value — a bare name resolving the built-in chat, or a `file:`/`classpath:` URI — loaded once and cached, never blanking the page: a document that will not load or validate falls back to the built-in |
| `a2ui/flows/*.jinja` | the five flows the product renders — `detail`, `list`, `compare`, `form`, `timeline` — composed through `_macros.jinja`; a flow the format owns but this module does not render is refused |
| `a2ui/layouts/chat.json` | the built-in chat layout — the template to copy for a deployment's own |
| `golden/` fixtures | the twelve wire shapes the tests pin, which `runtime-a2ui`'s headless frontend tests read across the tree and render |

## The gate

Every component the output names is asserted against the approved catalog before the messages
leave the module: the v1.0 Basic Catalog's components plus `Code` and `Chart`, which the response
widgets need. A layout document passes the same gate. Content the set cannot express is presented
with an approved component rather than by naming one outside it.

## What it does not own

The surfaces: `runtime-a2ui` keeps the controller, the A2A leg, the theme and the page;
`runtime-copilotkit` keeps the chat. The engine: `runtime-common` stays flow-agnostic — it carries
neither this module's dependency nor jinjava, and its POM bans `org.iromu.embabel.smith.a2ui:*` —
while it keeps carrying the `embabel-smith.layout` property string the resolver reads.

## The package

`org.iromu.embabel.smith.a2uirender`, deliberately unlike `org.iromu.embabel.smith.a2ui`, which
`runtime-a2ui` component-scans.

## Tests

Offline and golden-driven: `A2uiEmitterTest` renders each flow and refusal state against the
fixtures under `src/test/resources/golden/`, and `LayoutDocumentsTest` pins the resolver's
fallbacks. The declaration's concept page:
[`docs/concepts/presentation-declaration.md`](../../../docs/concepts/presentation-declaration.md);
the wire contract the surfaces and the official renderers agree on:
[`docs/architecture/runtime.md`](../../../docs/architecture/runtime.md) §A2UI surface.
