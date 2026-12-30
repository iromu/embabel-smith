---
title: "The coding tool addon"
type: "feature"
status: "active"
language: "default"
source_paths:
  - modules/tools/tools-coding
  - modules/runtime/runtime-common/pom.xml
  - modules/runtime/runtime-a2a/pom.xml
  - modules/runtime/runtime-common/src/test/java/org/iromu/embabel/smith/runtime/core/ResolvedToolGroupsIT.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ScriptEngineConfig.java
  - modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/AgentSpecToolGroupsAutoConfiguration.java
updated_at: "2026-12-18"
---
# The coding tool addon

A specification step can ask for a tool group by role name rather than carrying code, and this module is what
makes two of those roles real: `file` (`FILE_ROLE`, `CodingToolGroups.java:30`) and `shell`
(`SHELL_ROLE`, `:36` — the role a step declares to reach the command tool). Reading
a file and running a command are the deterministic half of what an agent otherwise pays a model to
approximate.

The module is `modules/tools/tools-coding`, and it is a Maven **addon**:
nothing in the product depends on it as a compile dependency. The runtime carries it at `test` scope
and the served surface (`modules/runtime/runtime-a2a`) declares it `provided`, so it rides only
where those roles are registered — the engine's own tests and the served boot — without becoming a
dependency any other module inherits.

## What an untouched boot resolves

A trust tier is a set of tool-group role names, so a role resolves only when something on the
classpath registers it. `ResolvedToolGroupsIT` pins the default picture: `file` **resolves**,
`math` **resolves**, and everything else — `shell`, `web`, `github`, `search`, `process`, `chat`,
`traces`, `validate`, `security`, `blueprint`, `library`, AppleScript — is unresolved.

That is the practical consequence of `provided`: the coding roles are there, and the riskier ones are
not. A specification that asks for `shell` does not quietly gain a shell.

## A specification can declare its own groups

The addon is one route to a registered role; the others are the boot's properties and the specification
itself. A specification can carry `tool-groups.yml`, and at boot `core/AgentSpecToolGroupsAutoConfiguration`
registers each declared role on the platform resolver's `List<ToolGroup>` provider channel — the
same channel upstream's properties travel ([[agent-spec-format]]). The declared role joins what the
boot already answers and never displaces it: the platform takes the first role match, ToolGroup
beans before `List<ToolGroup>` providers, so the addon still wins a role it already holds. The
declared group's tools are the boot's MCP clients' names ending in a declared suffix, which is why
the same wave added `mcp.json` for the servers behind them. `ResolvedToolGroupsIT`'s
`ADeclaredSpecGroup` pins the picture: a specification-declared role joins the resolver and resolves, while
the boot's own `file` and `math` keep answering theirs.

## Presets are shorthand, not a second gate

`embabel-smith.tools.preset` (`ToolGroupPresets.java:24`) selects a bundle of groups at once. It is not a
parallel switch: selecting a preset **writes** the individual `embabel-smith.tools.<group>.enabled` switches.
An explicit switch still wins, and it wins because Spring's property-source ordering says so — not
because a second precedence implementation remembered to check. That is why there is one answer to
"is this group on", which is the property a second gate would have broken.

Worth pairing with [[run-bounds-and-posture]]: the script engine a step reaches through this module
is confined to a run root from `embabel-smith.tools.coding.root`, so a referenced script reads inside a
directory the operator chose rather than anywhere on the host. Which engine runs a step's scripts
is one boot-time choice under the same prefix, `embabel-smith.tools.scripts.engine`
(`modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ScriptEngineConfig.java:66`):
`none`, `process`, `docker`, `podman`, `graaljs` or `graalpy` — the iteration-8 wave added graalpy
([[skill-scripts-graalpy]]), which an image refuses outright, GraalPy having no native-image support
(`ScriptEngineConfig.java:213`).

## Why it is a separate module

Keeping the file and command tools out of the runtime's compile path means the runtime's dependency
graph does not advertise them, and a downstream module cannot pick them up transitively and end up
with a command tool it never asked for. The addon is added where a shell is genuinely wanted, which
is the same reasoning behind the trust-tier gate rather than a packaging preference.

## Related

- [[embabel-smith-runtime]] — where tool groups are resolved for a run.
- [[trust-tiers]] — the role-name sets that decide what resolves.
- [[run-bounds-and-posture]] — the confinement and bounds around a run that uses these.
- [[runtime-adapter]] — the earlier case of a spec calling a CLI.
- [[spec-references]] — how a step names a capability it does not own.
