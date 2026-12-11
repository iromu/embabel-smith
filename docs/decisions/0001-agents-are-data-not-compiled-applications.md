# 1. Agents are data, not compiled applications

## Status

Accepted.

## Context

The alternative is generating a Java application per agent: code generation, a compile step, and an
artifact bound to one build toolchain and one host platform. That shape couples the agent's definition
to the machinery that produced it, and it makes publishing an agent a build release.
[`engineering_principles.md`](../architecture/engineering_principles.md) §1 states the chosen
principle: **an agent is a deployable data package, not a compiled Java application**, and agent
authoring must stay separate from agent execution.

## Decision

An agent spec is a directory of pure YAML — `manifest.yml`, `goal.yml`, `steps/`, `types/` — with no
compiled code and no build step ([`spec-format.md`](../reference/spec-format.md) §Layout). The
runtime ingests a spec with **zero compilation**, mapping it onto Embabel's runtime types via
`YmlStepSpecRepository` + `StepSpecAgentScopeBuilder.deploy()`
([`runtime.md`](../architecture/runtime.md) §How a run happens). The builder emits the same format;
publishing is writing the folder to a source, never shipping generated code.

## Consequences

- A pack is portable and independently versionable: copy the folder, or pin a git ref, and another
  deployment runs it unchanged — including the native runtime binary, which runs packs it was never
  compiled against.
- The format stays framework-free (`embabel-smith-common`), so the spec model never embeds runtime
  implementation objects; the mapping to Embabel types is a one-way seam.
- Well-formedness is checkable statically, which is what makes validate-before-write
  ([ADR 0006](0006-security-evaluation-before-publication.md)) possible at all.
- The format gives up what a program could express: a valid pack can have no plan, per-step options
  become literals, and constructs without a key are refused (`UNKNOWN_STEP_KEY`) rather than
  papered over ([`spec-format.md`](../reference/spec-format.md) §What the format cannot express).
  The loss list is recorded per converted example, not hidden.

## Sources

[`engineering_principles.md`](../architecture/engineering_principles.md) §1;
[`spec-format.md`](../reference/spec-format.md) §Layout, §Mapping to Embabel, §What the format cannot
express; [`runtime.md`](../architecture/runtime.md); POC evidence `poc-1-no-code-runtime`,
`poc-3-builder-agent`, `poc-4-agent-spec-format`.
