# No-code runtime

`modules/runtime/runtime-common` ingests agent specs from a source and runs an exported goal over them with
**zero compilation**. It is the engine, and nothing more: it ships no launcher and serves nothing itself.
The served surface — A2A plus the platform's webmvc endpoints — is the sibling module
`runtime-a2a`, which depends on this one and runs it in-process (§Served surface below);
the browser surface `runtime-a2ui` does the same (§A2UI surface below), and the shell
`runtime-cli` and the full-screen TUI `runtime-tui` run it for a person at
a terminal (§Terminal surface below). The format is in
[`spec-format.md`](../reference/spec-format.md), where specs come from in [`spec-sources.md`](../reference/spec-sources.md), the
module map and ports in [`modules.md`](modules.md), the trust and lifecycle gates in
[`trust-and-lifecycle.md`](trust-and-lifecycle.md), and the commands in
[`../guides/quickstart-runtime.md`](../guides/quickstart-runtime.md).

## How a run happens

```mermaid
graph TB
    subgraph surfaces["the surfaces — each runs runtime-common in-process"]
        a2a("runtime-a2a\nA2A + webmvc :18090")
        a2ui("runtime-a2ui\nA2UI page :18029")
        copilotkit("runtime-copilotkit\nCopilotKit chat :18030")
        shell("runtime-cli\nShell REPL")
        tui("runtime-tui\nfull-screen TUI")
        studio("studio\ndrives runs in-process")
        embedder("an embedder\ncalling the service in-process")
    end

    entry("AgentSpecRunService\nthe gated entry point")
    a2a --> entry
    a2ui --> entry
    copilotkit --> entry
    shell --> entry
    tui --> entry
    studio --> entry
    embedder --> entry

    entry --> r1

    subgraph core["core/RuntimeCore"]
        r1("resolve the source\nfile:/git: — spec sources")
        r2("ingest every spec\ninto one platform")
        r3("the requested goal\nlifecycle check")
        r4("trust tier\nevery spec, once")
        r5("select the goal")
        r6("plan — GOAP by default")
        r7("execute the plan")
        r8("emit the trace record")
        r1 --> r2 --> r3 --> r4 --> r5 --> r6 --> r7 --> r8
    end

    b3("LifecycleBlockedException\na retirement is a named block")
    r3 -.-> b3
    b4("TrustTierBlockedException\none disallowed spec aborts the run")
    r4 -.-> b4

    store("TraceStore SPI\nJsonl default — Jpa in the studio")
    r8 --> store

    classDef surface fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef engine fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef step fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    classDef block fill:#3d161c,stroke:#ff5d73,color:#e8edf6
    classDef data fill:#3d2a18,stroke:#ffb066,color:#e8edf6
    class a2a,a2ui,copilotkit,shell,tui,studio,embedder surface
    class entry engine
    class r1,r2,r3,r4,r5,r6,r7,r8 step
    class b3,b4 block
    class store data
```

`AgentSpecRunService` is the entry point; `core/RuntimeCore` does the work. A run resolves a source, ingests
every spec into one platform, selects the goal, and executes a plan.

- **Multi-spec ingest.** All specs from a source land in one platform, so the planner can chain an action
  from one spec into another through a shared intermediate type.
- **Duplicate exported goals fail at ingest, not at plan time.** Two specs exporting the same goal name is a
  source-library bug; the error names *both* specs.
- **A missing goal is not a stack trace.** `GoalNotFoundException` lists the goals that *are* available.
- **An ingest that resolves to nothing says why.** A `folder:` source resolves the *children* of the directory
  it names, so pointing it at one spec rather than at a directory of specs yields
  `spec source '…' contains no agent specs` — a correct read of nothing, not a failure
  ([`spec-sources.md`](../reference/spec-sources.md) §Discovery). An ingest that resolves to nothing appends the warnings
  the source reported to the message that ends the run, so a spec the validator turned away is named together
  with the rule that refused it: `refused by the source: agent specification '…' failed validation: [action '…' declares
  reference 'repo-map' …]`. A root holding no candidate at all leaves only
  `no valid agent specs found in folder source …`, which names the root rather than a spec. The run report that
  names unresolved references applies to a deployed spec's steps, so it does not fire for a spec that never
  arrived; the note on the exception that ends the run is what names that.
- **Plan structure is deterministic.** The planner is not a model, so the same spec and goal produce the same
  step sequence every time. Only the action bodies vary, because those are model calls.
- **One step kind pauses for a human; the rest do not.** The skill-first spec's `escalate` step declares
  `OpenQuestion` as its output, and a run that reaches it finishes rather than waiting: the question travels
  out with the run, and the continuation is a *new* run carrying the answer as its input. A
  blocked-for-decision run is a completed run whose report carries what it could not decide. A `form`
  step is the format's one interruption: `FormParkAction` throws the park through `ActionRunner`'s
  type-agnostic catch and the run waits at `WAITING`; a boot that turns process persistence on
  checkpoints it — the platform's process repository collects smith's `FormAwaitableSerializer`, so
  a restart restores the parked run resumable — while a submission resumes it through
  `RuntimeCore.resume`, a Java seam no served surface calls yet (`FormStepIT`; the key and its emit
  are in [`spec-format.md`](../reference/spec-format.md) §Mapping).

## Planner selection

- The planner is selectable per run — `core/PlannerResolver` — defaulting to GOAP. A spec's `defaultPlanner`
  and the request's `planner` metadata are both live settings; the run's choice wins.
- The run's notes carry one line naming which of the two won:
  `planner: <NAME> (the run's choice, overriding the spec's default <X>)`, or the spec-manifest or
  neither-named form. `PlannerResolver.Decision.describe()` produces it and `AgentSpecRunService` appends it
  to the notes returned on `RunResult.notes()`.
- `SUPERVISOR` is routed by the platform to the GOAP algorithm and behaves like GOAP.
- The utility family has a one-step horizon: `UTILITY` and `HYBRID` print
  `1/8 known actions available in current state`, then `Business goal <goal> not achievable in 1 step` — from
  `UtilityPlanner`, and from `HybridUtilityPlanner` for the hybrid — then
  `Goal '<goal>' not achieved (status=STUCK): unmet precondition(s) [taskReport:TaskReport]`. It fails at
  zero model cost while naming the type it could not produce.
- **A planner changes what a run does, not what it may reach.** Reach is the same under each of the four
  `PlannerType` values: the seven `skill-first-agent` definitions declare the roles `file` and `shell`; the
  platform's resolver answers `file` and refuses `shell` with `No tool group matching role 'shell'`; the high
  tier allows both, its allow-list being `*`; the boot registers `file, math`; the ingest excludes nothing.
  Deleting `.withPlannerType(planner)` from the handover in `core/RuntimeCore` leaves all four reaches
  identical and reddens only the assertion that the strategy the run named reached the call that starts a run.

## Re-planning

The spec format has no loop construct — [`spec-format.md`](../reference/spec-format.md) lists a step's fields and none of
them iterate — so a step appearing twice in one run comes from the planner being asked to plan again, not
from anything the spec wrote.

- The machinery is the platform's: `ReplanRequestedEvent`, `ConditionalReplanningTool`, `ReplanContext`,
  `ReplanDecider` and `ReplanDecision` are `embabel-agent-api` types, and no declaration in `agent-specs/`
  asks for any of them. What this module does is listen — the only `replan` names in `modules/` are
  `core/RePlanEvents` and the wiring that puts it in the context, which record the platform's event rather
  than request one.
- A step's `canRerun` field decides whether it is eligible to run a second time at all. No checked-in spec
  sets it on any step, so nothing repeats by permission.
- A re-plan request is its own line in the run's notes:
  `re-plan requested: <reason> — the step that asked is blacklisted from the plan built next, and a step
  reappears only once that cycle passes and its own canRerun permits a repeat`. The blacklist bars the
  requesting action from the *next* plan only; it is cleared when no plan is found with it.
- A platform LLM retry reaches the run's notes too, as its own line beside the re-plan line:
  `llm retry: attempt N of M failed — <the throwable>; the step is still running, this is the platform
  retrying`. Neither event has a line in the run report otherwise, so a step that spent its minutes retrying
  reads as a slow model.
- The notes arrive because `core/RePlanEvents` is an `AgenticEventListener` bean:
  `AgentPlatformConfiguration.eventListener(List<AgenticEventListener>)` composes every listener bean and
  `ProcessContext.onProcessEvent` fans each process event out to that composite, so a bean of this module's
  is reached by every process the booted platform runs. The boots that wire it register it with an
  `@Import`, not a component scan — `RuntimeTestApplication` for the engine's own tests,
  `EmbabelSmithA2aApplication` for the served surface.
- These lines are returned on `RunResult.notes()` rather than persisted fields, because `TraceRecordJson` is
  one strict object per run and rejects an extra key. No shipped surface prints them; the `[embabel-smith] ` lines a
  boot writes to stderr are the posture lines below.

## What the run states before it executes

`AgentSpecRunService` prints its posture to stderr before asking the platform to run, so a run that never
finished still states what it stood on. The line carries:

- the tier, and the tool-group roles its allowlist contains;
- the roles the specs actually declare, split by whether that tier admits them;
- any spec the source read and did not deploy, with the goal that cost;
- the guardrail classes the platform's registry says it instantiated, beside the names the boot's environment
  was given — the registry's own list is what is checking the run, so a class that failed to instantiate
  shows as absent rather than as a guardrail, which is the case the platform's `fail-on-error` exists to turn
  into a failed boot;
- the three numbers the budget will stop the run at;
- the two tool-loop bounds the platform's own bean states for this boot.

## Run bounds

- `ProcessOptions` carries a budget — a spend, an action count and a token count — as `embabel-smith.runs.budget.cost`,
  `.actions` and `.tokens`. Each resolves to the platform's own number when unset, so a boot that wrote none
  of them asks the platform for the very `Budget` object it would have used, identity and all.
- The numbers alone enforce nothing: the stop decisions live in `ProcessControl`'s `EarlyTerminationPolicy`,
  whose default halts a process only when it is stuck. A boot that moved a knob is handed a policy composed
  with the stuck policy rather than replacing it; a boot that moved none is handed no policy at all.
- `AgentProcessStatusCode` has no cost, token or action value, so a finished process cannot be asked what
  stopped it. It can be asked what it spent, and `core/RunBounds` compares that against the limits it asked
  for: a run that met one gains `Run usage reached its action bound (0 actions of a limit of 0).` on its
  failure; a run under all three gains nothing.
- Of the two tool-loop bounds, `embabel.agent.platform.toolloop.tool-not-found.max-retries` is the one that
  reaches the loop, becoming the retry count of the `AutoCorrectionPolicy` the `ToolLoopConfiguration` bean
  consults. The bean's own `max-iterations` is bound and read by nothing on 1.5.5's classpath; the ceiling a
  step dies on is `LlmInteraction`'s `maxToolIterations`, whose Kotlin default is 20. A run the ceiling stops
  arrives as its effect, not as a named bound.

## What an ingest reports

Ingest decisions go to **stderr**, ahead of the result, so the goal's own output stays the only thing on
stdout. Reported: which step was attached to which container; every skill folder the loader refused (by
path); every reference declaration it declined to construct (by name, naming the kind it has no recipe for);
every declared name that resolved to nothing (naming the step and the name); every tool-group role a step
declares that no tool group on this platform answers (the step, the role, and the roles that do resolve, in
the addon's `role: reason` shape); and the script state in force.

- A role nobody registers and a role an operator switched off both leave the resolver answering nothing;
  the run's line says that nothing answers the name rather than guessing why, and what separates them is the
  addon's boot line, which names the property that decided it.
- Each reference a step was given is also reported in the **shape** it was offered in, as
  `step forms [name direct, name unfolding]`. A reference can sit behind the platform's unfolding facade —
  one tool listed where its whole surface would be listed — and from outside a deployed scope the two shapes
  are the same silence. The names on this line are the ones the step *declared* rather than the containers
  the line above names, because the shape is a property of a declaration: a spec's `notes` skill is attached
  as `ask-skills` and asked to unfold as `notes`. A spec that asked for nothing says `direct` for every name
  it gave.

## References and skills

A step's `references:` entry names something its definition carries — a skill of its folders, or a reference
the spec declares inline. Kinds and format: [`spec-format.md`](../reference/spec-format.md).

- `core/AgentSpecReferences` reads both kinds for one definition, and `core/RuntimeCore` hands the scope builder a
  `core/ReferenceAwareStepSpecRepository` over the step repository. The scope builder takes tool groups and
  tools but no references, so the context a step is emitted against would otherwise carry none; and upstream
  resolves a declared name against that list with a plain map lookup whose miss is silent.
- **One container per definition.** `core/AgentSpecSkills` builds a `Skills` reference named `<agent>-skills` from
  the definition's own `skills/`, and `shared-skills` from the `skills/` of its **immediate parent**.
  Ancestors higher up are never consulted.
- **Own shadows shared.** A name the agent's own folder carries is served by that copy, and the run names the
  folder that answered.
- **The runtime's own folder rides every step.** `embabel-smith.skills-dir` (default `classpath:skills`) names
  the folder `core/RuntimeSkills` scans at ingest, and the `runtime-skills` container it builds is offered to
  every step of every agent — declared or not, and a step with no `references:` at all is offered it just the
  same — with the ingest report naming the count and the names. The location is a filesystem path, a
  `classpath:` location, a `file://` location, a git repository over http(s), or a `skills-lock.json`: a
  GitHub tree URL is cloned at its ref and its subfolder scanned, any other repository URL is cloned whole,
  and a lock file has every skill it names fetched at its pinned commit and assembled into one folder
  (`core/RemoteSkills` does the fetching). A classpath location inside an archive has no file form the
  loader can read, and that refusal is named rather than left as an empty scan.
- **The names are the wire.** Embabel prefixes every callable name with the sanitized reference name, so a
  skill's activation tool reaches the model as `ask_skills_notes_activate_skill`, not `notes_activate_skill`.
  Skill text points at paths inside the folder rather than at tool names for that reason.
- **Resolution is per definition.** A name carried only by a sibling definition, or by an unrelated folder,
  does not resolve; it is reported as dangling. Ahead of that, the spec validator refuses a step that declares
  a reference neither a folder its spec can reach nor a declaration any of the spec's steps carries — naming
  the step, the declared name and the names actually carried — so the spec is dropped at the source and never
  reaches a run. The wrapper's dangling line is the backstop for a path that bypasses validation, not the
  ordinary route.
- **A reference never changes the plan.** It alters what a selected step's model call can reach, not which
  steps the planner selects.
- **Unfolding is asked for in the reference's declaration** (`unfolding: true`), not on a step's name-form
  entry. The shape is fixed when the references are constructed, before any step runs, and nothing later can
  set it. The constructor unions the spec's declarations into the set its caller passes rather than weighing
  them, so a declared ask survives whatever the caller passes; the runtime passes an empty set, so the
  declaration's switch is the only ask on this path.

## Scripts

- **Off by default.** A spec whose skill ships a `scripts/` folder offers no script tool, and the run says so
  and names the switch — `embabel-smith.tools.scripts.engine` — rather than leaving the absence to be mistaken for a
  tier refusal. Installing `embabel-agent-skills` changes none of this: the jar ships no auto-configuration,
  so a `Skills` reference exists only where this module constructs one. Surface and authoring rules:
  [`skill-scripts.md`](../concepts/skill-scripts.md).
- **Marking, not filtering, decides which step gets the script-bearing surface.** `SkillFilter.WITHOUT_SCRIPTS`
  filters nothing on 1.5.5 — `Skills.tools()` never calls `SkillFilter.accept`, it walks every loaded skill and
  asks each for its script tools, which is also why scripts of a skill nobody activated are in the list. What
  narrows a step is which container the name it declared resolves to, and the spec says that in its own step
  declarations: an entry marked `scripts: true` is built with the engine and hands its scripts out as calls;
  every other entry — including a second entry naming the very same skills folder — is built with no engine, the
  reading shape. A run tells its reading step from its executing step by the name each one declared.
- **A script the selected engine will not run is named rather than dropped.** The platform's one test is whether
  the engine claims the script's language, and it skips in silence: the hook that would explain the refusal runs
  only when a script executes, and a file whose extension is no language at all is never examined. The ingest
  report carries a line per refused script — file, carrying skill, language — and the tool list is the smaller by
  exactly those.
- **With `process` selected, the same line says what a script can read**: the engine's allowlist — `PATH`, `HOME`
  and a dozen others — plus the run's own input and output directories. The process engine applies that allowlist
  only to an engine constructed with host inheritance switched off, and no constructor a Java caller can name
  takes a confined root and that switch together — the public forms carrying the switch stop before the root, and
  the one carrying both is private. The boot reaches that constructor by shape (`ScriptEngineConfig.hostEngine`)
  and, on a platform release that has moved it, refuses to start rather than falling back to the platform's own
  `confinedTo`, which confines paths and not variables and would leak after the run had been promised otherwise.
  Survivors are what an interpreter re-exports of its own accord (`PWD`, `SHLVL`, `_`); `docker` and `podman`
  remain the choices that start from no environment but the engine's own.
- **A script that runs is written down.** The platform's hook for watching tool calls is an argument of an object
  it builds for itself when a step calls the model, so a Java host embedding the platform has nothing to register;
  what a script call unavoidably passes through is the engine, which the boot hands wrapped. One line per call —
  the skill it came from, the callable the model reached for, the engine that answered, the exit status, how long
  it took. `none` is left unwrapped: a boot that runs nothing still hands out the platform's own object, identity
  intact. Two lines say the same before anything runs: the spec-level one names which skills carry scripts, the
  per-step one whether the step in front of the model was handed a script it could call, asked of the reference
  it was given — so a refused script is not counted as offered. A spec carrying no scripts names none and no
  skill; a spec whose scripts are switched off names the skill and the switch.
- **Two limits, from different places.** A script that runs too long is stopped by the engine and the step is told
  it timed out, not that it failed. A script that prints too much is not stopped by the platform at all — it
  returns the captured output whole, with no cap and no marker — so the ceiling is this project's:
  `embabel-smith.tools.scripts.output-cap`, default 16000 characters, applied by the recording wrapper, which is the last
  place a call's output exists as one value before the model is handed a string. The cut names itself inside the
  output (`output truncated: N characters printed, showing the first M`), the state line names the number in
  force, and it sits at the wrapper because the success a wrapper would hand back cannot be constructed by a Java
  caller while the value class's `copy` can.

## Traces

**Every run emits a trace record, including failed runs.** The self-improvement loop has no other evidence
source, so a run that leaves no trace is a run the loop cannot learn from.

`trace/TraceRecorder` writes `trace/TraceRecord`: per-step durations, success, the trust tier, an excerpt of
the goal output. The run's `input` is stored **verbatim** — only outputs are excerpted, at
`DEFAULT_EXCERPT_LIMIT`, 500 characters.

- The writer stays dumb: it appends with `SYNC` and does no retention. The rolling window is a *read*-side
  concern applied by the loop.
- The trust tier is recorded so the loop can distinguish "failed because the tier blocked it" from "failed
  because the spec is wrong". A refinement must never try to fix a policy outcome.
- A run that never executed still has a record, with `steps` empty and the reason in `error`: a trust-tier
  block, a lifecycle block, a goal no spec exports, or no plan reachable. The loop matches the first two by
  message prefix and drops them from the failures it refines from.
- v1 is single-process per host, with no locking beyond append-and-sync. Concurrent writers are a known
  limitation.

### The trace store is an SPI

`trace/TraceStore` is the seam; `trace/JsonlTraceStore` is the default implementation at
`~/.embabel-smith/traces/runs.jsonl` (directory created on first use; `embabel-smith.trace-dir`, `EMBABEL_SMITH_TRACE_DIR`, overrides).
`modules/studio` contributes `storage/JpaTraceStore` implementing the same interface.

- The SPI lives in the **trace** module (`org.iromu.embabel.smith.trace`) and is record-shaped — `TraceRecord` in, nothing
  storage-specific out — so a future backend drops in without reworking the Postgres one; the runtime module
  holds only the implementations (`trace/JsonlTraceStore`, `trace/TraceRecorder`, `trace/TraceRecordJson`).
- The trace-directory contract did not change when the database option arrived: the boot's environment names
  the directory and `ServedRunConfiguration` is the one place that reads it.
- Readers skip corrupt lines and report them rather than failing the read.

## Served surface

The runtime stays surfaceless. The served surface is `runtime-a2a`, a sibling that depends on
this module for the engine and runs it in-process — a long-lived web application.
`EmbabelSmithA2aApplication.main` reads no arguments; it sets
`spring.main.web-application-type=SERVLET` and `embabel-smith.a2a.enabled` as system properties before `run`.

- Servlet mode is a system property because Spring Boot 4 re-binds `spring.main.*` from the environment as the
  context starts, so a programmatic `.web(…)` value can be overruled by a `web-application-type: none` that
  some jar on the classpath ships, while a system property outranks every config file. The module's own
  `application.yml` states no web application type at all.
- The A2A flag is a system property because the native build decides the surface from it; it passes
  `EMBABEL_SMITH_A2A_ENABLED` through where the environment states one and defaults to on.
- **There is no run command.** The runtime module shipped a picocli `cli/` package (`cli/SmithCommand` as the
  root, `cli/RunCommand` as `run`) and retired it; it ships no launcher at all now. The substance of that
  command is `AgentSpecRunService`, a plain class: a run is made by a request to the served surface, by an
  embedder calling that class in-process, or by the `cli` surface's `run` command, which is the
  retired command's work driving the same service. The surface's launcher takes no run arguments: one
  AOT-frozen artifact cannot both run-and-exit and serve-and-stay-up.

| Endpoint | What it answers |
| --- | --- |
| `GET /` | the agent card as a human-readable page — this module's own controller, the one path the library registers nothing on |
| `GET /a2a/.well-known/agent.json` | the agent card: one skill per goal the configured source exports, minus the goals whose spec the configured tier cannot run |
| `POST /a2a` | JSON-RPC `message/send` and `message/stream` — one run per request, A2A protocol 0.3 |
| `GET /api/v1/platform-info`, with its `/agents`, `/goals`, `/actions`, `/conditions`, `/models` and `/tool-groups` | what the booted platform has deployed |
| `GET /api/v1/process/{id}`, `DELETE /api/v1/process/{id}`, `GET /events/process/{id}` | the platform's own process status, kill and event stream, each gated by its `embabel.agent.platform.rest.process-*-enabled` property and present unless one is turned off |

The platform and process rows are not this module's code: they come from `com.embabel.agent:embabel-agent-webmvc`, which the
`embabel-agent-starter-webmvc` the `runtime-a2a` module's pom names pulls in transitively, because the compose health
check, `docker/smoke.sh` and the CI native probe ask those paths of a compiled image. A dependency on the
runtime hands no part of the table to a dependent, though: the runtime declares no web starter, and
`studio` — which depends on the runtime — serves none of these paths. The `process-*-enabled`
switches, all three on unless the surface's host turns one off, gate the trio; the introspection
controller carries no switch in the library, so runtime-common's `PlatformEndpointsAutoConfiguration`
gates both rows with `embabel-smith.platform-endpoints` — `enabled=false` refuses every path the
starter serves, and `platform-info.<id>` refuses one introspection path at a time, a stated path
value outranking the family's `platform-info.enabled` default. All default to on, so the healthcheck
and `docker/smoke.sh` keep their probes; a refused path answers the server's own 404 and the
mappings stay registered, the switch deciding what a request meets rather than what the boot
registers.

The two web-served runtimes also install `admin-client`: `GET /api/admin/runs` lists the host's
in-flight and recent runs, including the runs the platform never made into processes. The contract —
the ledger, the opt-in, the push direction — lives in [`admin.md`](admin.md).

- The source, the tier and the trace location are the boot's environment (`EMBABEL_SMITH_SOURCE`,
  `EMBABEL_SMITH_TRUST_TIER`, `EMBABEL_SMITH_TRACE_DIR`); the goal and the planner are per request, in the `message/send`
  `metadata` under `goal` and `planner`.
- **A run in progress survives a stop.** `message/send` blocks until the run ends, so an accepted request is
  in-flight for the whole of the run. `application.yml` sets `server.shutdown: graceful`, bounded by
  `spring.lifecycle.timeout-per-shutdown-phase`, whose 30s is Boot's own default written down.
  `docker/docker-compose.yml` gives the runtime service a 35s stop window rather than leaving Docker's 10s
  default, which would kill a service still draining.
- The shipped artifact is the native binary: the same `-Pnative` package that builds this reactor compiles
  the `runtime-a2a` module into `target/embabel-smith-runtime-a2a`, which is what the container image and `binary.yml`
  boot. There is no executable jar — the runtime is a plain library jar its siblings compile against, and
  the surface module is an application only as a compiled image.

## A2A surface

`org.iromu.embabel.smith.a2a` classes live in `modules/runtime/runtime-a2a`, served by that module's own
launcher. The studio hosts no part of it: it never named the starter itself — the A2A classes reached it
through the runtime's declaration, which moved out of the runtime — so `embabel-smith.a2a.enabled` on a
studio boot opens nothing. The surface is
`GET /a2a/.well-known/agent.json` plus `POST /a2a`, and `GET /`, which renders the card as a page a human can read.

- **It is a local development surface on an explicit non-default port (18090) with no authentication and no
  TLS**, so anyone who can reach the port can start a real run and pay for its model calls. Both halves are
  rulings, not gaps: the posture is a development posture widened to a port anyone on the network can open.
- It speaks **A2A protocol 0.3**, which is what `embabel-agent-starter-a2a:1.5.5` implements; a client
  expecting the current 1.0 specification will not find it.
- `embabel-agent-starter-a2a` is declared by the `runtime-a2a` module alone: `make run-a2a` boots that module and needs no
  flag, because its `main` sets `embabel-smith.a2a.enabled` itself — on, unless
  `EMBABEL_SMITH_A2A_ENABLED` says otherwise — and passes `SERVER_PORT`, 18090 by default, the port
  `docker/docker-compose.yml` publishes for this service.
- The flag is also what contributes servlet mode and the `18090` default, from `EmbabelSmithA2aEnvironmentPostProcessor`
  as the lowest-precedence property source — so the host's own config, `SERVER_PORT` and
  `SPRING_APPLICATION_JSON` all outrank it, and a host whose own file says `none` keeps `none`.
- The exclusion is contributed as `spring.autoconfigure.exclude` by `EmbabelSmithA2aEnvironmentPostProcessor`, registered
  under `org.springframework.boot.EnvironmentPostProcessor` in that module's `META-INF/spring.factories`; a host's
  own entries are carried through rather than replaced.
- A host that merely depends on the runtime carries none of the surface's classes and registers no endpoint:
  `EmbabelSmithA2aAutoConfiguration` — in the `runtime-a2a` module — is conditional on that property — no `matchIfMissing`
  default — as well as on the host being a servlet web application and on the library's `AgentCardHandler`
  being on its classpath. The library's own
  `AgentA2AAutoConfiguration` — whose Autonomy-backed card handler would run goals with no trust-tier gate and no
  trace record, on the same path — is excluded from the environment in any process carrying these classes, whether
  or not the surface is enabled.

| Environment variable | Property | Meaning |
| --- | --- | --- |
| `EMBABEL_SMITH_A2A_ENABLED` | `embabel-smith.a2a.enabled` | the opt-in. Unset or `false`: no beans, no endpoint, no port. `true`: the surface, plus the servlet mode and the `18090` default it needs. The surface's launcher defaults it to `true` |
| `SERVER_PORT` | `server.port` | port to serve (default 18090) |
| `EMBABEL_SMITH_SOURCE` | `embabel-smith.source` | spec source every run executes against, and the only thing the card's skills come from — unset, the card answers 500. A product-level key every surface reads; the `runtime-a2a` module's boot binds a `folder:./agent-specs` default for it |
| `EMBABEL_SMITH_TRUST_TIER` | `embabel-smith.trust-tier` | `STANDARD` or `HIGH`, default `HIGH`; a product-level key, so the same host value reaches every surface the boot carries |
| `EMBABEL_SMITH_TRACE_DIR` | `embabel-smith.trace-dir` | trace directory (default `~/.embabel-smith/traces`) for a host that has no store of its own; the product-level key the runtime's `ServedRunConfiguration` already reads |
| `EMBABEL_SMITH_SKILLS_DIR` | `embabel-smith.skills-dir` | the skills location scanned at every ingest and offered to every step of every agent, default `classpath:skills`; may name a `file://` path, a git repository over http(s) or a `skills-lock.json`; a product-level key every runtime reads |

**Five operations, never six:** `message/send`, `message/stream`, `tasks/get`, `tasks/cancel`, plus the card
document. Listing tasks is not among them, and a client that asks is answered with the JSON-RPC
method-not-found error (`-32601`) over HTTP 200 — protocol 0.3 has no such method, so the library's facade
rejects it before any handler runs. Serving it would mean a route outside the dispatch of the library this surface reuses; it is a
decision, recorded as open in [`../evidence/backlog.md`](../evidence/backlog.md). A client does not need it:
`message/send` returns the task and `tasks/get` reads it back by id, and a caller that lost an id can read the
trace file directly, which is what both operations are built on.

- **One run is one task, and the task id is the `runId` of the `TraceRecord` that run appends** — the same
  record a studio run or an embedded `AgentSpecRunService` call writes, so an A2A run is evidence for the loop
  without a second registry. A success is a `COMPLETED` task carrying the goal output as an artifact; a failure
  is a `FAILED` task carrying the run's error in its status message, because a missing goal, a trust-tier block
  and an unresolvable source are runs the service already reports, not HTTP errors.
- **The tier is configured once for the endpoint** (`embabel-smith.trust-tier`, default `HIGH` on this surface) because the
  protocol request carries no caller identity to select one from; `embabel-smith.source` configures the spec source
  the same way. The goal and the planner *are* per-request. The card's skill list filters per-spec with the same
  tool-group check the run gate makes, but the gate applies it source-wide: one tier-refused spec refuses every
  run of the source, so the card can offer a compliant goal whose run is refused by the spec beside it. Whether
  the filter and the gate must agree is a pending owner ruling.
- **The card's skills come from that configured source**, one per exported goal, read once on the first card
  request and never at boot. Its `tags` and `examples` are empty because a `goal.yml` declares neither — those
  lists belong to `@Agent` on a Java class. A source that cannot be read fails the card request rather than
  serving an empty skill list. **A readable source that contains no specs still yields `skills: []`**, and it
  should: a `folder:` source reads the immediate subdirectories of the path it names, so pointing it at one spec
  (`folder:…/agent-specs/explainer`) rather than at a directory of specs is a correct read of nothing, not a
  failure.
- **Nothing here stops a run.** The trace record is written after the run returns, so every task the store holds
  is already terminal: `tasks/get` never reports a `WORKING` task, and `tasks/cancel` refuses with a status
  message saying the run is synchronous and was not cancelled. `message/stream` emits the task, then its
  artifact, then a terminal status update, and closes — no invented progress events.
- The surface holds **no model call** of its own: every request goes through `AgentSpecRunService`, so an A2A
  run is the same run a studio request or an embedded call makes.

| Deviation from the specification | Cause |
| --- | --- |
| `tasks/list` is not served: five operations, not six | protocol 0.3 has no such method, so the facade rejects it before any request handler runs; offering it would mean a route outside the library's dispatch |
| Discovery is at `/{path}/.well-known/agent.json`, not the current specification's `/.well-known/agent-card.json` (§8.2) | the library registers the 0.3 location and the card reports `protocolVersion: 0.3.0`; protocol 1.0 is a non-goal |
| No push notification configuration (§3.1.7–§3.1.10) | non-goal; the card says so — `capabilities.pushNotifications` is `false`. Runs are synchronous and the caller waits |
| No `SubscribeToTask` (§3.1.6, `tasks/resubscribe`) | non-goal; there is nothing to resubscribe to — the run is synchronous and its record is written when it finishes, so a stream is over the moment it is opened |
| No extended agent card (§3.1.11, §9.4.6) | non-goal; there is no authenticated caller to issue it to. The card declares `supportsAuthenticatedExtendedCard: false` and the method answers the not-configured error (`-32007`) over HTTP 200 |
| No card signing (§8.4) | non-goal, for the same reason as the absence of authentication: a local development surface. The served card carries no `securitySchemes` and no `security` |
| `tasks/cancel` never stops a run — it returns the task in the state it is in, with a status message saying it was not cancelled | the trace record is written after the run returns, so every task the store knows about is already terminal; a real in-flight cancel needs the run made durable first, which is a different change |

## A2UI surface

The runtime stays surfaceless: it owns no browser-facing endpoint of its own. The browser surface is
`runtime-a2ui`, a module that depends on this one for the engine and runs it in-process. It
serves one page and an A2A leg of its own — `POST /a2a`, JSON-RPC 2.0 over A2A protocol 0.3, with
`message/send` and `message/stream` (SSE) running a goal and `tasks/get` and `tasks/cancel` reading
a recorded run back, the agent card at `/a2a/.well-known/agent.json` (and
`/a2a/.well-known/agent-card.json`) advertising one skill per goal — plus the page's chrome,
`GET /api/layout` and `GET /api/status`, from a single origin, so the page and its requests are
same-origin and need no cross-origin configuration and no second service; the module's own code
registers exactly those endpoints plus the `admin-client` run listing the host enables, pinned by
`ServesNothingBeyondTheSurfaceIT`. The card's skill list filters per-spec with the same lifecycle and tier
checks a run applies, and the list and the run gate read the one source. The tier check is the one that diverges:
the gate applies it source-wide, so one tier-refused spec refuses every run of the source and the card can offer
a compliant goal whose run is refused by the spec beside it. Whether the filter and the gate must agree is a
pending owner ruling.

- It binds port **18029** by default (`SERVER_PORT` overrides) — a known-free port, distinct from the A2A
  surface's 18090.
- It carries **no authentication and no TLS**, so anyone who can reach the port can start a real run and pay
  for its model calls — the same development posture as the A2A surface. Exposure stays a deployment
  decision; the module does not widen it on its own.
- The source and the tier are the boot's environment (`EMBABEL_SMITH_SOURCE`, `EMBABEL_SMITH_TRUST_TIER`, default
  `HIGH`); the goal and the input are per request — the goal in the request's `metadata` under `goal`, the
  input the message's text. The surface's traces land
  under the module's `target/`, not the shared `~/.embabel-smith` default — a surface run is evidence for this
  module, not a record of the machine's runs.
- **A2UI rides the A2A task's DataParts.** A successful run's answer travels as the emitter's operation
  array in a DataPart whose metadata carries `mimeType: application/a2ui+json`, the message list wrapped
  under the `a2uiMessages` key — the 0.3 SDK types a DataPart's data as an object, so a list has to
  travel wrapped. A message that offers no renderer capabilities for the extension's version —
  `https://a2ui.org/a2a-extension/a2ui/v1.0`, advertised on the card — gets no A2UI payload, and the run
  answers as plain text, per the extension's scoping rule; a renderer's dispatched action arrives as an
  A2UI DataPart on the message and starts a new run, never a resume.
- Rendering a run adds no model call of its own: the emitter is a pure function of the run's trace record
  and the spec's presentation declaration, so the surface costs nothing beyond the run it renders — and one
  run rendered twice presents byte-identical messages. The emitter and the flow templates live in the
  shared `a2ui-render` contract module, so the engine stays flow-agnostic and every rendering surface
  renders identically.
- One surface renders a run of **any** installed spec: no spec contributes interface code of its own, and a
  spec that joins the source renders with no change to the surface. A rendering is built from the approved
  component set alone — the v1.0 basic catalog's eighteen components plus `Code` and `Chart`, which the
  response widgets need — so the emitter never names a component the surface's catalog does not render;
  content the set cannot express is presented with an approved component rather than by naming one outside
  it. A run that produced nothing renders as a refusal carrying its reason — a tier or lifecycle block
  states it was blocked and why, a mid-run failure shows which steps ran, which one failed and the
  failure reason, a run that found no goal states that outcome — never as an empty or successful result.
- **The run reads as it unfolds, and the reply types as the model produces it.** A `message/stream`
  request answers an SSE stream of A2A events: each progress event is a Message carrying the run's lines
  so far as TextParts and, once the model is typing and the renderer takes A2UI, the draft as A2UI
  messages against the one draft surface (`smith-draft`), created on the first tick that carries text;
  the run's answer lands as the Task and then its `TaskStatusUpdateEvent(final=true)`. The typing is reply
  streaming, the runtime-common `streaming` package: a `TokenDeltaRegistry` of per-process sinks the
  run's own listener registers on its first event, a `@Primary` `LlmOperations` that swaps a process's
  model call to a streaming sender only when that process's surface listens, and a sender that
  aggregates the stream back into the one reply the blocking call would have returned — the run's
  result, trace and tool loop cannot tell the two paths apart, and tool calls ride the stream's final
  message exactly as they ride the blocking one. Three guards keep the swap faithful: a call the model
  answers with its own native structured output stays blocking, by the platform's own decision
  function; a stream that errors, times out or ends without a final message falls back to the blocking
  call; and a sink that fails takes no run down with it. The draft is the reply text itself — a goal
  answering through a message type streams a JSON envelope, and the surface lifts the envelope's
  `content` field, so the typing shows the text rather than the braces. The registry carries a second
  path for callers that have no process: a thread-scoped sink the caller opens on its own thread
  while it works, and the model calls that thread makes with no process sink of their own publish to
  it. The studio's build is such a caller — its generation runs as direct `Ai` calls on one thread —
  and its `/api/build/stream` endpoint opens a scope and forwards the deltas to the browser. The
  whole machinery hangs on `embabel-smith.stream-replies` (`EMBABEL_SMITH_STREAM_REPLIES`, on by
  default): the beans are an auto-configuration conditional on the property, so a boot that leaves
  it unset carries neither the registry nor the second `LlmOperations` and keeps the platform's
  blocking call for every run; the studio's boot enables the property. Reasoning content does not
  ride the stream — the platform's streamer forwards the reply text alone.

The declaration the surface renders and the flows it owns: [`presentation-declaration.md`](../concepts/presentation-declaration.md).

## MS Teams surface

The MS Teams surface is `runtime-msteams`, the sibling that puts the same goals in front of a person
through Microsoft Teams: it depends on this module, runs the engine in-process, and adds a Bot
Framework messaging endpoint — no new run path and no engine seam. The layer is thin because
Microsoft's current SDKs ship no Java line: the Teams SDK and the Microsoft 365 Agents SDK carry
TypeScript, C# and Python, and the Bot Framework Java SDK the surface would otherwise build on has
been unmaintained since 2022. The module therefore speaks the Bot Framework HTTP contract directly —
activity routing, the signed-activity-token verification, the Adaptive Card JSON, the connector REST
send — and carries none of what an SDK would add. The endpoints, the configuration and the two
delivery loops live in the module's own
[README](../../modules/runtime/runtime-msteams/README.md); what this page states is the contract.

- **One endpoint, one run per message.** `POST /api/messages` is the whole served surface: a message
  activity becomes a run of `AgentSpecRunService` — the goal is the engine's to choose, the way every
  goal-less surface leaves it — and the run's report rides back as the reply: the goal's output on
  success, the run's error on failure, because those are runs the service already reports, not HTTP
  errors the channel would retry. A `conversationUpdate` that added the bot earns a greeting; an
  invoke carrying a message starts a run — the card-action contract — and everything else is
  acknowledged.
- **The reply is a card or the text itself.** `embabel-smith.msteams.cards-enabled` (on by default)
  carries the reply as an Adaptive Card 1.5 attachment, rendered by Teams and by the Agents
  Playground with their own technology; off, the reply is the text. The module builds the card's
  JSON and renders nothing itself.
- **Two delivery modes.** `echo` (default) answers inside the HTTP response — what the Microsoft 365
  Agents Playground local loop reads; `connector` acknowledges at once and sends through the Bot
  Framework connector's send-to-conversation API off a virtual thread, with one typing pulse before
  the run, because a channel that waits on a slow run times out and retries the delivery, and a
  retry is a second run. Connector delivery needs the bot's App ID and secret — the service token
  comes from the `botframework.com` tenant — and the boot refuses to start without them.
- **Auth verifies the Bot Framework's own tokens.** `embabel-smith.msteams.auth-enabled` (off by
  default for the local loop) verifies every incoming activity's `Authorization` token against the
  Bot Framework's static OpenID metadata: RS256 against the JWKS document it names, the issuer the
  metadata states, the audience the bot's Microsoft App ID, the validity period with the
  five-minute skew, and the token's `serviceUrl` claim against the activity's own. A refusal is a
  403 and never reaches the engine. The check stands in the controller rather than a filter because
  the last check needs the parsed activity.
- **The deployment defaults mirror the other served surfaces** — the spec source
  (`embabel-smith.source`, default `folder:./agent-specs`) and the tier every run executes under
  (`embabel-smith.trust-tier`, default **HIGH**) — and its traces land at the shared default, the
  machine's runs. It binds port `18031` by default, overridable with `SERVER_PORT`.
- **What the surface is not:** no SSO or token exchange — a sign-in invoke is acknowledged, not
  answered; no tabs, message extensions or meetings; no native-image profile yet.

## CopilotKit surface

The CopilotKit surface is `runtime-copilotkit`, the sibling that puts the same goals in front of a
person as a chat page: it depends on this module, runs the engine in-process, and serves the Vue
chat plus the endpoint surface the `@copilotkit/vue` client speaks — the `/api/copilotkit` info
handshake and the agent's AG-UI run route — from one process, so the page needs no cross-origin
grant and no second service. The endpoints, the configuration and the chat's behavior live in the
module's own
[README](../../modules/runtime/runtime-copilotkit/README.md), and the first run in
[`quickstart-copilotkit.md`](../guides/quickstart-copilotkit.md); what this page states is the
contract.

- **A chat turn is a run.** `POST /api/copilotkit/agent/{agentId}/run` takes a `RunAgentInput` and
  answers it as an SSE stream of AG-UI events — `RUN_STARTED`, live `STATE_SNAPSHOT` progress
  lines, the reply, `RUN_FINISHED` / `RUN_ERROR`. The goal is pinned by the run's
  `forwardedProps.goal`; a welcome-screen suggestion sends its message and the engine's `Ranker`
  matches it to the goal the spec dresses, and a boot without the ranker bean keeps the multi-goal
  refusal.
- **The reply follows the presentation declaration.** A spec that declares one answers with its
  widget — the emitter's operations ride an `ACTIVITY_SNAPSHOT` the page draws as a generated
  interface beside the chat bubbles — and a spec that declares none answers with the engine's text
  reply as one assistant message. The rendering machinery is the shared `a2ui-render` contract's,
  not the engine's: `runtime-common` carries neither the dependency nor jinjava, so the engine
  stays flow-agnostic exactly as on the A2UI surface.
- **The chat types the reply as the model produces it.** `embabel-smith.stream-replies` (on by
  default) streams the run's model tokens to the surface as draft text while it runs, and the run's
  answer replaces the draft when it lands.
- **The deployment defaults mirror the other served surfaces** — the spec source
  (`embabel-smith.source`, default `folder:./agent-specs`) and the tier every run executes under
  (`embabel-smith.trust-tier`, default **HIGH**) — and its traces land at the shared default, the
  machine's runs. It binds port `18030` by default, overridable with `SERVER_PORT`, and carries no
  authentication and no TLS: anyone who can reach the port can start a real run and pay for its
  model calls, so it is a local development surface until a deployment says otherwise.
- **What the surface is not:** no engine of its own and no agent redefined here, and no model is
  called from this module; the Vue frontend is bundled into `src/main/resources/static` at build
  time, so the same process serves the page and the protocol.

## Terminal surface

The terminal surface is `runtime-tui`, the engine's fourth sibling and the shell
surface's: it depends on this module, runs the engine in-process, and adds presentation only — no new
run path and no engine seam. The chat, its keys, the environment-driven source and tier, and the
launch command live in the module's own
[README](../../modules/runtime/runtime-tui/README.md); what this page states is the contract.

- **No web layer.** The launcher pins `spring.main.web-application-type` to `none` as a system
  property, the way the shell's does, and `TuiBootsWithoutAWebLayerIT` proves the booted context holds
  no `WebServer`.
- **It offers only the goals it can run.** The listing mirrors the run's admission checks — retired
  specs excluded, and the tier gate applied source-wide, since one tier-refused spec refuses every run
  of the source — so a goal the surface would refuse never appears (`tui/TuiGoalListing`). The same
  admission logic the shell's `goals` command carries is duplicated here; lifting a shared
  runnable-goals query into the runtime waits for a third consumer,
  [`../evidence/backlog.md`](../evidence/backlog.md) §Runtime and storage.
- **A run starts only with its goal and its input.** The goal is picked through `/`, whose menu
  autocompletes the goal names under whatever follows the slash; the composer then collects what the
  picked goal requires, and a run is refused while required input is missing, saying what is missing.
- **No invented progress.** The engine's run is completion-based — the same fact the A2A surface
  states — so the turn holds a pending assistant message while the run is in flight and the outcome
  lands in it on completion: the output or the error, the ingest's notes, success or failure, and
  whether a trace was recorded. Nothing shows step-by-step content the engine has not produced, and
  a run in flight refuses the next submit: there is no cancellation seam.
- **The result rides the spec's declared response.** When the spec's presentation declares a `response`
  mapping, a completed turn reads the result through it instead of drawing the raw output: each declared
  field draws as its widget, in the declared order — `text` as a labelled line, `code` as a text area,
  `graph` as a chart whose kind the rows infer and whose axes the data scales. The readings diverge
  from the browser surface's only where the terminal has no widget for the browser's: a pie degrades
  to bars, rows carrying no numeric column degrade to their text form, and a collapsible `code` field
  draws as one summary line until `Ctrl+E` expands the focused one. The fields sit in the transcript
  as whole scrollable blocks with the offset living in the session, a new run starts every field
  closed, and a run whose output the mapping does not name falls back to the raw text
  (`tui/ResponseRenderer`).
- **The transcript is the session's history.** Turns accumulate in memory, oldest first, the transcript
  scrolls back through them, and the process ends them.
- **Runs trace to the shared store.** `tui/TuiRunConfiguration` produces the run service with no
  trace directory, the way the shell surface's does, so every run appends to
  `~/.embabel-smith/traces/runs.jsonl` and the studio's run list reads it.
- **The run executes off the render thread**, on a single-thread daemon executor, so the chat keeps
  drawing while a run lasts. The session's state lives in terminal-free plain Java (`tui/TuiSession`),
  which is what lets the view's behavior be unit-tested without a terminal — the view itself is
  verified by rendering it headlessly into a buffer.
- **Logging never touches the console.** Tamboui renders in the terminal, so a second console writer
  would corrupt the screen: `logback-spring.xml` routes every log line to
  `~/.embabel-smith/logs/embabel-smith-tui.log`, and the engine's own `System.err` posture
  announcements are redirected to a file beside it for the life of the UI.
- **The dependency is governed.** This is the repo's first non-Spring terminal-UI dependency: Tamboui,
  pre-1.0 with experimental APIs, pinned to the exact GA release — 0.7.0 on Maven Central — by the
  root POM's `tamboui-bom` import. A bump is a deliberate act that re-verifies the pin and the
  surface; the module stays thin, its engine-facing logic separate from Tamboui rendering, so a
  Tamboui break is contained to one droppable module and a revert is dropping it from the reactor.

## Model endpoint

The endpoint is pluggable and env-driven (`OPENAI_CUSTOM_*`). **The runtime applies no endpoint gate**:
`application.yml` feeds every provider an inert but well-formed default (`…:sk-embabel-smith-no-endpoint`,
`…:http://127.0.0.1:9/v1`) so the app boots with nothing set, and an unconfigured endpoint surfaces as a
*failed run* — a `RunOutcome.failed` — not a named configuration error. The `MODEL_NOT_CONFIGURED` gate is a
studio-layer concern (`model-endpoints`'s `ModelEndpointConfig`, consulted by its controllers). Provider detection
and role resolution: [`model-layer.md`](model-layer.md), including the rule that no model call in `modules/`
bypasses Embabel's `Ai` layer.

Offline tests cover the core with the endpoint pointed at an inert local target — an in-process 404
`HttpServer`, or `http://127.0.0.1:9/v1` — rather than leaving it unset, because the config always supplies a
value. The model-touching cases are endpoint-gated.

## Evidence

- Unmet preconditions, bounds, and the offline spec cases — `RuntimeCoreIT`
  (`unmetPreconditionsFailNamingTheUnmetPrecondition`, with the `unreachable` spec), `RunBoundsIT`,
  `SkillFirstSpecOfflineIT`. No test is named in the source for the duplicate-exported-goal error or for
  `GoalNotFoundException`; both are named by the classes that throw them.
- Planner report line — `core/PlannerReportIT`. Reach invariance across the four `PlannerType` values, and
  the `.withPlannerType` mutation control — `core/PlannerReachInvarianceIT`.
- Re-plan and retry note lines, and the fan-out control listener — `RePlanEventRecordingIT`. **Live-only:**
  that a *real* re-plan request reaches the listener end to end — nothing offline asks for one, since it takes
  a model choosing to call a replanning tool, so the offline case hands the listener the event and a counting
  listener settles the channel's liveness. The retry line needs no such help: a run against an endpoint that
  fails produces it, and that the platform's LLM-operations attempt counter publishes `LlmRetryEvent` is read
  from the platform's types rather than observed in this repo.
- Blacklist semantics — read off Embabel **1.5.5 bytecode** with `javap`, not observed in this repo:
  `getReplanBlacklist()` is `protected final` on `com.embabel.agent.core.support.SimpleAgentProcess` and names
  nothing on the public `AgentProcess` interface, so no test here can read what a process has blacklisted. The
  bytecode shows a `private final Set<String> replanBlacklist`; `handleReplanRequest(Action,
  ReplanRequestedException)` applying the exception's blackboard updater, adding the requesting action's
  `getName()` to the set, logging `Action {} requested replan: {}. Blacklisted for next cycle.`, publishing
  `ReplanRequestedEvent` through `ProcessContext.onProcessEvent` and setting the status back to `RUNNING`;
  `formulateAndExecutePlan` reading that field and passing it to
  `com.embabel.plan.Planner.bestValuePlanToAnyGoal(PlanningSystem, Set)`, whose default overload hands the
  planner a planning system whose `getActions()` keeps an action only when the excluded set does not contain its
  name; and, when no plan is found with a non-empty blacklist, `No plan found with blacklist {}, clearing and
  retrying` followed by another attempt with the set empty — which is why the bar lasts one planning cycle and
  a repeat also needs the step's own `canRerun`.
- Which policy acted on a budget (`early termination by MaxActionsEarlyTerminationPolicy(maxActions=1) for Max
  actions of 1 reached`) — **live-only**, one run that executed one action and stopped there. That *which*
  bound ended a run is authored in `core/RunBounds`, not read from the status code.
- That the event-listener fan-out is live in a booted platform, and the `@Import` registration —
  `RePlanEventRecordingIT`'s counting listener.
- Script output cap and its placement — `ScriptOutputCapTest`. Script surface and engine wiring —
  [`skill-scripts.md`](../concepts/skill-scripts.md) §Evidence.
- A2A wire records, each posted over HTTP and asserted as answered:
  - `tasks/list` not served, answered method-not-found over HTTP 200 — `A2aEndpointOverHttpIT.aMethodTheFacadeDoesNotDispatchAnswersWithAMethodNotFoundError`
  - an omitted `historyLength` reaches the handler and answers with the task's error — `A2aEndpointOverHttpIT.omittingThePrimitiveBackedHistoryLengthReachesTheHandlerAndAnswersWithATaskError`
  - an unrouted method answers method-not-found over HTTP 200 — `A2aDeviationRecordIT.aMethodTheFacadeDoesNotRouteAnswersWithAMethodNotFoundError`
  - discovery at the 0.3 `/.well-known/agent.json` path — `A2aAgentCardIT.discoveryIsServedAtTheLibrarysWellKnownAgentJsonPathNotTheSpecificationSection8Point2AgentCardJsonPath`
  - no push-notification configuration, and the protocol version and defaults the card carries — `A2aAgentCardIT.theCardDocumentCarriesTheProtocolVersionAndDefaultsTheLibraryIsKnownFor`
  - no `SubscribeToTask` / `tasks/resubscribe`, refused over the wire — `A2aDeviationRecordIT.taskResubscriptionIsRefusedOverTheWire`
  - no extended agent card, answered not-configured over HTTP 200 — `A2aDeviationRecordIT.theExtendedAgentCardMethodAnswersWithANotConfiguredError`
  - no card signing, no `securitySchemes`, no `security` — `A2aDeviationRecordIT.theCardDeclaresNoSecuritySchemes`
  - `tasks/cancel` never stops a run — `A2aEndpointOverHttpIT.cancellingAFinishedTaskRefusesOverTheWire`
- The library's own A2A auto-configuration stays excluded — `A2aSurfaceDisabledByDefaultIT` in
  the `runtime-a2a` module, which asserts neither the embabel-smith beans nor the library's register with the flag unset. The
  studio's pair (`NoA2aEndpointIT`, `A2aEndpointWhenEnabledIT`) went with the studio's drop of A2A
  hosting; `CodingToolGroupsAbsentIT` remains as the studio's side of the coding addon's provided edge.
- The callable names a skill's tools reach the model under are pinned by test; the validator's refusals of
  unresolvable and unbuildable references are pinned in
  [`spec-format.md`](../reference/spec-format.md) §Evidence. No test is named in the source for the container naming
  (`<agent>-skills`, `shared-skills`) itself.
- **Live-only run receipts, measured by hand 2026-11-28 against the executable jar and the run command this
  module has since retired** (same five arguments now go to a boot whose `EMBABEL_SMITH_SOURCE` and
  `EMBABEL_SMITH_TRUST_TIER` name them, or to `AgentSpecRunService.run(source, goal, input, planner, tier)`):
  `codebaseMapped` in PT3M11 with `readFile` called 42 times and no property set, boot line
  `ours by default [file] … decided by {file=no switch set (documented default)}`; `codeChangeApplied` in
  PT35.4S, proved by the file rather than the log — `notes/todo.txt` gained the requested line;
  `buildVerified` at the high tier in PT16.2S with
  `runCommand` called three times and the report reading `ours switched on [shell]`, and the same command at
  the default tier refusing and running nothing; `arithmeticAnswered` at the high tier in PT2.8S with no tool
  property set, and the default tier refusing first. Commands and expected output:
  [`../guides/quickstart-runtime.md`](../guides/quickstart-runtime.md) §Walk the two tier paths.
- **Live-only, one leg each, 2026-11-28:** the four-planner sweep on the staged generic spec — `GOAP` and
  `SUPERVISOR` selected `orient` then `select` and were killed at a 420s cap after 419 s wall, at 101 model calls
  (44 `listResources`, 32 `activate`, 24 `readResource`, 1 `listFiles`) and 77 (42 / 18 / 16 / 1) respectively;
  `UTILITY` and `HYBRID` selected nothing and ended `STUCK` in 3s and 4s at 0 calls. The line `carries scripts,
  not executed` appears seven times — once per definition — in every leg that terminated, including a tier
  refusal, and zero times in the legs the cap killed. Those legs predate the `planner: <NAME>` line (it landed
  2026-11-28 in `fe1a127` and `a3f5650`), and a leg's only planner text was the platform's own logger names — a
  `--planner HYBRID` leg against a source whose manifest named a `defaultPlanner` behaved like the `STUCK` legs
  and said nothing about the override — so read them as runs whose strategy came from the flag, not as runs
  whose report named one.
- **Live-only, unresolved:** the generic spec's `taskReported` ends inside `select`'s tool loop at a 420s cap:
  `executing orient` once, `executing select` once, nothing after, and all 104 skill-tool calls sit inside
  `select`'s loop (44 `shared_skills_listResources`, 36 `shared_skills_activate`, 24
  `shared_skills_readResource`); the leg ended with `LLM action:select: attempt 6 timed out after 60,000ms` on
  retry 6 of 10, never terminating, so it reported nothing about the skill being unusable. The staged skill was
  `release-notes`, a name appearing in none of the spec's prompts, and the reads include that skill's own
  `references/severity-rules.md`, so both kinds of content it carries reached the model; its
  `scripts/changes.py` reached the model as text through `readResource`, not as a callable tool — with
  `embabel-smith.tools.scripts.engine` unset the run says `select offers no script tool`, so the script channel is
  exercised by the `script` definition's own leg, not here. The same staging converged once in 149 s at
  `goal skillChosen achieved`, with the step files byte-identical to the shipped ones — `select` still declaring
  `references: [workspace-inventory]` — after one 60 s timeout that its first retry recovered from, which is
  that prompt failing to converge on this endpoint rather than a property of the channel. Tracked in
  [`../evidence/backlog.md`](../evidence/backlog.md). That the reach of a step is the container rather than
  the declared name is settled offline: `AgentSpecSkills.at()` builds two `Skills` containers for a definition, and
  a step is attached to the container that answers what it declared, so a skill added to the folder's `skills/`
  is an addition to the source, not an edit to the spec.
- **Live-only:** a group switched off achieves its goal anyway — one leg, 2026-11-28,
  `goal codebaseMapped achieved in PT2M16.1S`, with 34 activation calls, 9 `listResources`, 9 `readResource`
  and no `listFiles`. The rule it demonstrates is in
  [`trust-and-lifecycle.md`](trust-and-lifecycle.md) §A switch-off is not a tier refusal.
- **Unproven offline:** that no shipped route prints an `offered=` line — that surface exists only in the
  runtime module's live test, so what a run shows instead is `calling tool math` and `multiply` beside the
  boot's `2 tool groups: file, math`.
- The two example specs the run behaviour above is demonstrated against: `agent-specs/coding-agent` is the
  **concrete instance** — three definitions, each naming a subject matter (locate files, patch files, check a
  build), two steps sharing one folder skill and one carrying a definition-local skill beside it, so its claims
  are about resolution (which container answered, own copy shadowing a shared one, a reference never changing
  the plan). `agent-specs/skill-first-agent` is the **generic spec** — seven definitions (`orient`, `select`,
  `plan`, `act`, `script`, `verify`, `escalate`), every hand-off a named type (`RunBrief`, `SkillDirective`,
  `ActionPlan`, `WorkLog`, `ScriptEvidence`, `Verification`, `OpenQuestion`, `TaskReport`), and no step prompt
  naming a subject matter: a grep for domain nouns across those prompts is empty once word boundaries are used
  (a boundary-free grep chases ghosts — `folder` contains `order`, `reported` contains `repo`). The named types
  are what make the chain typed rather than merely ordered, since the format has no ordering to test. The folder
  shipped as `skill-interpreter` and was renamed on 2026-11-29, so dated receipts older than that name the old
  path. **Attribution rule:** a failure in one spec is not a failure of the channel — a poor generic-spec report
  is that spec's prompt quality, and the concrete instance passing is no evidence the channel generalises,
  because that spec was written around the skills it carries. Generality is demonstrated only by running the
  generic spec against a skill nobody wrote it for, so those results belong to the spec rather than to the
  runtime.
- A spec needs a `types/` directory to survive validation at all, even an empty one, which is why
  `agent-specs/arithmetic` carries a `types/.gitkeep` no step reads — the rule is `spec-format`'s
  `LAYOUT_MISSING_TYPES` ([`spec-format.md`](../reference/spec-format.md) §Validation), measured 2026-11-28 against two
  staging directories differing in that one directory alone: the one with `types/` deployed the spec, the one
  without printed the empty-source line.
- Whether the tier gate should consider only the planned steps — open,
  [`../evidence/backlog.md`](../evidence/backlog.md).
- The A2UI surface's contracts — one surface over any spec, the refusal renderings, the byte-identical
  re-render, the no-model-call emitter, the approved-catalog check, the offering filter and the same-origin
  serving — pinned by `A2uiEmitterTest`, `ActionStartsANewRunIT`,
  `SurfaceOffersOnlyWhatARunWouldAcceptTest`, `SurfaceIsServedSameOriginIT` and
  `ServesNothingBeyondTheSurfaceIT` in `modules/runtime/runtime-a2ui`. The A2A reply contract — the
  renderer's offer decides surface versus text, the declaring spec's flow rides the one endpoint, the
  card offers exactly the goals the endpoint runs — pinned by `ReplyFollowsTheRendererOfferIT` and
  `DeclaringSpecSharesTheSurfacePathIT`.
- The reply-streaming chain — the run's own model call reaching the endpoint as a stream with the boot
  probe excluded, the draft projecting the reply text out of the structured envelope, and the sink's
  register-and-detach lifecycle — pinned by `RunStreamCarriesTheReplyIT` (offline, against a fake streaming
  endpoint, asserting the A2A stream's progress Messages carry the draft) and `RunProgressEventsTest` in
  `modules/runtime/runtime-a2ui`; the sender's native-output
  gate, its blocking fallback and the registry's sink and thread-scope semantics by
  `StreamingPublishingMessageSenderTest` and `TokenDeltaRegistryTest` in
  `modules/runtime/runtime-common`; the studio's build stream — deltas in flight, the refusal as
  the stream's answer, the boot without the switch — by `BuildStreamControllerTest` in
  `modules/studio`; the shell's draft bubble — typed
  in flight, gone when the run ends — by `shell-layout.test.js` in the surface's frontend suite.
- The terminal surface's contracts — the source-wide tier gate in the listing, the retired-spec
  exclusion, the goal-and-input gate, the pending-turn-until-completion presentation, the
  declared-response rendering with its collapsible fields and transcript-held scroll, the transcript
  as the session's history, the async run and its trace record — pinned by `TuiGoalListingTest`,
  `TuiSessionTest`, `TuiRunExecutorTest`, `TuiRenderTest` (the chat view against the
  `golden/chat-response.txt` fixture) and `TuiBootsWithoutAWebLayerIT` in
  `modules/runtime/runtime-tui`.
- The CopilotKit surface's contracts — the chat turn reaching the engine and the stream ending once
  the run does, the declaring spec's widget riding an `ACTIVITY_SNAPSHOT` while an undeclared spec
  gets the text triple — pinned by `CopilotKitRunIT`
  (`aChatTurnComesBackAsAnAgUiStreamThatEnds`, `theDeclaringSpecAnswersWithASurfaceEvent`,
  `theUndeclaredSpecAnswersWithATextReply`) and the controller suite (`CopilotKitControllerTest`,
  `GoalsControllerTest`, `GreetingControllerTest`, `RunProgressEventsTest`) in
  `modules/runtime/runtime-copilotkit`.
