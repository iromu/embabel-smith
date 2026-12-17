# skill-scripts-py

The Python sibling of the in-JVM skill-script engine: `GraalPySkillScriptExecutionEngine` implements
Embabel's `SkillScriptExecutionEngine` SPI on embedded GraalPy, so a skill's `scripts/*.py` runs
inside the host JVM — no Python interpreter, no container, no GraalVM distribution. It is the
counterpart of the GraalJS engine ([`../skill-scripts-js/`](../skill-scripts-js/README.md)): the same
SPI, the same four budgets, the same hardened polyglot context.

The module ships the engine and nothing else — no configuration class, no bean, no
autoconfiguration. Wiring belongs to the consumers: the builder publishes the engine behind
`embabel-smith.builder.skill-scripts.enabled` with `...engine=graalpy`, the runtime selects it through
`embabel-smith.tools.scripts.engine=graalpy`. [Wiring](#wiring) below describes how, and the one
environment where the choice is refused.

## The engine

Python only: `supportedLanguages()` answers `{ScriptLanguage.PYTHON}` and the engine's identity in a
report is `graalpy-in-jvm`. `validate` refuses a non-Python script, a missing file, or one over the
size budget before any context is built.

`execute` evaluates the script in a fresh polyglot `Context` under a watchdog thread. Four budgets
bound one run — the same four the GraalJS engine uses:

| Budget | Default | When it trips |
| --- | --- | --- |
| wall clock | 5 000 ms | a watchdog cancels the context; reported as a time-limit failure |
| guest statements | 25 000 000 | deterministic, and the one that holds on a loaded machine |
| captured output | 100 000 chars, stdout plus stderr | the rest is dropped with a truncation marker |
| script size | 512 000 bytes | refused in `validate` |

The statement limit cancels the execution too, so it is classified as resource exhaustion before the
watchdog's own cancellation — otherwise a limit trip would be mislabelled as a timeout.

## The guest surface

A prologue installs the CLI shape a skill script is written against, then the script body runs:

- `sys.argv` — a real guest list; `argv[0]` is the file name and `argv[1:]` are the call's arguments.
- `sys.stdin` — an `io.StringIO` over the call's stdin string.
- `sys.exit(code)` — routed through the engine's bridge so an exit unwinds as a host signal and is
  reported as a success carrying that code. `sys.exit()` is 0, `sys.exit("message")` prints the
  message to stderr and is 1. A script's ordinary completion is 0.
- `INPUT_DIR` — the directory the call's input files are staged in. The engine copies the staged
  files into a fresh per-run directory by name and points `INPUT_DIR` at it, so a script reads what
  was staged rather than walking a path it was handed.
- `OUTPUT_DIR` — the fresh per-run directory whose files come back as `ScriptArtifact`s.

File access is scoped by a custom `FileSystem`: the skill's own folder (the working directory) and
the staged-input directory are readable, the output directory is readable and writable, and every
other path is refused. The scoped filesystem is wrapped with `FileSystem.allowInternalResources` so
GraalPy's own stdlib can still load — a bare custom filesystem starves it. The context denies the
capability behind every other route: `HostAccess.EXPLICIT`, no host-class lookup, no threads, no
processes, no native access, `EnvironmentAccess.NONE`. A failed script reports the guest's own
message — never a Java stack into a prompt.

The engine's test suite exercises the guest contract the catalog Python skills rely on — staged
`INPUT_DIR` reads, stdlib imports, `sys.argv`, `sys.stdin`, and `sys.exit` — with inline scripts, the
way the GraalJS engine's suite does.

## What this is not

- **Not native-image compatible.** GraalPy has no native-image support (upstream
  oracle/graalpython #720 and #898 are unmerged), so a native binary cannot run a Python script.
  The module stays separate so a consumer that does not offer the `graalpy` choice never carries
  GraalPy's jars; both products now depend on it, so its jars ride in the native-build classpath,
  and both refuse the `graalpy` choice in a native binary before any context is built.
- **No sandboxed fetch.** The GraalJS engine carries an optional domain-allowlisted `fetch`; this
  engine does not yet. A script that needs the network belongs with the `process`, Docker or Podman
  engines for now.
- Not a security boundary against a determined guest — it is hardened, but in-process. A script that
  needs a real filesystem, a socket, a subprocess or a timer belongs with those engines.
- No host of its own: the engine is installed by a consumer and never runs a script on its own
  initiative.

## Wiring

The engine is installed by a consumer through Embabel's `Skills.withScriptExecutionEngine(engine)`;
it reads no properties of its own. Both products wire it:

- The runtime selects it from `embabel-smith.tools.scripts.engine=graalpy`
  (`runtime/core/ScriptEngineConfig`), which builds the engine with the run root as the parent of
  each run's output directory. The choice is refused in a native binary — `ImageInfo.inImageCode()`
  answers before any context is built, because no Python language was ever compiled into the image.
- The builder publishes it behind `embabel-smith.builder.skill-scripts.enabled=true` with
  `embabel-smith.builder.skill-scripts.engine=graalpy`
  (`builder/skill/script/SkillScriptEngineConfiguration`). The engine property picks one language per
  builder instance, `graaljs` being the default, and the same native refusal applies.

## Version pin

The root pom manages `org.graalvm.polyglot:python` at `graalvm.version` — the shipping line every
shipped module inherits; this module declares it versionless, like the `js` artifact. The `python`
artifact runs interpreter-only on a plain JDK. Bump it together with the rest of the
`org.graalvm.polyglot` pair.

## Where the detail lives

- The sibling module — the GraalJS engine: [`../skill-scripts-js/README.md`](../skill-scripts-js/README.md).
- Module map: [`docs/architecture/modules.md`](../../../docs/architecture/modules.md) §Module map.
