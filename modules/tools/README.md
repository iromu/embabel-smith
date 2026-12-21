# tools/

The tool addons: separately-built libraries that publish Embabel tool groups under named roles,
which a deployment turns on by property. One submodule per capability family — `tools-coding`
carries the `file` and `shell` roles.

The family's defining rule keeps addons off the product: an addon here depends on neither the
runtime, the studio nor the builder, so one can be added to or removed from a deployment without
host code. A deployment that wants the tools declares the addon itself — `runtime-a2a` declares
`tools-coding` at `provided` scope, so only that module's own boot answers the `file` role, and a
module depending on `runtime-a2a` inherits none of it. The POM declares no ban of its own; the
children inherit the `modules` aggregator's `ban-poc-dependencies` rule.

## Modules

| Module | What it is | Its own page | The detail |
| --- | --- | --- | --- |
| `tools-coding` | the coding addon: the `file` and `shell` tool groups, registered by property — inert until a deployment declares it | [README](tools-coding/README.md) | [`docs/architecture/modules.md`](../../docs/architecture/modules.md) §The coding tool addon |
