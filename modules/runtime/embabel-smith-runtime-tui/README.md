# embabel-smith-runtime-tui

The product's terminal-UI surface: a full-screen rich TUI that puts the same goals the other
surfaces run in front of a person at the terminal, built on
[Tamboui](https://github.com/tamboui/tamboui) — its fluent retained-mode toolkit layer over
its JLine 3 backend, pinned to GA 0.7.0 by the
root POM's `tamboui-bom` import. It is the fourth sibling over the engine: the module depends
on `embabel-smith-runtime-common` and runs it in-process, so the runtime stays surfaceless, and the
runs it drives go through the same `AgentSpecRunService` the shell and web surfaces wire. There
is no web layer and no port; the launcher pins `spring.main.web-application-type` to `none` as
a system property before the builder runs, and `TuiBootsWithoutAWebLayerIT` proves the booted
context holds no `WebServer`.

```bash
./mvnw -q install -DskipTests -pl modules/runtime/embabel-smith-runtime-tui -am
java --enable-native-access=ALL-UNNAMED -jar modules/runtime/embabel-smith-runtime-tui/target/embabel-smith-runtime-tui-<version>-exec.jar
```

The platform needs no model endpoint to boot — `application.yml` feeds the unconfigured
providers inert but well-formed placeholders, the way the runtime's and the shell's do — so
the surface comes up offline and lists its goals; a real goal needs a live endpoint (see
Configuration).

## The screens

The surface opens on the source's runnable goals — retired packs excluded, and the run's own
tier gate mirrored source-wide: a single pack whose tool groups the tier forbids refuses every
run of the source, so no goal is offered. Each offered goal carries whether its steps consume
user input, which is what the input form collects.

| Screen | Keys | What it shows |
| --- | --- | --- |
| Goals | `up`/`down` select, `Enter` open, `q` quit | the source's runnable goals |
| Input | type the input, `Enter` run, `Esc` back | the goal's name and its prompt; a goal that needs input is refused until the form is filled |
| Run | `h` history, `Enter`/`Esc` back, `q` quit | liveness while the run is in flight, then the outcome — success or failure, the output or the error, the ingest's notes, and whether a trace was recorded |
| History | `up`/`down` select, `Enter` view, `Esc` back, `q` quit | the session's runs, oldest first; viewing one returns to the run screen |

`Ctrl+C` quits from every screen; on the input screen `q` is text, not quit.

## The run is off the render thread

A submitted run executes on a single-threaded daemon executor while the render loop keeps
drawing, so the interface stays responsive through the whole of a run. The engine's run is
completion-based and reports no per-step progress, so the surface invents none: the run screen
shows liveness while the run is in flight and the result once it completes, and a run in
flight holds the screen — there is no cancellation seam and nothing to navigate through
mid-run. The session's state — screens, selection, the in-flight run, the history — lives in
plain Java (`TuiSession`), terminal-free, which is what lets the whole behavior be unit-tested
without a terminal; the screens themselves are drawn through Tamboui's toolkit and verified
headlessly by rendering them into a buffer.

## Configuration

The source and the tier are environment-driven, beside the model endpoint:

| Variable | Property | Purpose |
| --- | --- | --- |
| `EMBABEL_SMITH_TUI_SOURCE` | `embabel-smith.tui.source` | spec source URI, `folder:<path>` or `git:<url>[@ref]`. Defaults to `folder:./agent-specs`, resolved against the working directory — launch from the repository root, or point it at the folder whose immediate subdirectories are the packs |
| `EMBABEL_SMITH_TUI_TRUST_TIER` | `embabel-smith.tui.trust-tier` | `STANDARD` or `HIGH`, case-insensitive; defaults to `HIGH`, because the gate is source-wide — sibling packs in the same folder block the whole run under `STANDARD`, even when the pack the surface runs declares no tool groups |
| `OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`, `OPENAI_CUSTOM_MODELS` | the platform's model providers | the OpenAI-compatible endpoint, its key and the model list |
| `EMBABEL_MODELS_DEFAULT_LLM` | `embabel.models.default-llm` | the model the action bodies use |

The goals are listed once, when the surface starts; a source that cannot be read fails the
boot naming the source, rather than an empty list.

## Traces and logs

Traces land at the shared default — `~/.embabel-smith/traces/runs.jsonl` — because
`TuiRunConfiguration` produces the run service with no trace directory, the way the shell
surface's does: a run's evidence should outlive the module directory it ran from, and the
studio's run list reads the same file. Logging stays off the console entirely:
`logback-spring.xml` routes every log line to `~/.embabel-smith/logs/embabel-smith-tui.log`,
and the engine's own posture announcements — which go to `System.err` directly — are
redirected to a file beside it for the life of the UI, because Tamboui renders in the
terminal and a second writer on the console would corrupt the screen.

## What the surface deliberately is not

It renders no presentation: a pack's `a2ui.yml` declaration is the browser surface's concern,
and the TUI draws the goal's output as text. It carries no streaming surface and no
cancellation — a run is submitted, holds the screen, and shows when it completes. It resumes
no finished run: the history is the session's own, in memory, and ends with the process. The
module declares no `native` opt-in and no container image; the TUI is the `-exec` jar above,
built by the same `repackage`-with-classifier pattern the shell surface uses.
