---
title: "The GraalPy script engine"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/skills/skill-scripts-py/README.md"
  - "modules/skills/skill-scripts-py/src/main/java/org/iromu/embabel/smith/skill/graalpy/GraalPySkillScriptExecutionEngine.java"
  - "modules/skills/skill-scripts-py/src/main/java/org/iromu/embabel/smith/skill/graalpy/SkillScriptFileSystem.java"
  - "poc/poc-29-graalpy-skill-script-spike/README.md"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ScriptEngineConfig.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/skill/script/SkillScriptEngineConfiguration.java"
  - "docs/concepts/skill-scripts.md"
updated_at: "2026-12-17"
---

# The GraalPy script engine

`modules/skills/skill-scripts-py` is the product's second in-JVM skill-script engine: Python scripts
run inside the JVM on GraalPy, the sibling of the GraalJS engine ([[skill-scripts-graaljs]]), with
the same SPI — `SkillScriptExecutionEngine`, engine name `graalpy-in-jvm`, `supportedLanguages()`
`{PYTHON}`. POC 29's spike verdict shipped as this module ([[what-the-pocs-prove]]).

## What the spike proved

POC 29 (`poc/poc-29-graalpy-skill-script-spike/`) pre-registered three gates and measured on Zulu
OpenJDK 25 with GraalPy 25.6.5.1: the hardened bare builder `Context.newBuilder("python")` works
(`GraalPyResources` entry points fail in 0–5 ms on a missing `fileslist.txt`); the median per-run
cold cost is **286 ms** against the 5 000 ms watchdog budget, and a warm re-run costs **0 ms** — the
cost is the first stdlib import, not context construction; the statement limit (100 000) trips with
`isResourceExhausted` before cancellation is even seen, and a watchdog `close(true)` ends a hung run
at 803 ms with no GIL deadlock; under hardening `os.environ` leaks one key and guest IO is refused.
Verdict: **build the engine, JVM-only**, follow-up scope EMULATE (catalog scripts run unmodified).
The traps are recorded in the spike's README: use the bare builder, wrap the scoped `FileSystem`
with `FileSystem.allowInternalResourceAccess` or `import pathlib` fails, and JVM-only stays until
upstream `oracle/graalpython` #720/#898 land.

## The engine

Four budgets identical to the GraalJS engine: 5 000 ms wall clock, 25 000 000 statements, 100 000
output characters, 512 000 script bytes. The guest surface is `sys.argv`, `sys.stdin`, `sys.exit`
(exit is success carrying the code) and the `INPUT_DIR`/`OUTPUT_DIR` keys, with inputs copied by
name into a fresh per-run staged directory. The sandbox is a custom `SkillScriptFileSystem`: skill
folder and staged dir readable, output dir read/write, everything else refused — **no fetch**, which
the JS engine has behind a domain allowlist. Context: `HostAccess.EXPLICIT`, no host-class lookup,
no threads, no processes, no native, `EnvironmentAccess.NONE`.

## How a host chooses it

One engine per boot, declared by property — language matching is per-script via `supportedLanguages()`,
not routing at config time. The runtime reads `embabel-smith.tools.scripts.engine`
(`none|process|docker|podman|graaljs|graalpy`, `runtime/core/ScriptEngineConfig.java`); the builder
carries its own pair (`embabel-smith.builder.skill-scripts.enabled` + `.engine`,
`SkillScriptEngineConfiguration`). Both refuse `graalpy` inside a native image — the spike's open
gap: the shipped binaries must decline Python scripts ([[native-binary]]). The warm-up the wave
announcement mentions lives **only in the test suite** (`@BeforeAll warmTheInterpreter`): the first
GraalPy context pays interpreter startup plus stdlib compilation, which on a loaded CI machine can
outlast the 5 s budget on its own — there is no production warm-up.

Interpreter-only GraalPy runs ≈4× slower than CPython per its docs (unmeasured here), `pip` is
restricted, and the hardening is a ratchet, not a security boundary.

See [[skill-script-javascript]] for writing scripts that run on both hosts, and
[[skill-output-target]] for where skill scripts ship from.
