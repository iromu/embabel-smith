---
title: "The CLI surface"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/runtime/runtime-cli/src/main/java/org/iromu/embabel/smith/cli/EmbabelSmithCliCommands.java"
  - "modules/runtime/runtime-cli/src/main/java/org/iromu/embabel/smith/cli/EmbabelSmithCliApplication.java"
  - "modules/runtime/runtime-cli/src/main/java/org/iromu/embabel/smith/cli/IntentCommand.java"
  - "modules/runtime/runtime-cli/src/main/java/org/iromu/embabel/smith/cli/IntentRoutingCommandParser.java"
  - "modules/runtime/runtime-cli/src/main/java/org/iromu/embabel/smith/cli/CliRunConfiguration.java"
  - "modules/runtime/runtime-cli/src/main/resources/application.yml"
  - "modules/runtime/runtime-cli/README.md"
  - "modules/runtime/runtime-cli/src/test/java/org/iromu/embabel/smith/cli/EmbabelSmithCliCommandsTest.java"
  - "modules/runtime/runtime-cli/src/test/java/org/iromu/embabel/smith/cli/IntentCommandTest.java"
  - "modules/runtime/runtime-cli/src/test/java/org/iromu/embabel/smith/cli/IntentRoutingCommandParserTest.java"
  - "modules/runtime/runtime-cli/src/test/java/org/iromu/embabel/smith/cli/CliBootsWithoutAWebLayerIT.java"
  - "modules/runtime/runtime-cli/pom.xml"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/AgentSpecRunService.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/EmbabelSmithProperties.java"
updated_at: "2026-12-21"
---

# The CLI surface

`modules/runtime/runtime-cli` is the product's terminal surface: a Spring Shell REPL that puts the
same goals [[a2ui-surface]] renders in front of a person at the command line. It is the A2UI surface's
sibling over the same engine — the module depends on runtime's `runtime-common` module and runs it in-process, so
the runtime stays surfaceless — and it is the shape the Embabel examples carry for a command-line
agent: `embabel-agent-starter-shell` (Spring Shell 4 with JLine), named in the root POM's
`dependencyManagement` and declared by the module's pom beside the runtime. It is the successor of the
retired `smith run` command: the same work — run one goal over a spec source — in an interactive loop.
The module's own `README.md` is the terminal-facing map of all of it: bare-text routing, `run`,
`goals`, configuration, where traces and logs go, and what the surface deliberately is not.

## No web layer, by the starter's own hand

The shell starter's environment post-processor pins `spring.main.web-application-type` to `none` as an
`addFirst` property source, outranking any config file, and `EmbabelSmithCliApplication.main` states the same
as a system property before the builder runs — the belt-and-suspenders route the runtime's and the
studio's launchers take, for the same reason. The module serves no endpoint and binds no port:
`CliBootsWithoutAWebLayerIT` boots the shipped application offline and reads the context — no
`WebServer` bean, with the module's own beans present as the control the absence needs — and the
command registry holds `run` with exactly its five options. The platform needs no model endpoint to
boot: the configuration feeds the unconfigured providers an inert but well-formed endpoint, exactly as
the A2UI surface's does.

## The two commands

`run --source … --goal … --input … --planner … --trustTier …` executes an exported goal over a source
and prints the goal's output — the ingest's notes printed apart from it, the error printed on failure.
`--goal` is optional: a goal-less run takes the source's single exported goal, and where a source
exports several the engine's `Ranker` picks one for the message — a boot without the ranker bean
keeps the multi-goal refusal (`CliRunConfiguration` wires it through an `ObjectProvider`).
The source and the tier are defaults of the deployment, not of the command: both are read from
`embabel-smith.source` and `embabel-smith.trust-tier` — fields of the shared record
`EmbabelSmithProperties` (`modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/EmbabelSmithProperties.java:20-21`),
the one key set every surface reads instead of a copy under its own name — and either can be
overridden per invocation. The run
itself goes through the same `AgentSpecRunService` the other surfaces drive — the shell adds no run
path of its own, and `CliRunConfiguration` wires the service the way the A2UI surface wires its own,
over the booted platform, handing it the boot's skills folder (`embabel-smith.skills-dir`, default
`classpath:skills`, `EMBABEL_SMITH_SKILLS_DIR`) so every run's steps are offered the runtime's
skills (15c282a0).

`goals --source …` lists the goal names a source exports that **this deployment would accept**,
filtered by the same per-spec checks a run applies: the lifecycle exclusion `RuntimeCore.ingest` makes
before a specification is ever read, and the trust-tier predicate on declared tool groups
([[trust-tiers]]). The shell therefore cannot offer a goal whose run it would refuse. The source is
read per call, not cached — a shell session outlives the moment a source arrives — and an unreadable
source raises naming it (`EmbabelSmithCliCommandsTest` pins both commands offline: the run command through a
stub of the run service, its stdout compared whole against golden fixtures under
`src/test/resources/golden/`; the offering through fixture specifications, retired and tier-forbidden ones beside
healthy controls — and `OfferingAgreementTest` diffs the same offering against the canonical
`OfferingContract` library in `testsupport`'s test-jar at both tiers, so this surface cannot
drift into disagreeing with [[a2ui-surface]] about what a run would accept).

The tier default is **HIGH** for the same source-wide reason the A2UI surface's is: sibling specifications in
the same folder (arithmetic's math, shell-runner's shell) block the whole run under STANDARD, even
when the specification the shell runs declares no tool groups.

## Bare text routes itself to the goal that fits

Type `17 plus 25` at the prompt and the shell runs the arithmetic goal — no command word in front.
`IntentRoutingCommandParser` stands in for the shell's default parser: a line whose first token names no
registered command is typed text, not a failed command, and the parser rewrites it into the reserved
`__intent__` command's input with the whole line as its argument. A registered name still wins, so
`run` and `goals` keep the vocabulary and everything else routes.

`IntentCommand` deploys the configured source without running it — `AgentSpecRunService.ingest` — and
ranks the source's goals against the text with the platform's own goal-seeker. A ranking clearing the
0.9 routing bar runs through the same gated run service the `run` command drives, so the tier, the trace
and the posture bind a routed run exactly as a named one; below the bar the command prints the rankings
and points at the explicit `run` instead of guessing. Spring Shell 4.0.3 excludes hidden commands from
the name lookup the executor dispatches with, so the reserved token stays visible to be dispatchable —
bare text, never the token, is the route a person takes.

## Traces land where the machine's runs land

`CliRunConfiguration` produces the run service with no trace directory, so traces go to the shared
default (`~/.embabel-smith/traces/runs.jsonl`, `JsonlTraceStore`) rather than under the module's `target/` as
the A2UI surface's do: the shell is the successor of the retired `smith run` command, whose runs were
the machine's runs — readable by the studio's run list ([[embabel-smith-runtime]]) — and a run's evidence
should outlive the module directory it ran from.

## The console belongs to the commands

Framework logging goes to a file under the config root — `~/.embabel-smith/logs/embabel-smith-cli.log`,
written by a `RollingFileAppender` in the module's own `logback-spring.xml` (10 MB rotation,
7-day history, gzipped). The platform's `AgentLoggingEnvironmentPostProcessor` normally points
`logging.config` at the api jar's console-only `logback-embabel.xml`, but it skips when the
application defines its own `logback-spring.xml` — that's the library's documented escape hatch.
The REPL keeps the terminal for what the commands print, which the shell renders and never logs,
so the product is untouched by the silence. What still reaches the console is not logging — the
runtime's pre-run announce rides raw stderr, and the commands' own output is the shell's to render.

## What the surface deliberately is not

It renders no presentation: a specification's `a2ui.yml` declaration is the browser surface's concern, and the
shell prints the goal's output as text ([[a2ui-surface]] owns the flows). It resumes no finished run —
every `run` is one fresh run through the engine — and it carries no streaming surface: the run is one
command that returns when the goal's output is in hand. The module declares no `native` opt-in and no
container image; the REPL runs as the module's `-exec` jar, built by the same `repackage`-with-
classifier pattern the runtime uses.
