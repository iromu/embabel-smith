# spec/

The agent-spec contract family in two pieces: the format (what a spec is) and its sources (where
specs live, how they are resolved and published). The defining trait lives here: the format is
framework-free and shared by producer and consumer — the builder emits it, the runtime ingests it
without compilation, and both depend on `spec-format`, so the format has exactly one owner and one
schema. `spec-sources` builds on the format and is the only module with more than one consumer
outside its family: the runtime reads it, the builder publishes into it, the studio browses it.

The aggregator POM carries no rule of its own; the children inherit the `modules` aggregator's
`ban-poc-dependencies` ban. What keeps the contract off the platform is a property of the modules
themselves — `spec-format`'s only compile dependencies are Jackson's databind and YAML dataformat,
with no Embabel and no Spring — so both sides check the same schema fully offline.

## Modules

| Module | What it is | Its own page | The detail |
| --- | --- | --- | --- |
| `spec-format` | the agent-spec format contract: data model, YAML I/O, validation, sample packs — framework-free and fully offline-testable | [README](spec-format/README.md) | [`docs/reference/spec-format.md`](../../docs/reference/spec-format.md) |
| `spec-sources` | `folder:` and `git:` spec sources — discovery, ref pinning, local cache, content hashes | [README](spec-sources/README.md) | [`docs/reference/spec-sources.md`](../../docs/reference/spec-sources.md) |
