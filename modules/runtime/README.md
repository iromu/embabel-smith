# runtime/

The no-code execution engine and its served surfaces. `runtime-common` is the engine: it ingests
agent specs from a source, deploys their step definitions, plans without a model, executes, and
writes a JSONL trace. It is a library, not an application — it ships no launcher and serves
nothing itself.

Every served surface is a sibling module that depends on `runtime-common` and runs the engine
in-process — the A2A endpoint, the browser page, the shell REPL, the full-screen TUI, the MS Teams
surface and the CopilotKit chat each name it as a dependency and drive the same gated
`AgentSpecRunService`, so
the tier gate, the lifecycle exclusion and the trace bind a run of any surface exactly. The
runtime tree also reaches sideways into the `skills` family: `runtime-common` depends on the two
in-JVM script engines for the scripts a `skills` reference publishes.

## What the POM enforces

`maven-enforcer-plugin` runs `ban-runtime-builder-dependency` across the family: every module
below bans `org.iromu.embabel.smith.builder:*`. The runtime tree stays a sibling of the builder —
the two never depend on each other, in either direction — and the ban is scoped here rather than
in `modules/` because the studio's builder edge is legitimate. Each surface depends on
`runtime-common`, so reactor order places the surfaces behind the engine they host.

## Modules

| Module | What it is | Its own page | The detail |
| --- | --- | --- | --- |
| `runtime-common` | the engine itself: ingest a source, deploy its step definitions, plan, execute, write a JSONL trace | [README](runtime-common/README.md) | [`docs/architecture/runtime.md`](../../docs/architecture/runtime.md) |
| `runtime-a2a` | the served surface: runs the engine in-process behind a servlet host and serves the runs it performs over A2A 0.3 at `/a2a` and over the platform's own webmvc endpoints; a long-lived web application whose launcher sets `embabel-smith.a2a.enabled` | [README](runtime-a2a/README.md) | [`docs/architecture/runtime.md`](../../docs/architecture/runtime.md) §Served surface |
| `runtime-a2ui` | the browser surface: runs the engine in-process and renders a run of any installed spec as a generated UI, from one origin — no cross-origin grant, no second service | [README](runtime-a2ui/README.md) | [`docs/architecture/runtime.md`](../../docs/architecture/runtime.md) §A2UI surface |
| `runtime-cli` | the terminal surface: a Spring Shell REPL over the same engine — bare text routes itself to the goal that fits, with `run` and `goals` commands beside it; no web layer, binds no port | [README](runtime-cli/README.md) | [`docs/architecture/modules.md`](../../docs/architecture/modules.md) §Module map |
| `runtime-tui` | the full-screen terminal surface: the same goals in a Tamboui TUI over the same engine; no web layer, binds no port | [README](runtime-tui/README.md) | [`docs/architecture/modules.md`](../../docs/architecture/modules.md) §Module map |
| `runtime-msteams` | the MS Teams surface: runs the engine in-process and serves its runs to Microsoft Teams as Bot Framework activities at a single `POST /api/messages` endpoint — a message activity becomes a run of `AgentSpecRunService` and its report rides back as text or an Adaptive Card 1.5 attachment | [README](runtime-msteams/README.md) | [`docs/architecture/runtime.md`](../../docs/architecture/runtime.md) §MS Teams surface |
| `runtime-copilotkit` | the chat surface: a Vue chat plus the `/api/copilotkit` endpoint surface the `@copilotkit/vue` client speaks, from one process running the engine in-process; a spec that declares a presentation answers with its widget, a spec that declares none with the engine's text reply | [README](runtime-copilotkit/README.md) | [`docs/concepts/presentation-declaration.md`](../../docs/concepts/presentation-declaration.md) |
