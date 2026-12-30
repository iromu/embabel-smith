---
title: "The CopilotKit surface"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/runtime/runtime-copilotkit/frontend/package.json"
  - "modules/runtime/runtime-copilotkit/frontend/src/App.vue"
  - "modules/runtime/runtime-copilotkit/frontend/src/Chat.vue"
  - "modules/runtime/runtime-copilotkit/frontend/src/SuggestionsConfigurator.vue"
  - "modules/runtime/runtime-copilotkit/frontend/src/A2uiSurfaceRenderer.ts"
  - "modules/runtime/runtime-copilotkit/frontend/src/catalog.ts"
  - "modules/runtime/runtime-copilotkit/src/main/java/org/iromu/embabel/smith/copilotkit"
  - "modules/runtime/runtime-copilotkit/pom.xml"
  - "modules/runtime/runtime-copilotkit/README.md"
  - "modules/a2ui/a2ui-render"
  - "modules/runtime/pom.xml"
updated_at: "2026-12-23"
---

# The CopilotKit surface

`modules/runtime/runtime-copilotkit` is the humans' surface over the runtime engine — one Java
process that serves the built Vue chat and speaks the endpoint surface the `@copilotkit/vue`
client needs, running `runtime-common` in-process like every other surface. It adds no engine and
no model path of its own: a chat turn becomes a run of the gated `AgentSpecRunService`. It is not
only a human in a copilot chat — a run whose specification declares a presentation answers with a
**generated interface**: the same A2UI operations [[a2ui-surface]] draws, composed by the shared
`a2ui-render` contract (`modules/a2ui/a2ui-render`, the `a2ui` family's contract module). A run
whose specification declares none answers with the engine's text
reply, which the chat renders as one assistant message.

The earlier shape — a Vue frontend, a standalone Node Copilot Runtime on :8200 that forwarded runs
to runtime-a2ui's AG-UI endpoint, and a placeholder pom — is retired. The Node leg existed only
because JavaScript cannot run the Java engine; with the protocol layer in Java, the surface is
self-contained: no second service, no CORS grant, no CopilotKit Intelligence cloud key.

## What the Java process serves

- `GET /api/copilotkit/info` — the identification handshake the provider makes before its first
  message: version, mode `sse` (self-hosted, no cloud), the one agent the client registers, and
  every thread endpoint off. The client refuses the runtime as unreachable without it.
- `POST /api/copilotkit/agent/{agentId}/run` — a `RunAgentInput` answered as an SSE stream of
  AG-UI events: `RUN_STARTED`, live `STATE_SNAPSHOT` progress lines — carrying the model's draft
  tokens as they arrive where the boot sets `embabel-smith.stream-replies=true`, an empty draft
  otherwise — then the reply: an `ACTIVITY_SNAPSHOT` widget where the specification declares a
  presentation, the text-message triple where it declares none — and `RUN_FINISHED` / `RUN_ERROR`.
- `GET /api/goals` — the goals this deployment would accept (retired specifications excluded, tier gate
  applied); cached after the first successful read.
- `GET /api/suggestions` — one welcome-screen suggestion per offered goal: the specification's own
  `sampleInput` when it declares one — shown on the pill and sent on click — else the dressed goal
  name with the goal's description.
- `GET /api/greeting` — one random sentence from the configured greeting list, plain text; empty
  when the list states none, and the chat keeps its own default.
- `GET /api/layout` — the layout this deployment renders: the `embabel-smith.layout` property's
  spec and the surface document `LayoutDocuments` resolves from it.
- `/` — the built Vue chat. The Maven build bundles `frontend/` into
  `src/main/resources/static` (frontend-maven-plugin), so one process serves page and protocol on
  the same origin — port **18030** by default (`SERVER_PORT` overrides).

The chat has no goal picker: the welcome screen offers the runtime's own goals as suggestion
pills, each carrying the specification's own `sampleInput` — a realistic request the engine's `Ranker`
matches to the goal the specification dresses — and a clicked suggestion sends that input, so the engine
ranks the source's goals and runs the top one. The welcome greeting is one random sentence from
the configured list, drawn per page load. A run can still be pinned through `forwardedProps.goal`;
nothing in the chat sets it, and a boot without the ranker bean keeps the multi-goal refusal.

## The generated interface

The gate is one null check on the run result: `result.presentation() != null`. A declaring specification's
reply rides an `ACTIVITY_SNAPSHOT` event under the activity type `a2ui-surface`, its content key
`a2ui_operations` carrying the emitter's operation array; an undeclared specification's reply rides the
AG-UI text-message triple the client assembles into a bubble. `CopilotKitRunIT` pins both
directions against the real engine.

The operations are drawn by the surface's own activity renderer (`A2uiSurfaceRenderer.ts`),
registered through the provider's `render-activity-messages` prop as a **stable module-level
array** — the provider merges it with its built-ins and warns when the array's identity changes.
The renderer feeds the operations through `@a2ui/web_core`'s v1.0 `MessageProcessor` — the root
processor, which reads the v1.0 wire the package's own built-in A2UI renderer (v0.9) does not —
deduplicating a repeated message set by hash, grouping operations by surface id, dropping a
`createSurface` for a surface the processor already holds, and drawing each surface with the
official `<a2ui-surface>` element. The catalog it renders against (`catalog.ts`) is the v1.0 basic
catalog's 18 components plus the two response widgets `Code` and `Chart` — the same 20 approved
names [[a2ui-surface]] gates in Java.

A surface action is a **new run, never a resume**, the rule [[a2ui-surface]] implements on its own
leg: the action leaves as `forwardedProps.a2uiAction` on a fresh `runAgent` call, and an action
during a run in flight is dropped rather than interleaved.

The machinery behind all of it — `A2uiEmitter`, `LayoutDocuments`, the flow templates, the
built-in `chat` layout and the golden fixtures — lives in `modules/a2ui/a2ui-render` (package
`org.iromu.embabel.smith.a2uirender`), the `a2ui` family's shared-contract module that
`runtime-common` is enforcer-banned from depending on, so this surface and [[a2ui-surface]]
compose identical operations from identical declarations.

## Running it

`./mvnw -pl modules/runtime/runtime-copilotkit spring-boot:run` from the repo root (with a real
model endpoint, as the sibling runtimes need — the committed `application.yml` carries inert
placeholders). Frontend development runs `npm run dev` in `frontend/` instead: Vite on 5173 with
`/api` proxied to the Spring app. The module `README.md` is the map, with the same **read this
before starting it** warning the served surfaces carry: no authentication, no TLS; anyone who can
reach the port can start a real run and pay for its model calls.

The module's `pom.xml` is a real build now — the reactor compiles it like its siblings, registered
in `modules/runtime/pom.xml` — and its gate is 22 unit tests plus the three-test `CopilotKitRunIT` that boots the
platform against a fake 404 model endpoint and pins the presentation gate in both directions. Live-verified 2026-12-19: the welcome screen's
suggestions carry each specification's own sample input, the greeting draws one random sentence from the
configured list per page load, and clicking a suggestion still sends its message through the
Ranker to the goal it dresses.

See [[a2ui-surface]] — whose own AG-UI endpoint this surface no longer mounts — and
[[embabel-smith-runtime]] for the engine every surface rides.
