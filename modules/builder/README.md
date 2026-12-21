# builder/

The builder application: it generates agent specs from a natural-language description, validates
them, and publishes them into a spec source. Its skill machinery lives in the `skills` family, not
here.

The aggregator holds two modules — the machinery as a library and the CLI surface over it — and its
POM enforces the sibling rule in this direction: `ban-builder-runtime-dependency` bans every
`org.iromu.embabel.smith.runtime` artifact across the tree, the mirror of the runtime tree's ban on
builder artifacts. It is scoped here rather than at `modules/` because the studio's runtime edge is
legitimate, and the studio sits outside this aggregator. The `modules` aggregator's
`ban-poc-dependencies` rule — product logic is extracted from a POC, never depended on — is
inherited by both children.

## Modules

| Module | What it is | Its own page | The detail |
| --- | --- | --- | --- |
| `builder-common` | the builder machinery as a library: two candidates, validate, eval and refine, security scan, lifecycle stamp, publish — hosted by the CLI and the studio alike | [README](builder-common/README.md) | [`docs/architecture/builder.md`](../../docs/architecture/builder.md) |
| `builder-cli` | the builder's CLI surface: the launcher, the picocli commands and the native binary over that library | [README](builder-cli/README.md) | [`docs/architecture/builder.md`](../../docs/architecture/builder.md) |
