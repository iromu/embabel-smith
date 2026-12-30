# builder-common

The builder machinery as a library: it turns a natural-language description into a published,
validated capability — generate both candidates, eval and bounded refine, security gate, lifecycle
stamp, publish. It is a library, not an application: it ships no launcher and serves nothing
itself.

Two consumers host it. [`builder-cli`](../builder-cli/README.md) exposes it as the picocli
`embabel-smith` CLI and builds the native binary; the studio hosts the pipeline and the
self-improvement loop in-process. Both run the same stages — the library is the one place a stage
is implemented.

The pipeline, the two candidates, the output targets and the publish semantics:
[`docs/architecture/builder.md`](../../../docs/architecture/builder.md), with the CLI's usage in
the builder-cli README.

The six AgentSpec specs the builder ships live under `src/main/resources/specs/`, and the
self-improvement loop's surface is their source tree (`improve/BuilderAgentSpecSurface`), never the
built copy — the loop edits the specs in place, and the next build would recopy it.
