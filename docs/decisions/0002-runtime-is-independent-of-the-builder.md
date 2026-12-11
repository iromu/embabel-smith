# 2. The runtime is independent of the builder

## Status

Accepted.

## Context

The builder generates specs with model calls; the runtime executes them deterministically. If the
runtime depended on the builder, the execution engine would inherit the builder's dependencies and
fates — "the runtime's fate would have become the builder's"
([`modules.md`](../architecture/modules.md) §Where a shared type goes). A second candidate edge is
the POC tree, which is frozen evidence and must stay unreachable from product code.
[`engineering_principles.md`](../architecture/engineering_principles.md) §4 makes it a mandatory
restriction: the runtime must never depend on the builder.

## Decision

The runtime and the builder are sibling modules that never depend on each other. They meet only
through contracts:

- the **agent spec format**, owned by `embabel-smith-common` — the builder emits it, the runtime
  ingests it;
- **spec sources** (`embabel-smith-specsource`) — the runtime reads them, the builder publishes into
  them and runs the improvement loop against them;
- when two product modules need one shared type, it moves down to `embabel-smith-common` rather than
  becoming an edge between them — `TraceRecord` and `TraceStore` did exactly that
  ([`modules.md`](../architecture/modules.md) §Where a shared type goes).

The studio integrates both without owning capability: every controller delegates to a proven class
from the runtime or builder ([`studio.md`](../architecture/studio.md)).

## Consequences

- Each side stays independently testable: the runtime's planner and gates run offline, the builder's
  pipeline is deterministic by construction, and neither build drags the other's dependencies.
- The dependency rule is enforced structurally, not by review: the Maven enforcer's
  `bannedDependencies` rule (`ban-poc-dependencies` in `modules/pom.xml`) keeps POC modules out of
  the product reactor, and its literal group match is a known silent-void hazard on a `groupId`
  rename ([`modules.md`](../architecture/modules.md) §Evidence).
- The cost is a duplicated vocabulary at the seam: the trust-tier and lifecycle terms are stated in
  both modules and kept in step by tests, not shared types
  ([`trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md) §The vocabulary is duplicated,
  not shared).

## Sources

[`engineering_principles.md`](../architecture/engineering_principles.md) §3–§4;
[`modules.md`](../architecture/modules.md) §Module map, §Where a shared type goes;
[`reference/spec-sources.md`](../reference/spec-sources.md);
[`studio.md`](../architecture/studio.md) §Two rules the module is built on.
