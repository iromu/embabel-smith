# embabel-smith-runtime-cli

The product's terminal surface: a Spring Shell REPL that puts the same goals the A2UI
surface renders in front of a person at the command line. It is the sibling of that surface
over the same engine — the module depends on `embabel-smith-runtime-common` and runs it in-process,
so the runtime stays surfaceless — and the successor of the retired `smith run` command: the
same work, run one goal over a spec source, in an interactive loop. There is no web layer and
no port; the shell starter's own environment post-processor pins
`spring.main.web-application-type` to `none`, and the launcher states the same as a system
property before the builder runs, so the module serves no endpoint whatever the classpath
ships.

```bash
./mvnw -q install -DskipTests -pl modules/runtime/embabel-smith-runtime-cli -am
java --enable-native-access=ALL-UNNAMED -jar modules/runtime/embabel-smith-runtime-cli/target/embabel-smith-runtime-cli-<version>-exec.jar
```

The platform needs no model endpoint to boot — `application.yml` feeds an unconfigured
provider an inert but well-formed endpoint, the way the runtime's does — so the shell comes
up offline and offers its commands; a real goal needs a live endpoint (see Configuration).

## Bare text routes itself to the goal that fits

Type a question or a task at the prompt and the shell runs the goal that fits it — no command
word in front:

```text
embabel> 17 plus 25
→ arithmeticAnswered (0.97)

**17 + 25 = 42**
```

A line whose first token names no registered command is typed text, not a failed command.
`IntentRoutingCommandParser` stands in for the shell's default parser and rewrites such a
line into the reserved `__intent__` command with the whole line as its argument; a registered
name still wins, so `run` and `goals` keep the vocabulary and everything else routes.
`IntentCommand` then deploys the configured source without running it, ranks the source's
goals against the text with the platform's own goal-seeker, and runs the winner through the
same gated run service the `run` command drives — so the tier, the trace and the posture bind
a routed run exactly as a named one. When nothing clears the routing bar of `0.9`, the command
prints the rankings and points at the explicit `run` instead of guessing.

The reserved command stays visible rather than hidden, because Spring Shell 4.0.3 excludes
hidden commands from the name lookup the executor dispatches with — a hidden rewrite target
could never run. It therefore shows in `help` and completion; bare text, never the token, is
the route a person takes.

## run

`run --source … --goal … --input … --planner … --trustTier …` executes an exported goal over a
source and prints the goal's output — the ingest's notes printed apart from it, the error
printed on failure. The goal defaults to the source's single exported goal and the planner to
the pack's manifest or the platform's; the source and the tier are defaults of the deployment,
not of the command, and either can be overridden per invocation.

```text
embabel> run --goal arithmeticAnswered --input "17 plus 25"
```

## goals

`goals --source …` lists the goal names a source exports that **this deployment would
accept**, filtered by the same per-pack checks a run applies: the lifecycle exclusion
`RuntimeCore.ingest` makes before a pack is ever read, and the trust-tier predicate on
declared tool groups. The shell therefore cannot offer a goal whose run it would refuse. The
source is read per call, not cached — a shell session outlives the moment a source arrives.

```text
embabel> goals
arithmeticAnswered
...
```

## Configuration

The source and the tier are environment-driven, beside the model endpoint:

| Variable | Property | Purpose |
| --- | --- | --- |
| `EMBABEL_SMITH_CLI_SOURCE` | `embabel-smith.cli.source` | spec source URI, `folder:<path>` or `git:<url>[@ref]`. Defaults to `folder:./agent-specs`, resolved against the working directory — launch from the repository root, or point it at the folder whose immediate subdirectories are the packs |
| `EMBABEL_SMITH_CLI_TRUST_TIER` | `embabel-smith.cli.trust-tier` | `STANDARD` or `HIGH`, case-insensitive; defaults to `HIGH`, because the gate is source-wide — sibling packs in the same folder (arithmetic's `math`, shell-runner's `shell`) block the whole run under `STANDARD`, even when the pack the shell runs declares no tool groups |
| `OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`, `OPENAI_CUSTOM_MODELS` | the platform's model providers | the OpenAI-compatible endpoint, its key and the model list |
| `EMBABEL_MODELS_DEFAULT_LLM` | `embabel.models.default-llm` | the model the action bodies use |

The run goes through the same `AgentSpecRunService` the other surfaces drive — the shell adds
no run path of its own, and `CliRunConfiguration` wires the service over the booted platform
the way the A2UI surface wires its own.

## Traces and logs

Traces land at the shared default — `~/.embabel-smith/traces/runs.jsonl` — because
`CliRunConfiguration` produces the run service with no trace directory: the shell is the
successor of the retired `smith run`, whose runs were the machine's runs, readable by the
studio's run list, and a run's evidence should outlive the module directory it ran from.
Framework logging stays on disk under the config root — `~/.embabel-smith/logs/embabel-smith-cli.log`,
a `RollingFileAppender` in the module's own `logback-spring.xml`, to which the platform's
logging post-processor yields — so the REPL keeps the terminal for what the commands print.

## What the surface deliberately is not

It renders no presentation: a pack's `a2ui.yml` declaration is the browser surface's concern,
and the shell prints the goal's output as text. It resumes no finished run and carries no
streaming surface — a run is one command that returns when the goal's output is in hand. The
module declares no `native` opt-in and no container image; the REPL is the `-exec` jar above,
built by the same `repackage`-with-classifier pattern the runtime uses.
