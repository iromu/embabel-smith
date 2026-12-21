# skills/

The skill machinery the builder and the runtime share. Two modules run skill scripts inside the
host JVM — `skill-scripts-js` on embedded GraalJS and `skill-scripts-py` on embedded GraalPy,
both implementing Embabel's `SkillScriptExecutionEngine` SPI under the same four budgets and the
same hardened polyglot context — so a script needs no Node, no Python interpreter, no container
and no GraalVM distribution. `skill-evaluator` is the family's third member: the Tier 1 static
validator over a skill folder, with no model call and nothing executed.

The family owns no host: each module ships its engine or pipeline and nothing else — no bean, no
autoconfiguration — and its consumers wire it. `builder-common` depends on all three;
`runtime-common` depends on the two script engines. The builder publishes an engine behind
`embabel-smith.builder.skill-scripts.enabled` with `...engine` picking one language per instance;
the runtime selects through `embabel-smith.tools.scripts.engine`. The `graalpy` choice is refused
in a native binary — GraalPy has no native-image support.

## What the POM enforces

Nothing of its own. The aggregator lists the three modules and inherits every rule from
`modules/` — the POC dependency ban and the conventions there. The family's own discipline lives
in the children: one SPI, one budget set, wiring left to the consumers.

## Modules

| Module | What it is | Its own page | The detail |
| --- | --- | --- | --- |
| `skill-scripts-js` | the in-JVM GraalJS engine for skill scripts — `scripts/*.js` on embedded GraalJS, with an optional domain-allowlisted `fetch`; shared by the builder and the runtime | [README](skill-scripts-js/README.md) | [`docs/concepts/skill-scripts.md`](../../docs/concepts/skill-scripts.md) |
| `skill-scripts-py` | the in-JVM GraalPy engine — the Python sibling, the same SPI; the `graalpy` choice is refused in a native binary | [README](skill-scripts-py/README.md) | [`docs/concepts/skill-scripts.md`](../../docs/concepts/skill-scripts.md) |
| `skill-evaluator` | the Tier 1 static skill validator — a port of a Python `tier1` pipeline; no model call, and SnakeYAML and Jackson are its only dependencies; the builder's skill target gates on it | [README](skill-evaluator/README.md) | [`docs/architecture/modules.md`](../../docs/architecture/modules.md) §Module map |
