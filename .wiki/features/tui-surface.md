---
title: "The TUI surface"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/runtime/runtime-tui/src/main/java/org/iromu/embabel/smith/tui/EmbabelSmithTuiApplication.java"
  - "modules/runtime/runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiSurface.java"
  - "modules/runtime/runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiSession.java"
  - "modules/runtime/runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiGoalListing.java"
  - "modules/runtime/runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiKeyHandler.java"
  - "modules/runtime/runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiRunExecutor.java"
  - "modules/runtime/runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiRunConfiguration.java"
  - "modules/runtime/runtime-tui/src/main/java/org/iromu/embabel/smith/tui/ResponseRenderer.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/theme/EmbabelSmithTheme.java"
  - "modules/runtime/runtime-tui/src/test/resources/golden/chat-empty.txt"
  - "modules/runtime/runtime-tui/src/test/resources/golden/chat-response.txt"
  - "modules/runtime/runtime-tui/src/test/resources/golden/chat-slash.txt"
  - "modules/runtime/runtime-tui/src/test/resources/golden/chat-forge.txt"
  - "modules/runtime/runtime-tui/src/main/resources/application.yml"
  - "modules/runtime/runtime-tui/src/main/resources/logback-spring.xml"
  - "modules/runtime/runtime-tui/pom.xml"
  - "modules/runtime/runtime-tui/README.md"
  - "modules/runtime/runtime-tui/src/test/java/org/iromu/embabel/smith/tui/TuiBootsWithoutAWebLayerIT.java"
  - "modules/runtime/runtime-tui/src/test/java/org/iromu/embabel/smith/tui/TuiGoalListingTest.java"
  - "modules/runtime/runtime-tui/src/test/java/org/iromu/embabel/smith/tui/TuiRenderTest.java"
  - "modules/runtime/runtime-tui/src/test/java/org/iromu/embabel/smith/tui/TuiRunExecutorTest.java"
  - "modules/runtime/runtime-tui/src/test/java/org/iromu/embabel/smith/tui/TuiSessionTest.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/AgentSpecRunService.java"
  - "agent-specs/auto-ontology/a2ui.yml"
  - "Makefile"
updated_at: "2026-12-21"
---

# The TUI surface

`modules/runtime/runtime-tui` is the product's terminal-UI surface: a full-screen rich TUI that puts
the same goals the other surfaces run in front of a person at the terminal, built on
[Tamboui](https://github.com/tamboui/tamboui) — its fluent retained-mode toolkit layer over its JLine 3
backend, pinned to GA 0.7.0 by the root POM's `tamboui-bom` import (`pom.xml:39`, `:428-430`). It is the
fourth sibling over the engine: the module depends on runtime's `runtime-common` module and runs it in-process, so
the runtime stays surfaceless, and the runs it drives go through the same `AgentSpecRunService` the
shell and web surfaces wire ([[cli-surface]], [[a2ui-surface]], [[runtime-run]]). There is no web layer
and no port. The module's own `README.md` is the terminal-facing map of all of it: the chat, the run
thread, configuration, where traces and logs go, and what the surface deliberately is not.

## How you run it

`make run-tui` installs the module and runs the `-exec` jar
(`Makefile:118-120`). The jar is the artifact: the module declares the same `repackage`-with-classifier
pattern the shell surface uses and **no `native` opt-in and no container image** — unlike the a2ui
sibling, nothing builds this module into a binary ([[native-binary]] covers why that opt-in exists where
it does). The `java` line rides `--enable-native-access=ALL-UNNAMED`: both terminal surfaces drive
JLine, whose FFM terminal provider draws the JEP 472 warning on JDK 25 without it, and the flag rides
per-command rather than through a global `JDK_JAVA_OPTIONS`, which would add a "Picked up" note to every
java and Maven call (`Makefile:115-117`).

The launcher refuses a process with no attached console before Spring starts: a TUI can neither draw to
nor read keys from pipes, so an IDE Run console or piped stdio gets a message naming both routes and
exit 1 (`EmbabelSmithTuiApplication:18-26`). What does start boots with
`spring.main.web-application-type` pinned to `none` as a **system property** — it outranks every config
file a jar on the classpath might ship (`:28`) — and `TuiBootsWithoutAWebLayerIT` proves the booted
context holds no `WebServer` and holds the run service and the surface. Its `application.yml` decides
three things, the way the shell's does: the spec source (`embabel-smith.source`, default
`folder:./agent-specs` — a `folder:` source resolves against the process's working directory, so the
committed default reads the specifications only from a repo-root CWD), the tier every run executes under
(`embabel-smith.trust-tier`, default **HIGH** — because the tier gate is source-wide, sibling specifications
in the same folder such as `shell-runner`'s shell block the whole source under STANDARD even when the
specification being run declares no tool groups), and inert but well-formed model placeholders so the platform
boots with no endpoint: the surface comes up offline and lists its goals; a real goal needs a live
endpoint. The goals are listed **once**, when the surface starts, and a source that cannot be read fails
the boot naming the source rather than offering an empty list (`TuiGoalListingTest`).

## The chat

One view: a transcript of turns over a pinned composer — the goals, input, run and history screens
retired into it. Goals are picked through `/`: the menu autocompletes the goal names under whatever
follows the slash, `up`/`down` select, `Enter` accepts, `Esc` clears, and the header names the picked
goal or reads "no goal — type / to pick" while none is (`TuiSurface`). The listing behind the menu
mirrors the run's own admission checks: retired specifications are excluded, and the tier gate is source-wide —
one tier-refused specification refuses every run of the source, so no goal is offered
(`TuiGoalListing:21-22`). Each offered goal carries whether its steps consume user input, which the
composer's gate enforces.

| Key | What it does |
| --- | --- |
| `/` | opens the goal menu; `up`/`down` select, `Enter` accepts, `Esc` clears |
| `Enter` | submits the composer — a run starts only with a goal picked and the input its goal needs |
| `up`/`down`, `PgUp`/`PgDn` | scroll the transcript by whole blocks — a turn's heading, then each of its fields |
| `Tab`/`Shift+Tab` | move focus across the response's collapsible fields, in turn order |
| `Ctrl+E` | expand or collapse the focused field |
| `Esc` | clears the composer |
| `Ctrl+C` | quits from anywhere (`TuiKeyHandler` routes `isCtrlC` to the quit action) |

The transcript is the session's history: turns accumulate oldest-first, a completed turn lands in
place of its pending assistant message, and there is no history screen to return to. `TuiSessionTest`
pins the submission gates — an in-flight run, an unpicked goal, a missing input — each refusing with
a message that names itself and starting nothing, plus the pending-turn landing, the scroll clamps,
the slash menu and the field focus, without a terminal.

## The run is off the render thread

A submitted run executes on a **single-threaded daemon executor** while the render loop keeps drawing,
so the chat stays responsive through the whole of a run (`TuiRunExecutor:24-29`; a GOAP run makes
model calls and can take tens of seconds). The submission carries a **null planner** — the surface
offers no planner override; the specification's manifest decides (`:31-34`). The engine's run is completion-based
and reports no per-step progress, so the surface invents none: the turn holds a pending assistant
message while the run is in flight, the result lands in its place on completion, and the next submit
is refused while the run lasts — there is no cancellation seam. The session's state — the transcript,
the scroll and field-focus offsets, the slash selection, the in-flight run — lives in plain Java
(`TuiSession`, "free of terminal types so the chat test without a terminal"), which is what lets the
whole behavior be unit-tested without a terminal; the view itself is drawn through Tamboui's toolkit
and verified headlessly by rendering it into a buffer (`TuiRenderTest` compares the view whole
against the four golden fixtures under `src/test/resources/golden/` — the empty chat, a completed
response turn, the open slash menu, and a configured theme — at a fixed 80×24 canvas).

## A declared response renders as widgets, degraded to what the terminal has

A specification's `a2ui.yml` `response` mapping is no longer the browser surface's alone: `ResponseRenderer`
reads the same declaration the [[a2ui-surface]] renders, with the same chart inference (temporal
labels draw line, a single series ≤12 rows draws pie, otherwise bar). Where the terminal has no
widget for it, the reading degrades rather than disappears: `text` draws as a labelled line, `code`
as a bordered text area — a collapsible one starts closed at its `▸ label` summary line, `Tab` moves
focus across the fields and `Ctrl+E` expands the focused one — and `graph` as a Tamboui chart at
fixed height with **data-derived axis bounds** (Tamboui's axes never auto-scale); a pie draws as
bars — `GraphType` is only scatter/line/bar — and rows with nothing numeric degrade to text lines.
When nothing is renderable — a failed run, no declaration, no object output — the renderer returns
null and `TuiSurface` falls back to printing the plain output or error text, so an undeclared specification
chats exactly as before. The completed turn is pinned by the `chat-response.txt` golden (the
auto-ontology fixture's eight fields: labelled lines, `▸ Sql` collapsed, `Rows` as the bars its rows
infer).

## Configuration

The source and the tier are environment-driven (`EMBABEL_SMITH_SOURCE` → `embabel-smith.source`,
`EMBABEL_SMITH_TRUST_TIER` → `embabel-smith.trust-tier`, `STANDARD` or `HIGH`,
case-insensitive), beside the model endpoint (`OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`,
`OPENAI_CUSTOM_MODELS`, `EMBABEL_MODELS_DEFAULT_LLM`) — the full table is the module README's.
The boot also binds the skills folder — `EMBABEL_SMITH_SKILLS_DIR` → `embabel-smith.skills-dir`,
default `classpath:skills` — and `TuiRunConfiguration` hands it to the run service, so every run's
steps are offered the runtime's skills (15c282a0). The
theme is no longer this module's: `runtime-common`'s shared `EmbabelSmithTheme` record (prefix
`embabel-smith.theme`) carries the palette and the welcome banner for every surface that draws,
each key defaulting to the deep-space palette the `deepSpace()` factory holds; the surface takes the
theme as a record component rather than declaring its own keys.

## Traces and logs

Traces land at the shared default — `~/.embabel-smith/traces/runs.jsonl` — because
`TuiRunConfiguration` produces the run service with no trace directory, the way the shell surface's
does: a run's evidence should outlive the module directory it ran from, and the studio's run list reads
the same file (`AgentSpecRunService`'s no-trace-directory constructor takes the default store).
`TuiRunExecutorTest` pins the append against a real store in a temp dir. Logging stays off the console
entirely: `logback-spring.xml` carries **no console appender** — Tamboui owns the screen — and routes
every log line to `~/.embabel-smith/logs/embabel-smith-tui.log` with a size-and-time rolling policy;
the engine's own posture announcements, which go to `System.err` directly, are redirected to a file
beside it for the life of the UI, because a second writer on the console would corrupt the screen.

## What the surface deliberately is not

It renders the declaration only as far as the terminal allows — no interactive chart, no syntax
grammar for SQL, no pie ([[a2ui-surface]] is the surface for the full widget set). It carries no
streaming surface and no cancellation — a run is submitted as a pending turn, refuses the next submit
while it lasts, and lands in the transcript when it completes. It resumes no finished run: the
transcript is the session's own history, in memory, and ends with the process. And it is not a binary
or an image — the `-exec` jar is the product, built by the same `repackage`-with-classifier pattern
the shell surface uses.

See [[cli-surface]], [[a2ui-surface]], [[a2a-endpoint]] and [[build-tooling]].
