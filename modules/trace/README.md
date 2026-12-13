# trace

The run-trace contract: `TraceRecord`, one immutable record per run, and `TraceStore`, the
append/read contract. Pure Java with no dependencies at all — no Jackson, no Spring, no
Embabel.

The builder and the runtime are sibling modules that never depend on each other
([ADR 0002](../../docs/decisions/0002-runtime-is-independent-of-the-builder.md)), and the
studio depends on both. When all three need the same trace type, the type moves down into
this module rather than becoming an edge between the siblings: the runtime appends, the
studio persists and serves, and the builder's improvement loop reads — the three meet at
one shape instead of agreeing on three.

## The contract

Two types and nothing else:

- `TraceRecord` — one record per run: `runId`, `timestamp`, `source` (a `SourceRef`: uri,
  ref, resolvedAt), `pack` (a `PackRef`: name, contentHash), `goal`, `input`, `planner`,
  `trustTier`, `steps` (one `StepRecord` per executed action: name, status, durationMs,
  outputExcerpt), `success`, `error`, `outputExcerpt`.
- `TraceStore` — `append(TraceRecord)` in completion order, and `read()` returning a
  `ReadResult` of the records plus warnings. The warnings are the corrupt-line warnings,
  empty for non-file stores.

The full field semantics — what each field holds, when it is null, how the excerpts are
truncated — are owned by the
[runtime-common README](../runtime/runtime-common/README.md) §Trace schema, beside the
recorder that produces them. This module defines the shape; the runtime defines what
goes into it.

## Who depends on it

| Module | What it does with the contract |
|---|---|
| `runtime-common` | The engine appends one record per run (`AgentSpecRunService`); the JSONL implementation lives here — see below. |
| `builder-common` | The improvement loop (`improve/`) judges runs from their `TraceRecord`s; the `traces` tool group serves a `TraceStore`. |
| `studio` | Persists the records, serves them, and maps them to its run views. |
| `runtime-a2a`, `runtime-a2ui` | Named rather than left to arrive through the runtime: each reads the records of the runs it serves in its own right — the A2UI emitter composes wire messages from the run's `TraceRecord`. |

Every edge points down into this module: the builder reads the records without seeing a
single runtime class, and the runtime tree's enforcer ban on builder dependencies
(`modules/runtime/pom.xml`, ADR 0002) holds with the shared type outside both trees.

## Where the implementation lives

The JSONL store is not here — `JsonlTraceStore` and its codec live in `runtime-common`
(`org.iromu.embabel.smith.runtime.trace`):

- Default trace file: `~/.embabel-smith/traces/runs.jsonl`. The studio overrides the
  directory with `embabel-smith.studio.trace-dir` (`EMBABEL_SMITH_STUDIO_TRACE_DIR` in the
  containers); the file inside the directory is `runs.jsonl`.
- Corrupt-line tolerance: a read skips blank lines and unparseable lines, reporting each
  skipped line as a warning (`skipping corrupt line <n>: …`) rather than failing the read.
  A missing file reads as empty.
- Appends are synchronous and single-process; there is no locking beyond that.

## What this is not

- It holds no implementation, codec or storage — the JSONL writer and reader are the
  runtime's, and the studio's persistence is the studio's.
- It owns no schema documentation — the field semantics live in the runtime-common README.
- It ships no tests of its own; the store's behaviour is tested where the implementation
  lives (the runtime's `JsonlTraceStoreTest`), and the record shape is exercised by the
  consumers' tests.

## Detail

- [runtime-common README](../runtime/runtime-common/README.md) — the full trace schema and
  the recorder's extraction seams.
- [ADR 0002](../../docs/decisions/0002-runtime-is-independent-of-the-builder.md) — why the
  runtime and the builder are siblings, and the rule that settles where a shared type goes.
- [docs/architecture/modules.md](../../docs/architecture/modules.md) — where the module
  sits between builder, runtime and studio.
