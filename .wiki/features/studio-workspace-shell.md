---
title: "The studio's workspace shell: one frame, canvas first"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/studio/frontend/src/App.vue"
  - "modules/studio/frontend/src/main.ts"
  - "modules/studio/frontend/src/router.ts"
  - "modules/studio/frontend/src/components/SplashScreen.vue"
  - "modules/studio/frontend/src/components/WelcomeScreen.vue"
  - "modules/studio/frontend/public/welcome-screen.webp"
  - "modules/studio/frontend/src/components/FlowCanvas.vue"
  - "modules/studio/frontend/src/components/FlowNodeCard.vue"
  - "modules/studio/frontend/src/components/FlowInspector.vue"
  - "modules/studio/frontend/src/components/SimplifiedPanel.vue"
  - "modules/studio/frontend/src/components/PaneSurface.vue"
  - "modules/studio/frontend/src/components/RunQueuePopover.vue"
  - "modules/studio/frontend/src/components/ShortcutsMenu.vue"
  - "modules/studio/frontend/src/components/WorkspaceShell.vue"
  - "modules/studio/frontend/src/components/FileToolbar.vue"
  - "modules/studio/frontend/src/components/ImportPreviewDialog.vue"
  - "modules/studio/frontend/src/composables/useWorkspace.ts"
  - "modules/studio/frontend/src/composables/useStudioData.ts"
  - "modules/studio/frontend/src/composables/useSpecFiles.ts"
  - "modules/studio/frontend/src/workspace/model.ts"
  - "modules/studio/frontend/src/workspace/graph.ts"
  - "modules/studio/frontend/src/workspace/keys.ts"
  - "modules/studio/frontend/src/workspace/upload.ts"
  - "modules/studio/frontend/src/workspace/importPreview.ts"
  - "modules/studio/frontend/src/assets/tokens.css"
  - "modules/studio/frontend/src/assets/global.css"
  - "modules/studio/frontend/src/assets/shell.css"
  - "modules/studio/frontend/scripts/layout-contract.mjs"
  - "docs/architecture/studio-ui-design-language.md"
updated_at: "2026-12-30"
---

# The studio's workspace shell: one frame, canvas first

**Status note:** this is what the module ships. `App.vue` is the frame, `components/WorkspaceShell.vue`
is a pass-through, and the standalone prototype this design was modeled on is gone — `frontend/proto.html`
and `frontend/proto/` were deleted in `19f68c2`, on the ruling that the prototype had to be integrated,
not duplicated. The only `proto` name left is the test that pins the graph it became
(`src/__tests__/proto.graph.component.test.ts`). See [[embabel-smith-studio-web]] for the REST surface behind the
same screen.

## What changed

`src/App.vue` **is** the workspace shell — `App.vue:81` mounts `<FileToolbar />` into it. It is not a
sidebar app with a routed page inside it: the frame is fixed to the window and carries a header (specification /
agent crumbs, a Canvas ↔ Simplified segmented switch, the file cluster below, run-queue count, shortcuts),
a status bar, an icon rail, and the canvas itself. The rail is **two groups**: three panel toggles — a
loaded specification, run history, trust & skills — above a strong separator, and an **app-navigation foot**
below: **Build** (routes to `/author`) and **Settings**, drawn with smaller icons, a subtle zone tint
and no glowing active indicator, because those buttons navigate rather than open panels (`5cdfc03a`).
The rail's former **Simplified** entry is gone (`d3c660a8`): the view toggles from the header's
segmented control, the canvas command bar's Simplified button (`FlowCanvas.vue:105`) and the
simplified view's own "Open in canvas" button — a rail button that only existed on the canvas was a
one-way trap. A warning strip (`.dbwarn`, `App.vue:103`) sits between the header and the stage while
the studio runs on the H2 fallback, naming the failure and offering to open Settings
([[embabel-smith-studio-storage]]).
`components/WorkspaceShell.vue` survives only as a pass-through (`display: contents`) so pane markup that
wrapped its surface in it renders unchanged. There is no `components/GlobalSettings.vue`: what was a
settings drawer hanging off a nav drawer became header and status-bar controls, because a drawer you have
to open to find out whether a model endpoint is configured tells you nothing until you open it. The
studio's own settings — model layer, storage, price per step — live in the **Settings** rail panel
(`App.vue` — groups Model layer / Storage / Price per step, the Storage group carrying the endpoint
form and, while a database is bound, the migrate subsection), opened through the same panel mechanism
as the specification, runs and trust panels; its storage half replaced the old routed Storage pane
([[embabel-smith-studio-storage]]).

**The header's file cluster.** Import, open from the database, save and export sit in
`components/FileToolbar.vue` (import `:17`, open-from-DB `:21`, save `:41`, export `:48`). The work is
in `composables/useSpecFiles.ts` (`openStoredAgentSpec:82`, `openStoredMultiAgentSpec:102`, `saveLoadedSpec:117`,
`exportLoadedSpec:146`, `importFromFolder:178`), and `workspace/upload.ts:23` (`buildUploadForm`)
assembles the multipart body the upload route expects. The open menu lists the store's one
stored-specs list — both kinds, `hub` for a multi-agent specification and `inventory_2` for a spec, `check_circle`
on the loaded one, each row captioned with its goal, step, agent and skill counts — and routes an
multi-agent specification through its own open path ([[embabel-smith-studio-web]]). The header's specification picker, by
contrast, lists the spec kind alone: a multi-agent specification is navigated by the agent picker once loaded, not
switched between like specifications (`a84b6727`, `de0082e1`). The convention the cluster holds to: an action
returns what to say rather than saying it, and the toolbar renders a result rather than computing one.

**An open reports what the store found wrong.** The load routes answer with the specification plus a `warnings`
list — the spec-format module's validators run at the store's door ([[embabel-smith-studio-storage]]) —
held in `workspace/graph.ts`'s `loadWarnings`. `useSpecFiles.ts`'s `openReport:69` reads it: a specification with
findings opens as a warning-tone report naming the first few, a clean specification with the positive
"Opened from the database". The canvas draws the specification either way — a finding is a reason to look, not a
block on editing.

**Import opens a preview; it does not upload** (`508d3c2`, `376bf95`). Picking a folder — the same
`webkitdirectory` input — opens `components/ImportPreviewDialog.vue`, and nothing is stored until Import
is pressed in it. The routing the preview shows is computed by `workspace/importPreview.ts`, pure (no Vue,
no fetch) and mirroring the upload endpoint exactly: a directory holding `agents.yml` directly is an
multi-agent specification; one holding `manifest.yml` directly is a single agent — unless it sits under a multi-agent specification,
because a specification's members import with it and never on their own (`agents.yml` wins over `manifest.yml` in
the same folder). The dialog shows the folder's tree with those two marks, and a right-hand
**"What will be created"** panel: every multi-agent specification with its member list, every standalone agent wearing
its manifest's declared `name:` beside a step count (the `.yml`/`.yaml` files under `steps/`, the same
list the backend's reader counts) and a has-skills marker. A pick whose specs are still being read when a
newer pick lands is discarded, so the dialog can only ever describe the last pick; a folder with no agent
specs disables Import. Covered by `shell.file.toolbar.component.test.ts` and `import.preview.test.ts`.

Two more behaviours are deliberate, and both came out of the parity work against the prototype:

- **A metric appears only when the API supplies it.** The prototype's simulated run manufactured token
  and cost figures, so its panels always printed them; the app shows a figure only when the backend
  response carries one (`SimplifiedPanel.vue`'s `metric()` prints nothing for an absent or NaN value).
  A `0 tok` / `$0.000` readout claims a measured free run, which is a worse lie than a blank.
- **R runs.** The prototype listed R in its shortcuts menu and bound nothing — its key handler covered
  Esc, F, P and +/− only. The app binds R in `App.vue` to the same `start()` the Run buttons call,
  guarded by `workspace/keys.ts`, by modifier keys a browser already owns, and by a run already in flight.
  The shortcut menu advertises it, so inert would be a broken promise.

## How a screen is built

Four views over **one** state object. `composables/useWorkspace.ts:10` holds module-level `reactive`
state — `view` is `'splash' | 'welcome' | 'canvas' | 'app'`, defaulting to `'splash'` — plus the
`nodes`/`edges` refs; the canvas view and the simplified view are two projections of it, so a control
moved in either moves the other. Module-level rather than per-call because the views share one
workspace across route changes, the way `useModelCatalog` shares a catalog.

The canvas **boots empty** (`d30de68e`): `nodes`/`edges` start as empty arrays — the hand-written demo
coding agent left the UI code entirely — so every node on screen comes from a loaded specification, and the
header's agent picker and the simplified view's agent segment appear only when more than one agent
gives a choice ([[studio-compose-editor]]).

The boot is two screens. `components/SplashScreen.vue` (`App.vue:116`, `v-if="state.view === 'splash'"`)
is a curtain over the welcome hero: it checks the model endpoint and the database in parallel, counts
the agents the store holds, and reveals its three check lines one at a time with a 180 ms stagger — a
failed check names itself on its line but never blocks the door, and the database line names the H2
fallback ("H2 fallback — configured database unreachable", `SplashScreen.vue:104`) instead of claiming
"connected" when the fallback database answers ([[embabel-smith-studio-storage]]). After a minimum display
beat it hands off on its own. `components/WelcomeScreen.vue` (`App.vue:119`) is the former splash,
recomposed: the
canvas's own dotted field left empty, with the floating card over it whose hero is a generated
agent-graph render (`public/welcome-screen.webp`) inside the card under a scrim, the brand mark and
heading rising out of it; three doors — **Build an agent or skill** (routes to `/author`), **Open
stored specifications** (a dialog rather than a wall of rows — the dialog reads the store's one stored-specs
list, both kinds, icon-marked and counted) and **Continue on the canvas**. An open emits
`opened` for the shell to report, and only a non-negative tone leaves the screen
(`WelcomeScreen.vue:161`).

`composables/useStudioData.ts` is the other half: every backend fetch, each behind an exported loader so
importing the module does no I/O. Pure vocabulary (kinds, port kinds, glyphs, the planner and model-role
lists) is in `workspace/model.ts` with no Vue and no fetch, so both the reactive half and the specification-to-graph
mapping can build on it without pulling a store into a unit test. `workspace/graph.ts` maps the backend's
stored-spec DTO onto nodes and edges, and classifies a type by what the specification does with it: a framework
type some step reads and no step produces is the run's **entry** node, while one a step outputs —
`BackgroundMessage` as a goal's output, the common case — is an ordinary type node carrying an
*embabel framework* origin line. The same rule runs across a multi-agent specification's members. `workspace/keys.ts`
is the one shared keyboard guard — a letter typed into a field is text, not a shortcut.

New components: `FlowCanvas.vue` (Vue Flow plus the floating chrome), `FlowNodeCard.vue` (a node drawn
as a card), `FlowInspector.vue`, `SimplifiedPanel.vue`, `RunQueuePopover.vue`, `ShortcutsMenu.vue`,
`FileToolbar.vue`, and `PaneSurface.vue` below.

## Deep links still work

`router.ts` keeps all fourteen routes, and `meta.canvas` marks exactly two of them — `/` and `/process`.
A matched route that is **not** marked canvas is a pane, and `PaneSurface.vue` floats that pane over the
canvas inside the same shell: the header and status bar stay the shell's, the pane scrolls in its own
body, and Escape or the close button returns to the canvas. On the canvas routes the surface element is
absent from the DOM entirely, so `/` is the canvas with nothing layered over it. Panes are still rooted in
`<q-page>`, which needs a `QLayout`/`QPageContainer` above it to render anything, so the surface supplies
that pair in `container` mode — layout inside the box rather than coupled to the window.

## CSS order is load-bearing

Three files, and the order cannot be shuffled. `assets/tokens.css` (design tokens plus the classes the
canvas and simplified view render) is **@imported by** `global.css`, which means the rules hoist *above*
`global.css`'s own rules — so anything that must outrank a global retune does not belong there. That is
`assets/shell.css`, which `main.ts` imports last: shell, canvas and inspector chrome plus the Quasar
retunes. Two conventions the sheet took over from the prototype, and now carries itself: the frame rules
are prefixed with the root class `App.vue` carries — `.frame`, named for what it is, since the sheet names
its regions `shell`/`rail`/`panel`/`surface` — and the rest is unscoped global CSS, because a canvas pane
adopts the token sheet without the shell. What the sheets carry — one deep-space palette and one
button taxonomy, five roles with one class each, every close landing on `q-btn color="negative"` — is
recorded, quoted from these two sheets, in `docs/architecture/studio-ui-design-language.md`.

Dark mode has one switch: `main.ts` boots Quasar with `config.dark = true`. Toggling the `body--dark`
class by hand leaves `$q.dark.isActive` false, so every Quasar component keeps its compiled light colors
while the page background goes dark. `index.html`'s body class only prevents a flash before mount.

## Live data, honestly accounted

What the dev box actually serves shapes the UI:

| Endpoint | Supplies | State on a dev box |
| --- | --- | --- |
| `GET /api/store/specs` | the header's specification picker (spec kind), the open menu and the welcome dialog; the graph the canvas draws still loads via `/api/store/agent-specs/{name}` | real |
| `POST /api/simulate` | runs of the specification on screen — step statuses, durations, excerpts | real |
| `POST /api/run` | a goal over a configured `folder:`/`git:` source | real when a source is configured |
| `GET /api/sources` | the source URI `/api/run` needs | empty until one is configured |
| `GET /api/skills` | published skills, see [[studio-process-workspace]] | empty unless `EMBABEL_SMITH_STUDIO_SKILLS_DIR` is set |
| `POST /api/trust` | checks one named tier; it enumerates none | the canvas keeps its own tier list |

Nothing fabricates numbers. No DTO carries token or cost counts, so the UI omits them rather than
inventing them — the cast at the mapping boundary exists only to let omitted fields through the type
checker. A loader that fails records the reason in one shared `liveError` ref, so the UI shows an honest
empty state instead of a stale fixture. Running requires either a stored specification or a configured source with
an exported goal; with neither, the run says so.

Related: [[embabel-smith-studio-web]], [[studio-process-workspace]], [[studio-compose-editor]].
