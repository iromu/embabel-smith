# skill-scripts-js

The shared home of the in-JVM skill-script engine: `GraalJsSkillScriptExecutionEngine` implements
Embabel's `SkillScriptExecutionEngine` SPI on embedded GraalJS, so a skill's `scripts/*.js` runs
inside the host JVM — no Node, no container, no GraalVM distribution. The builder and the runtime
both depend on this module, so one published script never runs differently between the two
products.

The module ships the engine and nothing else — no configuration class, no bean, no
autoconfiguration. Wiring belongs to the consumers: the builder publishes the engine behind its
own switch, the runtime selects it from its script-engine property.

## The engine

JavaScript only: `supportedLanguages()` answers `{ScriptLanguage.JAVASCRIPT}` and the engine's
identity in a report is `graaljs-in-jvm`. `validate` refuses a non-JavaScript script, a missing
file, or one over the size budget before any context is built.

`execute` evaluates the script in a fresh polyglot `Context` under a watchdog thread. Four budgets
bound one run:

| Budget | Default | When it trips |
| --- | --- | --- |
| wall clock | 5 000 ms | a watchdog cancels the context; reported as a time-limit failure |
| guest statements | 25 000 000 | deterministic, and the one that holds on a loaded machine |
| captured output | 100 000 chars, stdout plus stderr | the rest is dropped with a truncation marker |
| script size | 512 000 bytes | refused in `validate` |

The guest surface is CLI-shaped and small: a prologue defines `args` (a real guest array),
`stdin`, `console`, `process.argv`/`env`/`exit`, `readFile` and `writeFile`; the only host object
a script can reach is the engine's `Bridge`. The context itself denies the capability behind every
other global — `allowIO(false)`, no environment access, no processes, no threads, no native
access, no host-class lookup, `HostAccess.EXPLICIT`. `readFile` answers only a file staged for
the run or one inside the skill's own folder; `writeFile` writes into a fresh per-run output
directory whose files come back as `ScriptArtifact`s.

Exit code is control flow, not failure: `process.exit(code)` unwinds as a `ScriptExit` and
reports a success carrying that code, a script's non-zero completion value doubles as its exit
code, and a failed script reports the guest's own message — never a Java stack into a prompt.
`.js` compiles as a plain script, `.mjs` as an ES module; module mode buys syntax, not reach.

## Sandboxed fetch

An empty allowed-domain list — what an ordinary build installs — defines no `fetch` global at
all, which a script sees as `typeof fetch !== "function"`. A non-empty list installs a guest-side
`fetch` whose requests the host carries with `HttpClient`: only `http` and `https`, a host
outside the list is refused before any request leaves the JVM, each domain matches itself and
its subdomains, and one request spends at most 10 s (5 s to connect). `GraalJsSkillScriptExecutionEngineFetchTest`
pins both arms against a loopback server.

## Configuration

The engine reads no properties of its own; its hosts do:

| Host | Property | Meaning |
| --- | --- | --- |
| builder | `embabel-smith.builder.skill-scripts.enabled` | Off by default. `true` publishes the engine as a bean (`skill/script/SkillScriptEngineConfiguration`); installing the engine adds callable tools to a build, so it is an explicit decision |
| builder | `embabel-smith.builder.skill-scripts.engine` | `graaljs` (default) or `graalpy` — one language per builder instance. `graalpy` publishes the sibling engine instead, and is refused in a native binary |
| runtime | `embabel-smith.tools.scripts.engine` | `none` (default), `process`, `docker`, `podman`, `graaljs`, `graalpy`. `graaljs` builds this engine with the run root as the parent of each run's output directory; `graalpy` builds the sibling engine and is refused in a native binary; an unrecognised value is refused, not read as `none` (`core/ScriptEngineConfig`) |
| runtime | `embabel-smith.tools.scripts.fetch-domains` | Comma-separated fetch allowlist for the `graaljs` choice; unset installs no fetch |

The runtime additionally wraps whichever engine it selects in a recording wrapper that logs calls
and caps one call's output (`embabel-smith.tools.scripts.output-cap`).

## Version pin

The root pom manages the `org.graalvm.polyglot` pair at `graalvm.version` — the shipping line
every shipped module inherits; this module declares the pair versionless. Bump it together with
the native-image distribution: native-image fails when the classpath Truffle and the
distribution's SVM Truffle feature disagree. The `poc/` reactor pins the line its frozen
evidence measured (25.4.4.1.1) in its own `dependencyManagement`. The `js` artifact runs
interpreter-only on a plain JDK.

## What this is not

- Not a security boundary against a determined guest — it is hardened, but in-process. A script
  that needs npm packages, a real filesystem, a socket, a subprocess or a timer belongs with the
  `process`, Docker or Podman engines.
- No module resolution: importing a sibling file is a filesystem read, and the sandbox refuses
  it. A skill script is one self-contained file.
- No host of its own: the engine is installed by a consumer through Embabel's
  `Skills.withScriptExecutionEngine(engine)` and never runs a script on its own initiative.

## Where the detail lives

- The surface a script is written against, the portability rules, and the reference script:
  [`docs/concepts/skill-scripts.md`](../../../docs/concepts/skill-scripts.md).
- Module map: [`docs/architecture/modules.md`](../../../docs/architecture/modules.md) §Module map.
  The builder's callers and gate: [`docs/architecture/builder.md`](../../../docs/architecture/builder.md) §skill.
- The sibling engine — GraalPy, the same SPI over `scripts/*.py`:
  [`../skill-scripts-py/README.md`](../skill-scripts-py/README.md).
- The sibling module — the builder's static inspection gate over skills:
  [`../skill-evaluator/README.md`](../skill-evaluator/README.md).
