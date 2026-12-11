---
title: "The TUI surface"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/runtime/embabel-smith-runtime-tui/src/main/java/org/iromu/embabel/smith/tui/EmbabelSmithTuiApplication.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiSurface.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiSession.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiGoalListing.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiKeyHandler.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiRunExecutor.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiRunConfiguration.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/main/java/org/iromu/embabel/smith/tui/TuiTheme.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/main/resources/application.yml"
  - "modules/runtime/embabel-smith-runtime-tui/src/main/resources/logback-spring.xml"
  - "modules/runtime/embabel-smith-runtime-tui/pom.xml"
  - "modules/runtime/embabel-smith-runtime-tui/README.md"
  - "modules/runtime/embabel-smith-runtime-tui/src/test/java/org/iromu/embabel/smith/tui/TuiBootsWithoutAWebLayerIT.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/test/java/org/iromu/embabel/smith/tui/TuiGoalListingTest.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/test/java/org/iromu/embabel/smith/tui/TuiRenderTest.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/test/java/org/iromu/embabel/smith/tui/TuiRunExecutorTest.java"
  - "modules/runtime/embabel-smith-runtime-tui/src/test/java/org/iromu/embabel/smith/tui/TuiSessionTest.java"
  - "embabel-smith-common/src/main/java/org/iromu/embabel/smith/common/theme/SmithPalette.java"
  - "modules/runtime/embabel-smith-runtime-common/src/main/java/org/iromu/embabel/smith/runtime/AgentSpecRunService.java"
  - "Makefile"
updated_at: "2026-12-11"
---

# The TUI surface

`modules/runtime/embabel-smith-runtime-tui` is the product's terminal-UI surface: a full-screen rich TUI that puts
the same goals the other surfaces run in front of a person at the terminal, built on
[Tamboui](https://github.com/tamboui/tamboui) — its fluent retained-mode toolkit layer over its JLine 3
backend, pinned to GA 0.7.0 by the root POM's `tamboui-bom` import (`pom.xml:38`, `:376-378`). It is the
fourth sibling over the engine: the module depends on `embabel-smith-runtime-common` and runs it in-process, so
the runtime stays surfaceless, and the runs it drives go through the same `AgentSpecRunService` the
shell and web surfaces wire ([[cli-surface]], [[a2ui-surface]], [[runtime-run]]). There is no web layer
and no port. The module's own `README.md` is the terminal-facing map of all of it: the screens, the run
thread, configuration, where traces and logs go, and what the surface deliberately is not.

## How you run it

`make run-tui` installs the module and runs the `-exec` jar
(`Makefile:116-118`). The jar is the artifact: the module declares the same `repackage`-with-classifier
pattern the shell surface uses and **no `native` opt-in and no container image** — unlike the a2ui
sibling, nothing builds this module into a binary ([[native-binary]] covers why that opt-in exists where
it does). The `java` line rides `--enable-native-access=ALL-UNNAMED`: both terminal surfaces drive
JLine, whose FFM terminal provider draws the JEP 472 warning on JDK 25 without it, and the flag rides
per-command rather than through a global `JDK_JAVA_OPTIONS`, which would add a "Picked up" note to every
java and Maven call (`Makefile:113-115`).

The launcher refuses a process with no attached console before Spring starts: a TUI can neither draw to
nor read keys from pipes, so an IDE Run console or piped stdio gets a message naming both routes and
exit 1 (`EmbabelSmithTuiApplication:18-26`). What does start boots with
`spring.main.web-application-type` pinned to `none` as a **system property** — it outranks every config
file a jar on the classpath might ship (`:28`) — and `TuiBootsWithoutAWebLayerIT` proves the booted
context holds no `WebServer` and holds the run service and the surface. Its `application.yml` decides
three things, the way the shell's does: the spec source (`embabel-smith.tui.source`, default
`folder:./agent-specs` — a `folder:` source resolves against the process's working directory, so the
committed default reads the packs only from a repo-root CWD), the tier every run executes under
(`embabel-smith.tui.trust-tier`, default **HIGH** — because the tier gate is source-wide, sibling packs
in the same folder such as `shell-runner`'s shell block the whole source under STANDARD even when the
pack being run declares no tool groups), and inert but well-formed model placeholders so the platform
boots with no endpoint: the surface comes up offline and lists its goals; a real goal needs a live
endpoint. The goals are listed **once**, when the surface starts, and a source that cannot be read fails
the boot naming the source rather than offering an empty list (`TuiGoalListingTest`).

## The screens

The surface opens on the source's runnable goals. Each offered goal carries whether its steps consume
user input, which is what the input form collects.

| Screen | Keys | What it shows |
| --- | --- | --- |
| Goals | `up`/`down` select, `Enter` open, `q` quit | the source's runnable goals |
| Input | type the input, `Enter` run, `Esc` back | the goal's name and its prompt; a goal that needs input is refused until the form is filled |
| Run | `h` history, `Enter`/`Esc` back, `q` quit | liveness while the run is in flight, then the outcome — success or failure, the output or the error, the ingest's notes, and whether a trace was recorded |
| History | `up`/`down` select, `Enter` view, `Esc` back, `q` quit | the session's runs, oldest first; viewing one returns to the run screen |

`Ctrl+C` quits from every screen (`TuiKeyHandler` routes `isCtrlC` to the quit action); on the input
screen `q` is text, not quit. The listing mirrors the run's own admission checks: retired packs are
excluded, and the tier gate is source-wide — one tier-refused pack refuses every run of the source, so
no goal is offered (`TuiGoalListing:21-22`). `TuiGoalListingTest` pins all three shapes against real
folders: a retired pack is not offered while a healthy pack is; a tier-refused pack means no goals are
offered while the same source offers them under HIGH; an unreadable source raises naming it.

## The run is off the render thread

A submitted run executes on a **single-threaded daemon executor** while the render loop keeps drawing,
so the interface stays responsive through the whole of a run (`TuiRunExecutor:24-29`; a GOAP run makes
model calls and can take tens of seconds). The submission carries a **null planner** — the surface
offers no planner override; the pack's manifest decides (`:31-34`). The engine's run is completion-based
and reports no per-step progress, so the surface invents none: the run screen shows liveness while the
run is in flight and the result once it completes, and a run in flight holds the screen — there is no
cancellation seam and nothing to navigate through mid-run. The session's state — screens, selection,
the in-flight run, the history — lives in plain Java (`TuiSession`, "free of terminal types so the
screens test without a terminal"), which is what lets the whole behavior be unit-tested without a
terminal (`TuiSessionTest`); the screens themselves are drawn through Tamboui's toolkit and verified
headlessly by rendering them into a buffer (`TuiRenderTest` compares each screen whole against a
golden fixture under `src/test/resources/golden/` — the goal, input, form-error, outcome and
welcome-banner screens at a fixed canvas).

## Configuration

The source and the tier are environment-driven (`EMBABEL_SMITH_TUI_SOURCE` → `embabel-smith.tui.source`,
`EMBABEL_SMITH_TUI_TRUST_TIER` → `embabel-smith.tui.trust-tier`, `STANDARD` or `HIGH`,
case-insensitive), beside the model endpoint (`OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`,
`OPENAI_CUSTOM_MODELS`, `EMBABEL_MODELS_DEFAULT_LLM`) — the full table is the module README's. The
surface also carries a theme that is not in the file: `TuiTheme` (prefix `embabel-smith.tui.theme`,
`:18-19`) is a configuration record — the palette and the welcome banner, each key defaulting to the
deep-space palette `embabel-smith-common`'s `SmithPalette` holds, the same one the A2UI surface mirrors
and the studio frontend's `tokens.css` defines; the banner defaults are "Embabel Smith" and "the agent-
spec engine, from the terminal" (`:32-33`).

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

It renders no presentation: a pack's `a2ui.yml` declaration is the browser surface's concern, and the
TUI draws the goal's output as text ([[a2ui-surface]]). It carries no streaming surface and no
cancellation — a run is submitted, holds the screen, and shows when it completes. It resumes no
finished run: the history is the session's own, in memory, and ends with the process. And it is not a
binary or an image — the `-exec` jar is the product, built by the same `repackage`-with-classifier
pattern the shell surface uses.

See [[cli-surface]], [[a2ui-surface]], [[a2a-endpoint]] and [[build-tooling]].
