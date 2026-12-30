---
title: "The studio's Compose pane and canvas: the visual flow editor and the loaded-spec graph"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/studio/frontend/src/panes/ComposePane.vue"
  - "modules/studio/frontend/src/compose/model.ts"
  - "modules/studio/frontend/src/composables/useComposeCanvas.ts"
  - "modules/studio/frontend/src/composables/useDropLoad.ts"
  - "modules/studio/frontend/src/workspace/graph.ts"
  - "modules/studio/frontend/src/workspace/model.ts"
  - "modules/studio/frontend/src/composables/useWorkspace.ts"
  - "modules/studio/frontend/src/composables/useSpecFiles.ts"
  - "modules/studio/frontend/src/components/FlowCanvas.vue"
  - "modules/studio/frontend/src/components/FlowInspector.vue"
  - "modules/studio/frontend/src/components/SimplifiedPanel.vue"
  - "modules/studio/frontend/src/components/ImproveDialog.vue"
  - "modules/studio/frontend/src/components/SkillFileEditor.vue"
  - "modules/studio/frontend/src/__tests__/graph.sync.test.ts"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/compose/ComposeController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/generate/FlowValidator.java"
  - "modules/studio/frontend/src/__tests__/compose.model.test.ts"
  - "modules/studio/src/test/java/org/iromu/embabel/smith/studio/compose/ComposeControllerTest.java"
updated_at: "2026-12-21"
---

# The Compose pane and the studio canvas

The visual editor in the studio ([[embabel-smith-studio-web]]): drag action steps onto a canvas, wire them
to a goal by **type name**, and export the result as a publishable agent spec
([[agent-spec-format]]). It is the product version of POC 14's headless Composer and POC 15's canvas
([[spec-composer]]) — same idea, wired to the production publishers instead of a POC launcher.

The studio carries **two canvases**, and this page describes both: the Compose pane assembles a flow
from nothing, while the shell's canvas ([[studio-workspace-shell]]) draws a specification the store already
holds — the surface where edits are saved back into the stored artifact.

## No model in the loop

This is the pane to reach for when you already know the shape of the flow. `POST /api/compose`
(`compose/ComposeController.java:27`) never calls an LLM: the browser assembles the specification and the server
validates, stamps, and publishes it. That makes it the only authoring path in the studio that works
with no model endpoint configured.

## The Compose canvas

`panes/ComposePane.vue` renders a `VueFlow` graph with type-carrying handles. A connection is
accepted only when the output type of one node is the input type the next one needs. That gate is not in
the `.vue` file: `composables/useComposeCanvas.ts` owns it — `onValidConnection` (`:51`) rejects the
mismatched drag and `onConnect` (`:55`) admits the accepted one, both exported at `:81,82` — so the
process workspace's canvas applies the same rule rather than restating it. The pane keeps the markup and
the wiring of those callbacks, not the logic. The same split carries the canvas chrome and drop handling:
`useCanvasMaximise` / `useCanvasSurface` live alongside the gate, and drag-and-drop loading is
`composables/useDropLoad.ts:19`, used at `ComposePane.vue:597`. So the editor cannot express a chain GOAP
could not plan.

The type rules live outside the `.vue` file, in `frontend/src/compose/model.ts`, so they are testable
without a browser:

- `INITIAL_TYPES = ['UserInput']` (`:32`) — the types available before any step runs.
- `isValidConnection` (`:38`) — handle ids are `in:<Type>` / `out:<Type>`.
- `validateFlow` (`:49`) — every step input must be produced upstream or be an initial type.
- `assembleSpec` (`:138`) — turns the graph into the specification JSON the server expects.
- `specToNodes` (`:227`) — a layered layout, used when loading an existing specification back in.

## What the server will refuse

The controller repeats the shape check server-side (`:53-73`) — never trust the canvas alone. A specification
is rejected unless it names a **source**, carries an **exported goal**, has **at least one step**, and
the goal's output type is **produced by some step**. That last rule is the interesting one: a flow
that can never reach its goal is not exportable, which is the same reachability question the GOAP
planner would otherwise discover at run time. It is one shared function —
`generate/FlowValidator.goalOutputIssue` (`FlowValidator.java:51`) — and the store calls it too when
saving, importing, or uploading a specification ([[embabel-smith-studio-storage]]), so an unreachable goal is refused
wherever it arrives, not only on this canvas.

A specification that passes is stamped `INCUBATING` with a **0.0** eval baseline
(`LifecycleStamper.stamp(specification, 0.0)`, `:36`) — it is a new spec that has never been evaluated, so the
lifecycle machinery starts it at the bottom ([[spec-lifecycle]]). It then publishes through the
builder's `FolderPublisher` / `GitPublisher` to a `folder:` or `git:` source ([[spec-sources]]).

## The studio canvas: a loaded specification, drawn

The shell's canvas (`components/FlowCanvas.vue` + `workspace/graph.ts`) draws a **loaded stored
specification** — single spec or multi-agent specification — and boots empty: no demo graph ships, every node derives from the
specification ([[studio-workspace-shell]]). Three behaviours make it a live editor of the stored artifact
rather than a viewer:

- **Every specification carries its agent node** (`4b361547`). `specToGraph` gives a single specification's own agent
  the node a multi-agent specification gives each member, wired to every step by a dashed **PLAN** edge — so the
  plan highlight, the inspector's run section and the pinned agent behave as in a multi-agent specification.
  The two agent selectors (the header picker, the simplified view's segment) stay multi-agent-only,
  appearing when more than one agent gives a choice.
- **The planner is a choice, not a display** (`c8a0865b`). The agent node carries a `planner` field
  seeded from the member's declared `defaultPlanner`, so a reopened specification shows the planner it was
  saved with (`b8a18ecf`). Three surfaces read and write that same field through
  `plannerValue()`/`setPlanner()` (`composables/useWorkspace.ts`): the node's inspector
  (`components/FlowInspector.vue`), the run panel (`components/SimplifiedPanel.vue`) and the settings
  rail (`App.vue`). An edit lands on the node and moves its badge the moment it is made (`1995e879`);
  only **Save** carries it into the specification. The transient workspace planner (`state.planner`, default
  GOAP) is the fallback for the no-spec source path alone. The round-trips are regression-tested
  (`c37abad2`, `c3b54879`).
- **Save syncs the graph into the specification** (`c8a0865b`). `syncGraphToSpec` (`workspace/graph.ts`)
  writes the canvas's specification-data edits — each step's prompt and tool groups, each agent's planner —
  back onto the loaded specification member before the save posts (`composables/useSpecFiles.ts`'s
  `saveLoadedSpec`). Bound fields belong to the run, not the specification, and are left alone; a node matching
  no member — a dragged clone — is skipped. Pinned by `__tests__/graph.sync.test.ts`.

**Improve revises the text in place.** The inspector's Improve button beside a step's prompt, and the
skill editor's beside a stored skill's document or script (`components/SkillFileEditor.vue`), open
`components/ImproveDialog.vue` — a preview dialog that revises on a chosen model and Accepts into the
field; the sync on save carries the edit into the specification (the backend surface is on
[[embabel-smith-studio-web]]).

**Tests:** `compose.model.test.ts` (connection rules, flow validation, assembly),
`graph.sync.test.ts` (the graph-to-spec sync — step prompts, tool groups and planner carried back
onto the specification; run-bound fields left alone), and `ComposeControllerTest` (the server-side shape
gate). Related: [[studio-process-workspace]] — the wizard that generates a flow with a model, which
you can then open here to adjust by hand.
