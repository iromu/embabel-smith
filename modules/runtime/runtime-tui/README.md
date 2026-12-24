# runtime-tui

The product's terminal-UI surface: a full-screen rich TUI that puts the same goals the other
surfaces run in front of a person at the terminal, built on
[Tamboui](https://github.com/tamboui/tamboui) — its fluent retained-mode toolkit layer over
its JLine 3 backend, pinned to GA 0.7.0 by the
root POM's `tamboui-bom` import. It is the fourth sibling over the engine: the module depends
on the runtime's `runtime-common` module and runs it in-process, so the runtime stays surfaceless, and the
runs it drives go through the same `AgentSpecRunService` the shell and web surfaces wire. There
is no web layer and no port; the launcher pins `spring.main.web-application-type` to `none` as
a system property before the builder runs, and `TuiBootsWithoutAWebLayerIT` proves the booted
context holds no `WebServer`.

```bash
./mvnw -q install -DskipTests -DskipITs -pl modules/runtime/runtime-tui -am
java --enable-native-access=ALL-UNNAMED -jar modules/runtime/runtime-tui/target/runtime-tui-<version>-exec.jar
```

The platform needs no model endpoint to boot — `application.yml` feeds the unconfigured
providers inert but well-formed placeholders, the way the runtime's and the shell's do — so
the surface comes up offline and offers its goals through `/`; a real run needs a live endpoint
(see Configuration).

## The chat

One chat view: a transcript of turns over a pinned composer. The source's runnable goals are
offered through `/` — retired packs excluded, and the run's own tier gate mirrored source-wide:
a single pack whose tool groups the tier forbids refuses every run of the source, so no goal is
offered. Each offered goal carries whether its steps consume user input, which is what the
composer's gate enforces: a goal that needs input is refused until it is filled.

| Key | What it does |
| --- | --- |
| `/` | Offers the goal names under whatever follows the slash; `up`/`down` select, `Enter` accepts, `Esc` clears |
| `Enter` | Submits the composer — a run starts only with a goal picked and the input its goal needs |
| `up`/`down`, `PgUp`/`PgDn` | Scroll the transcript over whole blocks — a turn's heading and each of its fields |
| `Tab`/`Shift+Tab` | Move focus across the response's collapsible fields, in turn order |
| `Ctrl+E` | Expand or collapse the focused field |
| `Esc` | Clear the composer |
| `Ctrl+C` | Quit |

The transcript is the session's history: turns accumulate, oldest first, a completed turn lands
in place of its pending message and pins itself into view, and the process ends them.

## The declared response

When the pack's `a2ui.yml` declares a `response` mapping, a completed turn reads the result
through it instead of drawing the raw output: each declared field draws as its widget, in the
declared order — `text` as a labelled line, `code` as a text area, `graph` as a chart inferred
from the rows exactly as the browser surface infers it. The readings diverge only where the
terminal has no widget for the browser's: a pie degrades to bars, and rows carrying no numeric
column degrade to their text form. A collapsible `code` field draws as one summary line while
closed — the focused one carries the primary colour — and `Ctrl+E` expands it. The fields sit in
the transcript as whole scrollable blocks, the offset living in the session the way every other
piece of session state does; a new run starts every field closed. A run whose output the mapping
does not name falls back to the raw text.

## The run is off the render thread

A submitted run executes on a single-threaded daemon executor while the render loop keeps
drawing, so the chat stays responsive through the whole of a run. The engine's run is
completion-based and reports no per-step progress, so the surface invents none: the turn holds a
pending assistant message while the run is in flight and the result lands in it once it
completes, and a run in flight refuses the next submit — there is no cancellation seam. The
session's state — the transcript, the scroll and field-focus offsets, the slash selection, the
in-flight run — lives in plain Java (`TuiSession`), terminal-free, which is what lets the whole
behavior be unit-tested without a terminal; the view itself is drawn through Tamboui's toolkit
and verified headlessly by rendering it into a buffer.

## Configuration

The source and the tier are environment-driven, beside the model endpoint:

| Variable | Property | Purpose |
| --- | --- | --- |
| `EMBABEL_SMITH_SOURCE` | `embabel-smith.source` | spec source URI, `folder:<path>` or `git:<url>[#ref]`. Defaults to `folder:./agent-specs`, resolved against the working directory — launch from the repository root, or point it at the folder whose immediate subdirectories are the packs |
| `EMBABEL_SMITH_TRUST_TIER` | `embabel-smith.trust-tier` | `STANDARD` or `HIGH`, case-insensitive; defaults to `HIGH`, because the gate is source-wide — sibling packs in the same folder block the whole run under `STANDARD`, even when the pack the surface runs declares no tool groups |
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

It reads the response mapping and no flow: a pack's presentation flow and bindings are the
browser surface's concern, and the TUI draws the declared response fields, falling back to the
goal's output as text. It carries no streaming surface and no
cancellation — a run is submitted as a pending turn, refuses the next submit, and lands in the
transcript when it completes. It resumes no finished run: the transcript is the session's own
history, in memory, and ends with the process. The module declares no `native` opt-in and no
container image; the TUI is the `-exec` jar above, built by the same `repackage`-with-classifier
pattern the shell surface uses.
