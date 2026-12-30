---
title: "The embabel-smith runtime product"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/AgentSpecRunService.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RuntimeCore.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/LifecycleSidecar.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/LifecycleBlockedException.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/trace/TraceRecorder.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/trace/JsonlTraceStore.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/SmithFormStepSpec.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/SmithGoalSpec.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/FormAwaitable.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/FormParkAction.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/FormAwaitableSerializer.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/FormStepAutoConfiguration.java"
  - "modules/runtime/runtime-common/src/test/java/org/iromu/embabel/smith/runtime/core/FormStepIT.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/StepSpecAssembler.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/AgentSpecSkills.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RuntimeSkills.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RemoteSkills.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ScriptEngineConfig.java"
  - "modules/skills/skill-scripts-js/src/main/java/org/iromu/embabel/smith/skill/script/GraalJsSkillScriptExecutionEngine.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RecordingScriptExecutionEngine.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ScriptCallLog.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/ServedRunConfiguration.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RunBounds.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RunOutcome.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RePlanEvents.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RePlanEventConfiguration.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/streaming/ReplyStreamingAutoConfiguration.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/streaming/TokenDeltaRegistry.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/streaming/StreamingChatClientLlmOperations.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/streaming/StreamingPublishingMessageSender.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/web/PlatformEndpointsAutoConfiguration.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/web/PlatformEndpointsGate.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/web/PlatformEndpointsProperties.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails/PromptInjectionGuardRail.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails/GuardRailFactory.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails/ReplyGuardrailChecker.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails/SideEffectGuardrailEngine.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails/TypedObjectGuardrailChecker.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails/SkillKnowledgeAlignmentChecker.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/guardrails/SkillPrescriptions.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/StagedDirs.java"
  - "modules/trace/src/main/java/org/iromu/embabel/smith/trace/TraceStore.java"
  - "modules/runtime/runtime-common/pom.xml"
  - "modules/runtime/runtime-common/src/test/java/org/iromu/embabel/smith/runtime/core/ResolvedToolGroupsIT.java"
  - "modules/runtime/runtime-common/src/test/java/org/iromu/embabel/smith/runtime/AgentSpecRunServiceGoalChoiceTest.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/remote/RemoteActionBridge.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/remote/RemoteBridges.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/remote/RemoteBridge.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/remote/AdvertisedAction.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/remote/BridgeState.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/remote/ExecuteResult.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/eval/StepSpecAssembler.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/run/RunController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/remote/RemoteController.java"
  - "modules/runtime/runtime-a2a/src/main/java/org/iromu/embabel/smith/a2a/EmbabelSmithA2aApplication.java"
  - "modules/runtime/runtime-a2a/src/main/resources/application.yml"
  - "modules/runtime/runtime-a2a/pom.xml"
  - "docs/architecture/runtime.md"
  - "docs/architecture/modules.md"
  - "docs/architecture/trust-and-lifecycle.md"
  - "modules/runtime/runtime-common/src/main/resources/application.yml"
  - "modules/trace/src/main/java/org/iromu/embabel/smith/trace/TraceRecord.java"
  - "modules/runtime/runtime-common/README.md"
updated_at: "2026-12-30"
---

# The embabel-smith runtime product

`modules/runtime/runtime-common` is the product's engine: a **library** (not a command, and no longer an
application) that ingests agent specs from a source (`file:` or `git:` URI, see [[spec-sources]]),
runs an exported goal over them, enforces trust tiers and the lifecycle state, and records every run
as a JSONL trace. It ships no launcher and serves nothing itself — the served surfaces are sibling
modules that depend on it and run the engine in-process ([[a2a-endpoint]], [[a2ui-surface]],
[[cli-surface]]). It extracts POC 1's no-code ingest + run and
generalizes it to **multi-agent** (POC 6), adding POC 10's trust tiers and a per-run trace.
Everything executed is *data* (the specification YAML): ingestion deploys the specifications' step specs onto the
Embabel `AgentPlatform`, planning uses a non-model planner (default GOAP), and only the action
bodies invoke the model ([[runtime-run]], [[no-code-ingestion]]).

## How you run it

The engine is started by nothing itself — it is a library. The served surface is
`modules/runtime/runtime-a2a`: `EmbabelSmithA2aApplication.main` boots a servlet host and stays up — it
reads **no arguments**. It does, however, **state** two things before the context reads any config:
`spring.main.web-application-type` as `servlet` and `embabel-smith.a2a.enabled` (default `true`,
`EMBABEL_SMITH_A2A_ENABLED` overrides) as system properties. That is why the surface's `application.yml`
carries no `web-application-type` at all — because Spring Boot's AOT pass decides the web type at build
time, and a key only a config file carried would read there as a host with no opinion. What a caller
used to pass as flags it now expresses as a request against the served surface, or as a call into
`AgentSpecRunService` from a process that embeds this module. The two ways to make a run are:

- **Over the served surface** — `POST /a2a` with a JSON-RPC `message/send` (the A2A endpoint, see
  [[a2a-endpoint]]), plus the platform's own introspection endpoints (`GET /api/v1/platform-info` and
  its `/agents /goals /actions /conditions /models /tool-groups`, and the process-status and SSE
  routes behind the platform's `embabel.agent.platform.rest.process-*-enabled` switches).
- **In-process** — call `AgentSpecRunService` directly from anything that embeds this module (the
  studio's `run/RunController` does exactly that).

There is no `smith run` command anywhere. The runtime's `cli/` package (`SmithCommand`, `RunCommand`)
was retired, not relocated, because one artifact cannot both run-and-exit and serve-and-stay-up:
Spring Boot's AOT pass decides the web application type when the native image is built, so a binary
that serves cannot also be a one-shot command. The substance of the retired command is
`AgentSpecRunService`, and the CLI surface's `run` command drives it ([[cli-surface]]). Everything the
old flags carried is now environmental:
`SERVER_PORT`, `EMBABEL_SMITH_SOURCE` (`folder:<path>` or `git:<url>[#ref]`), `EMBABEL_SMITH_TRUST_TIER`
(`HIGH` default, or `STANDARD`), `EMBABEL_SMITH_TRACE_DIR` (default `~/.embabel-smith/traces`, file `runs.jsonl`),
`EMBABEL_SMITH_SKILLS_DIR` (the skills folder, default `classpath:skills`), and
the model env vars — nothing baked. The trust tier gates a run: it is refused when a specification declares
tool groups the configured tier does not allow ([[trust-tiers]]). What resolves at all, before any tier is
consulted, is narrower than the addon list: this module carries the edge to the coding addon
at `test` scope — the engine's own tests resolve the pair on their test classpath — and the served
surface declares it `provided`, and the measured answer for a boot that carries the addon is that
`file` and `math` resolve and nothing else does — `shell` included, because the addon registers its
process-spawning group only when an operator asks for it. `core/ResolvedToolGroupsIT` pins
that per-role answer as behaviour rather than as a list of properties.

The model endpoint is env-driven, as in the POCs ([[model-endpoint]]), and **the
runtime applies no endpoint gate**: `application.yml` feeds all three providers an inert but
well-formed default (`…:sk-embabel-smith-no-endpoint`, `…:http://127.0.0.1:9/v1`) so the app boots with
nothing set, and an unconfigured endpoint surfaces as a *failed run* rather than as a named
configuration error listing missing variables. The structured
`MODEL_NOT_CONFIGURED` refusal is a studio-layer concern (`model-endpoints`'s `ModelEndpointConfig`,
consulted by the studio's controllers). `docs/architecture/runtime.md` §"The model endpoint" is the authority
for that. `docs/architecture/modules.md`
states the detection order for the env-driven apps: any `OPENAI_CUSTOM_*` variable set selects the
OpenAI-compatible endpoint, else `OPENAI_API_KEY` the bundled OpenAI catalog, else `ANTHROPIC_API_KEY`
Anthropic's, else no provider is configured at all.

## What the config file decides

`src/main/resources/application.yml` is the deployment's answer sheet, and three of its blocks do more
than record a preference.

- **Guardrails** (`embabel.agent.platform.guardrails`): `user-input` names
  `runtime/guardrails/PromptInjectionGuardRail`, `assistant-message` is
  deliberately empty — nothing checks the model's output — and `fail-on-error: true` so an
  unloadable class fails the boot instead of being logged and skipped. The registry is component-scanned,
  so naming a class there is the whole install: **delete those three lines and the boot has no guardrail
  at all**, not a default set. This is the host-level registry; the specification-declared `guardrails` lists
  are enforced at the run-level seams instead (§Guardrails and alignment checks).
- **Tool loop**: `max-iterations: 20` and `tool-not-found.max-retries: 3`. The file's
  own comment records that `max-iterations` is unread on the platform's 1.5.6 classpath, so the
  retries knob is the live one.
- **Run budget**: `embabel-smith.runs.budget.cost: 2.0`, `.actions: 50`, `.tokens: 1000000` —
  `Budget.DEFAULT`'s own values, so a host that composes no run service of its own runs under the same
  numbers. What makes them bind is `core/RunBounds` (§Budgets that stop a run).

The shutdown keys are not here: `server.shutdown: graceful` with `spring.lifecycle.timeout-per-shutdown-phase:
30s` (Boot's own default written down) live in the served surface's own `application.yml`
(`modules/runtime/runtime-a2a`), where a served `message/send` blocks until the run ends and a stop
must drain in-flight work rather than abandon it; `docker/docker-compose.yml`'s `stop_grace_period` is
set against that number.

The platform introspection endpoints named above are not this module's at all: they come from
`embabel-agent-starter-webmvc` plus `spring-boot-starter-web`, which `modules/runtime/runtime-a2a`'s
pom names, and nothing in either module's `src/main` writes a controller, so a dropped declaration is
invisible to a compile and shows up only as a 404. `a2a/PlatformEndpointsIT` in the `runtime-a2a` module closes that:
it reads the introspection paths by their answers, and the process status/kill/SSE trio by the
registered handler mappings — a 404 from `/api/v1/process/x` carries the same body an unmapped path
does, so a status code cannot prove the controller is on the host. The paths now carry switches the
library gives none of them: `web/PlatformEndpointsAutoConfiguration` gates both rows with
`embabel-smith.platform-endpoints` — the gate is open by default, but `enabled=false` refuses every
path the starter serves, `platform-info.<id>` refuses one introspection path at a time, a stated
path outranks the family default, and a refused path answers the server's own 404 with the mappings
still registered. The gate stays out of every host that does not carry the starter;
`PlatformEndpointsGateIT` proves it over HTTP (9cf03332). See [[a2a-endpoint]].

## Ingest + run

`AgentSpecRunService` (a plain class — the served A2A surface and the studio both embed it) owns
the flow: parse + resolve the source, ingest, run, record. `RuntimeCore.ingest(source)` reads every
specification, builds a
shared `DataDictionary` from the built-in I/O types plus every specification's intermediate types
(deduplicated by name — the shared type is the cross-spec composition glue), assembles step specs,
and deploys one agent. A source with no specifications, or two specifications exporting the same goal name, is an
error. `run(...)` checks the trust tier before execution, resolves the planner, chooses the goal,
and runs it. One platform behaviour worth knowing: action errors (e.g. a model-call failure) are
**rethrown** to the caller rather than recorded on the process, so `run()` converts them into a
failed `RunOutcome`.

**The runtime's own skills ride every step.** `embabel-smith.skills-dir` (default `classpath:skills`,
env `EMBABEL_SMITH_SKILLS_DIR`) names the folder `core/RuntimeSkills` scans at ingest; the
`runtime-skills` container it builds is offered to every step of every agent — declared or not —
unless the specification already carries that name. The location is one of five forms: a filesystem path, a
`classpath:` location, a `file://` location, a git repository over http(s) (a GitHub tree URL
`https://github.com/<owner>/<repo>/tree/<ref>/<path>` clones the repo at `<ref>` and scans `<path>`;
any other repository URL is cloned whole), or a `skills-lock.json` whose every skill is fetched at
its pinned commit and assembled into one folder — `core/RemoteSkills` does the fetching. A
classpath location inside an archive has no file form for the loader to read, and that refusal is
named rather than left as an empty scan (`RuntimeSkills.java:162`). A lock's assembled-folder cache
carries a completion marker written after the fetch loop and required by the cache-hit check, and
the failure branch deletes the whole cache, so a lock fetch interrupted mid-loop can never leave a
partial cache that every later run accepts as complete. Every served surface's boot
binds the folder and hands it to the run service the way it hands the script engine (15c282a0).

**A message that names no goal gets the engine's choice.** Goal resolution is `chooseGoal`: a named
goal always wins; a source exporting one goal runs it; a source exporting several ranks the deployed
agent's own `Goal` objects against the message with Embabel's `Ranker` and runs the top one, logging
the choice and its score. A boot without the ranker bean keeps the old refusal — *the source exports
multiple goals: … Name one explicitly to run it* — and a ranking that comes back empty is a refusal
too. Every host passes its ranker through: the served surfaces and the studio each construct the run
service with `rankers.getIfAvailable()`. `AgentSpecRunServiceGoalChoiceTest` pins the three shapes.

The service's API grew with the config it now reads. Alongside the older forms it takes constructors
accepting a `SkillScriptExecutionEngine`, a `Budget`, a `RunPosture.Configured`, Embabel's
`Ranker` and the skills folder — the engine the host chose for skill scripts, the run's bounds, the
guardrail classes this boot named, the goal chooser, and the folder every step is offered skills
from. `RunResult` (nested in `AgentSpecRunService`) carries seven
components — `success`, `output`, `outputJson`, `error`, `trace`, `notes` and `presentation` —
`notes` being the lines ingest has to state, a refused skill folder or a reference that did not
resolve, which a caller otherwise never sees because they belong to neither the output nor the error,
and `presentation` the specification's presentation declaration for the goal that ran, `null` when no installed
specification exports it, which the A2UI surface renders ([[a2ui-surface]]). `core/RunOutcome` carries
`plannerChoice` — the planner that ran and the setting that won. Each run also prints a posture block to
stderr prefixed `[embabel-smith]` before it executes, so the knobs in force are on the console and not only in the
trace file someone has to open later.

Every run attempt emits a trace — including ones that fail *before* resolution or ingestion (bad
source URI, ingestion error, ambiguous goal selection): the record carries the source URI with
`specification` null. And a trace-write failure never changes the run's result — tracing observes, never
intervenes: the record is dropped, but the caught failure is logged at WARN with its stack trace, so a
missing record still leaves evidence of why.

## Form steps and goal staging

Two new step types extend the spec format: **form** steps that park a run for human input, and **goal**
steps that carry export declarations. Both are registered as additional subtypes in `YmlStepSpecRepository`
(`RuntimeCore.java:187/:406`).

A **form step** (`SmithFormStepSpec`, `STEP_TYPE="form"`) stages under the form kind. Its emit resolves
the output type from the `DataDictionary`, builds a `FormAwaitable` (one control per declared property plus
a Submit button) and a `FormParkAction` (extends `AbstractAction`, throws `AwaitableResponseException` through
`ActionRunner`'s type-agnostic catch), parking the run at `WAITING`. The host resumes with
`RuntimeCore.resume(processId, submitted)`; `resumedOutcome` handles `COMPLETED` vs non-`COMPLETED`.
`startingData()` builds `UserInput` + declared starting types deserialized from the run input string.
`parkedMessage()` makes `WAITING` read as waiting, not failure. `FormAwaitableSerializer` (implements
`BlackboardEntrySerializer`, `MARKER="embabel-smith-form-awaitable"`) enables restart survival by DTO
serialization; `FormStepAutoConfiguration` offers it `@ConditionalOnMissingBean`. `FormStepIT` proves
park/resume/checkpoint and host-restart.

A **goal step** (`SmithGoalSpec`, `STEP_TYPE="goal"`) stages goals carrying export declarations
(remote/exportName/startingInputTypeNames); plain goal copies verbatim (byte-identical to upstream). Entry
binding stays output-derived. `SmithGoalSpecTest` pins five shapes: export, input binding, byte-identity,
YAML deserialization.

## Subagent composition

The `subagents→tools` slot maps a specification's declared subagents onto the platform's delegation surface:
`Subagent.byName` for class-binding types, smith-built delegating tool for dynamic types. The target specification
deploys as a named agent; the source agent stays the planning surface. `StepSpecAssembler` merges subagent
tools (:60-64). `SubagentCompositionIT` proves end-to-end routing: named agent deploy, tool offer, dynamic
consuming type, ghost name.

## The lifecycle gate

A specification whose `lifecycle.yml` says `retired` is **not ingested at all**: `RuntimeCore.ingest` skips it
before deployment (the `LifecycleSidecar.retired` test in `core/RuntimeCore.ingest`), because a retired specification left on the platform keeps its
actions plannable from a live specification's goal. A specification with no `lifecycle.yml` has no recorded state, which
stays runnable; a source whose specifications are *all* retired reports an empty source.

A run that asks for a goal exported only by a retired specification throws `LifecycleBlockedException`
(`core/LifecycleBlockedException.java`), carrying the stable message prefix
`Run blocked by lifecycle state` plus the specification's name. That type is deliberately **not** a
`GoalNotFoundException`: retirement makes the goal genuinely absent, and a goal-not-found message would
be indistinguishable from a typo — and the improvement loop reads failures by their message prefix, so
it would classify a policy outcome as a spec defect and start refining prompts against it. The documented
revival is an explicit rebuild, which republishes the specification and leaves `retired`; there is no runtime
override. The block follows the trust-tier convention, and `AgentSpecRunService` catches the three
together (`GoalNotFoundException`, `LifecycleBlockedException`, `TrustTierBlockedException`) as run
failures rather than crashes.

**Resume honours the gate too.** A run parked before its specification was retired is not delivered from the
pre-retirement ingest record: `resume` re-reads the specification's current lifecycle state and refuses the
parked run, so retiring a specification revokes its parked runs (`ebfd278c`). A resumed run is checked the
same way a fresh one is — see the guardrail section below.

The lifecycle vocabulary is **duplicated rather than shared**, and `docs/architecture/trust-and-lifecycle.md` §"Lifecycle state" is the authority. The builder owns it — `builder/lifecycle/LifecycleState` is the four-valued
enum and `LifecycleStamper` writes it — while the runtime reads `state` **as a string** and compares it
only against its own local `RETIRED` constant, so the reader never depends on the writer; the loop's
`builder/improve/Detector` likewise matches `LifecycleBlockedException`'s message prefix
(`Detector.LIFECYCLE_BLOCK_PREFIX`) rather than importing the class. The settled plan is to move those
types down into a shared contract module *when a second reader appears*, not to add a builder→runtime edge
meanwhile (`docs/architecture/modules.md`). The contract between the modules is therefore one state string
and one message prefix — renaming either is a change in both places.

## Guardrails and alignment checks

`runtime/guardrails/` is the enforcement half of the format's `guardrails` declarations
([[output-guardrails]]), wired at the run-level seams in `RuntimeCore`. A specification's agent-level and
step-level lists compose as one union the runtime collects in declaration order; the platform
exposes only the final result after the tool loop, so the seams are run-level, not per-step.

- **Reply** — `ReplyGuardrailChecker` validates the delivered output after the run and before the
  result is returned, once per run and on the final result only, with the run's blackboard handed to
  each rail as fact-grounding context. The whole union is evaluated before halting: advisory
  severities log and the run continues, a CRITICAL stops delivery only after every applicable rail
  has been checked.
- **Side-effect** — `SideEffectGuardrailEngine` wraps the skill-script execution engine at the
  tool-call boundary; a detection is disclosed in the log at its severity and never refused, because
  the call has already run. The runtime-wide skills folder rides the specifications' unioned side-effect
  rails instead of a raw engine, so the runtime's own scripts are checked under the same rails.
- **Typed-object** — `TypedObjectGuardrailChecker` renders the run's declared converted outputs off
  the blackboard and validates them there (the jakarta path cannot observe a spec-generated
  `DynamicType`); input bindings are not checked, and checks run on delivered runs only.

`GuardRailFactory` dispatches on `target`: reply builds an `AssistantMessageGuardRail` rail (secrets
by regex; policy, hallucination, permissions, calculation and generic until their rules are wired),
side-effect and typed-object defer to their seams, and model-based stays pending the per-interaction
seam — the runtime logs the skip at each seam rather than failing silently. Only the `secrets`
concern carries a built-in detection today; the declared `pattern`, `expression`, `prompt` and
`severity` are carried but their enforcement wiring is pending.

The sibling at the same delivered-output site is **skill-knowledge alignment**
([[skill-knowledge-alignment]]): `SkillKnowledgeAlignmentChecker` validates the delivered output
against the skill documents the run activated — four CRITICAL hard-claim detectors fail the run
before delivery, three WARNING soft signals log without blocking. `SkillPrescriptions` snapshots the
skill texts at ingest time and `IngestedSource` carries the snapshot, so the check reads what its own
ingest saw; `RuntimeCore` wires the check at the delivered-output site on both the fresh and resumed
paths. A resumed run whose guardrail specification cannot be resolved **fails closed** rather than delivering
its output unchecked.

Staged directories have a cleanup owner: `core/StagedDirs` puts the steps, subagent and skills-clone
dirs that back lazily-read repositories under one per-module shutdown sweep, so a long-running host
does not grow `/tmp` per request — one hook per module, not per ingest.

## Per-run model pinning

`AgentSpecRunService.run(sourceUri, goal, input, plannerOverride, tier, model)` takes a sixth
argument: the LLM every action step runs on. `RuntimeCore.ingest(source, model)` passes it to
`StepSpecAssembler.assemble(specDirs, targetDir, model)`, which writes an `llm.model` key into each
step as it copies that step into the flat staged step directory. The pin is a property of the *run*,
not of the specification: the source specification on disk keeps exactly what it had, and a step that already declared
an `llm` block keeps its other keys with only `model` replaced. A blank model leaves every step on the
model its own YAML names, which is what the served surface does — the A2A handler calls the
five-argument overload, so a served run pins no model and each step keeps its own. The studio is the
caller that pins:
`run/RunController` passes `request.model()`. The builder keeps its own copy of the assembler
(`builder/eval/StepSpecAssembler.java`) with the same model argument. A run may also pin a **role**
from the work-kind vocabulary rather than a model ([[llm-role-ontology]]); resolution order is
`modelSelectionCriteria > model > role`, a pinned model outranks a pinned role, and a step's own
declaration outranks the run's pins. `RuntimeCore.modelNotes()`
names each step whose declared model or role is overwritten by the run pin, so a caller sees which steps were
pinned rather than only that a pin was applied.

## The remote-action client

`runtime/remote/` is the product's client for a remote-action sidecar — the three-endpoint contract
POC 16 proved (`GET /api/v1/actions`, `GET /api/v1/types`, `POST /api/v1/actions/execute`) — written
on plain `java.net.http.HttpClient`, so no remote library enters the product. It calls two of the
three: the catalog call is the reachability probe and the execute call runs an action, while
`GET /api/v1/types` is deliberately not fetched — the pane's one text box feeds only a `UserInput`,
and `AdvertisedAction.singleUserInput` marks an action declaring anything else as not runnable.
`probe()` decides reachability from the *response*: a 2xx whose body is not a JSON array is
unreachable, and a sidecar that never answers is a returned `BridgeState` rather than a thrown
exception, because an absent process is a state a pane has to display. Two settings behind that are
fixed rather than configured: **3 seconds to connect and 10 for the request** (`CONNECT_TIMEOUT` /
`REQUEST_TIMEOUT`) — the bridge list renders when a pane opens, so a timeout knob nobody asked for
buys a UI that can hang on a host that accepts the socket and never answers. And when the failure
carries no message (on this JVM `java.net.ConnectException` arrives with a null message all the way
down the cause chain) the reason kept is the exception's **own name**, which is what lets a reader
tell "refused the socket" apart from "answered with something that was not a catalog". `execute()` returns an
`ExecuteResult` in one of three states — executed with the sidecar's `content`, refused carrying the
sidecar's own status and untouched body, or unreachable. `RemoteBridges.parse` reads the operator's
comma-separated `name@url` list and reports the entries it cannot parse instead of inventing a name
or a host; `RemoteBridge`, `AdvertisedAction` and `BridgeState` are the shapes. `BridgeState`'s
compact constructor refuses the two corrupted shapes at the seam: a reachable state carries no failure
reason, an unreachable one no advertised actions, and either violation throws at construction rather
than rendering — a pane would otherwise display a bridge that is both failing and advertising. The
tests are offline, against the unified `SidecarStub` fixture in `testsupport`'s test-jar —
the one the studio's Remote controller test drives too, so both sides of the seam agree on the
stub's paths.

Its only consumer is the studio's `remote/RemoteController`, which holds no HTTP of its own — the
studio's `StudioArchitectureTest` ArchUnit rule fails the build when any studio production class
depends on `java.net.http`, which is why the client lives in this module. That controller never starts a
sidecar and never accepts an address from a request: a request names a configured bridge, and a name
configuration does not define is refused before anything is contacted.

**Planning over a remote action is not a product capability** (`docs/architecture/trust-and-lifecycle.md` §"Remote action bridges"). The bridge can report that a sidecar offers an action, and it can run that action because a
person named it; it cannot put a remote action into a GOAP plan. The specification format has no step kind that
can name a remote action, so there is nothing for a planner to select; `embabel-agent-remote`, which
supplies `RestAction`, is not a dependency of any `modules/` module and must not become one before that
format decision; and remote actions would have to be registered into the platform the planner
searches, which the ingest path never does. The bridge is a pane feature, and the planning half stays
POC-only ([[runtime-adapter]]).

## The JSONL trace

Every run appends one JSON object (one line) to the trace store: `runId`, `timestamp`, `source`
(uri / pinned ref / resolved commit), `specification` (the specification exporting the goal + its content hash),
`goal`, `input`, `planner`, `trustTier`, `steps` (one per executed action: name, status,
durationMs, a 500-char `outputExcerpt`), `success`, `error`, and `outputExcerpt`. `specification` is `null`
when the goal was not found; `steps` is empty when the run never executed (tier block, goal not
found, no plan). Readers are corrupt-line-tolerant — a malformed line is skipped and reported, not
fatal. A record that cannot be written leaves the run's outcome unchanged, but the caught failure is
logged at WARN with its stack trace, so a run whose record went missing still leaves evidence of why
(`AgentSpecRunService`). The write seams refuse the two silent corruptions at the door:
`JsonlTraceStore` rejects a `null` record, because appending one would put the literal line `null`
into the file and `read()` parses it back without a warning, and `TraceRecorder` rejects a
non-positive excerpt limit, because a zero limit would quietly empty every excerpt the traces carry.

A status poll no longer deserializes the whole history: `TraceStore` gains `findRun(runId)`, which
both A2A handlers' `tasks/get` and `tasks/cancel` call; `JsonlTraceStore` overrides the
read-everything default with a candidate scan that deserializes only the lines carrying the id and
reads a corrupt candidate as no match. The trace record's tier and the block message lower under
`Locale.ROOT`, so a Turkish-locale JVM no longer writes `hıgh` where consumers match `high` —
`PlannerResolver.known` carries the same discipline for the planner name it parses.

The store is an SPI, and the seam does **not** live here: `TraceRecord` (a record) and `TraceStore`
(an interface) are framework-free types in the trace module (`org.iromu.embabel.smith.trace`), which is why the improvement
loop could move from the studio into the builder without the builder depending on the runtime
(`docs/architecture/modules.md`). This module contributes the default implementation,
`trace/JsonlTraceStore`, at `~/.embabel-smith/traces/runs.jsonl`; the studio contributes
`storage/JpaTraceStore` implementing the same
interface, and the builder's improvement loop reads through it in its own tests with
`improve/InMemoryTraceStore`.

Which store a **served** run lands in is decided by `core/ServedRunConfiguration`, `@Import`ed by name
by the surface's launcher (`EmbabelSmithA2aApplication`) rather than component-scanned: it declares this
process's `TraceStore` from `embabel-smith.trace-dir` and the `AgentSpecRunService` a served request
drives, handing that run service the script engine, the budget and the guardrail posture it read from
the boot's own environment, plus the `Ranker` the boot provides when it has one. The A2A wiring carries an equivalent store bean behind `@ConditionalOnMissingBean`, so
this bean wins the process, and `embabel-smith.trace-dir` — now the only trace key; the surface-specific
`embabel-smith.a2a.trace-dir` is gone — is the sole decider: a run the binary
serves lands where the binary's environment points, which is the same file the studio's run list reads.

## Budgets that stop a run

A budget that is only reported is decorative, and on the platform's 1.5.6 classpath nothing reads a
`Budget` to decide whether a run continues. `core/RunBounds.terminationPolicy` (`core/RunBounds.java:56`)
is the enforcement half: when the budget in force differs from `Budget.DEFAULT` it returns
`EarlyTerminationPolicy.firstOf(maxActions, maxTokens, hardBudgetLimit)` (`:64-66`), composed with the
platform's own stuck policy rather than replacing it. `RuntimeCore.boundClause` then appends which bound
fired to the failure message, so a run ended by a ceiling reads as that rather than as a planning failure.
An untouched boot gets `Budget.DEFAULT` by identity and installs **no** policy (`:57-59`) — adding the
platform's own default numbers as bounds would start stopping runs that were never promised a ceiling, so
only an operator who moved a knob gets one.

## Reply streaming

`streaming/` types a run's reply as the model produces it, for the surfaces that listen.
`TokenDeltaRegistry` holds the per-process sinks a running surface registers; a `@Primary`
`LlmOperations` (`StreamingChatClientLlmOperations`) swaps a process's model call to a streaming
sender only when that process's surface listens; and the sender
(`StreamingPublishingMessageSender`) aggregates the stream back into the one reply the blocking call
would have returned — the run's result, trace and tool loop cannot tell the two paths apart. Three
guards keep the swap faithful: a call the model answers with its own native structured output stays
blocking; a stream that errors, times out or ends without a final message falls back to the blocking
call; and a failed sink takes no run down with it. The whole machinery is conditional on
`embabel-smith.stream-replies` (`ReplyStreamingAutoConfiguration`, `havingValue = "true"`, no
`matchIfMissing`): the a2ui and copilotkit boots set it on by default, and a boot leaving it unset —
the studio's included — carries neither bean and keeps the platform's blocking call (b4d3511f,
daaba017). `ScopePropagatingAsyncer` carries the caller's thread scope to the pool thread, so
process-less callers (studio build) hear tokens through `TokenDeltaRegistry.openThreadScope`;
`StreamingChatClientLlmOperations.createMessageSender` checks `threadScope` when no process sink exists.

## The trace seam

The per-step data comes from `AgentProcess.getHistory()` (exactly one `ActionInvocation` per
executed action, in order, with name + start + duration) plus the blackboard (`getObjects()` in add
order — specification-declared types appear as tagged maps, so `String.valueOf` yields a readable excerpt).
The overall outcome comes from `getStatus()` / `getFailureInfo()` / `lastResult()`. On a STUCK run
(no plan reachable) the goal is `null`, so unmet preconditions are read from the deployed `Goal`
(it implements `ConditionStep`) against the final `BlackboardWorldState` — a precondition is unmet
when its key is not `TRUE`. See the module README's "Trace seam" section for the full spike
findings.

Two platform events have no line in that record: a re-plan request, raised by a tool an action called, and
an LLM retry, raised by the LLM-operations layer's own attempt counter. `core/RePlanEvents` is an
`AgenticEventListener` that keeps both as in-memory lines, declared as a bean by
`core/RePlanEventConfiguration`, which the launcher `@Import`s — the platform composes every
`AgenticEventListener` bean in the context, so a host bean is reached by every process it runs. Nothing
here is persisted: `TraceRecordJson` is one strict record per run and rejects an extra field, so these stay
printed lines rather than trace columns. A re-plan line says a request was made, not that a new plan came
of it, and whether the step can run again at all is the step's own `canRerun`, not this event.

## Skill scripts in a run

A specification's skill may carry `scripts/`, and whether a run can execute one is one boot-level switch:
`embabel-smith.tools.scripts.engine` (`core/AgentSpecSkills.SCRIPT_ENGINE_PROPERTY`), read by
`core/ScriptEngineConfig` into the platform's own engine. Unset means `none`, which is Embabel's default
behaviour — the scripts are listed as text and offered as no tool — and the run says so and names the
switch rather than leaving the absence to be mistaken for a tier refusal. The other four values are
`process`, `docker` and `podman` — the three engines `embabel-agent-skills` ships — and `graaljs`; nothing
reads a class name from configuration, and a sixth value is refused at start-up rather than read as
`none`. Note that `process` spawns the host's `node`, so a served run's JavaScript executes outside the
JVM. `graaljs` is the in-JVM arm: it builds the shared module's engine
(`modules/skills/skill-scripts` — the same `GraalJsSkillScriptExecutionEngine` the builder publishes
under `embabel-smith.builder.skill-scripts.enabled`), and its `fetch` is installed only when
`embabel-smith.tools.scripts.fetch-domains` is a non-empty list — a blank list defines no `fetch` at all
([[skill-scripts-graaljs]], [[skill-script-javascript]]). The switch is read from the `Environment`
inside one `@Bean` method rather than gated with `@ConditionalOnProperty`, precisely because a native
image would freeze a condition at whatever the build saw. Output a script prints is capped by
`embabel-smith.tools.scripts.output-cap` (default 16000 characters), applied by `core/RecordingScriptExecutionEngine`
— the wrapper that also hands `core/ScriptCallLog` its one line per script call; the platform itself caps
nothing. Scripts run under a root read as a key rather than as a bound field: `embabel-smith.tools.coding.root`,
the same property the file tools take their root from. It is read as a
key because no main source of the engine imports the coding addon — `test` scope here, `provided` in the
served surface — so a boot running without the addon still boots and still has one root — its own
working directory, which is the rule the addon applies to a blank value too.

## The A2A surface

This module serves nothing itself. The A2A surface lives in `modules/runtime/runtime-a2a`: the
`org.iromu.embabel.smith.a2a` classes live there, that module's pom declares `embabel-agent-starter-a2a`, and
`EmbabelSmithA2aApplication.main` boots a servlet host that answers `/a2a` (on by default — see
[[a2a-endpoint]]). It drives the same
`AgentSpecRunService` over the A2A protocol, so an A2A run is the same run: same tier gate, same planner
selection, one record in the same JSONL trace — which is also what its `tasks/get` reads. The studio
hosts no part of it: it never named the starter itself — the A2A classes reached it through the
runtime's declaration, which moved out with the surface — so `embabel-smith.a2a.enabled` on a studio
boot opens nothing. There is no separate starter any more —
the surface's classes live in a sibling that depends on the engine and runs it in-process, so the edge
points down and no runtime→surface cycle exists. The surface
is an unauthenticated local development endpoint on port 18090, serving five operations over protocol
0.3. See [[a2a-endpoint]].

## Tests

`RuntimeCoreIT`, `PlannerResolverTest`, `AgentSpecTypeMapperTest`, `StepSpecAssemblerTest`,
`TrustTierPolicyTest`, `AgentSpecRunServiceGoalChoiceTest` (the three goal-choice shapes),
`AgentSpecRunServiceIT` (pre-resolution / pre-ingestion
failures still emit a trace; a trace-write failure leaves the outcome unchanged and logs the failure at
WARN), and the trace tests (`JsonlTraceStoreTest`, `TraceRecordJsonTest`, `TraceRecorderIT`,
`TraceRecorderTest`) — offline, using test specifications under `src/test/resources/test-specs/`. The seam
invariants are pinned by `RemoteBridgeShapesTest` (the record-guard shapes, which replaced the deleted
`BridgeStateTest`) and the trace tests' null/limit cases. `LiveRunIntegrationIT` is the endpoint-gated
live run. The script surface is covered by `core/AgentSpecSkillsScriptToolTest` (no script tool with the
switch unset), `core/ScriptEngineConfigTest` (the boot states of `embabel-smith.tools.scripts.engine`, and a
value that is none of the five), `core/ScriptExecutionTest` and `core/ScriptOutputCapTest`. The
skills wave adds `core/RuntimeSkillsTest` (the scan and its refusals), the streaming tests
(`TokenDeltaRegistryTest`, `StreamingPublishingMessageSenderTest`), `web/PlatformEndpointsPropertiesTest`,
and the end-to-end pin of the runtime folder's reach — `ReferenceAwareStepSpecRepositoryTest` reads a
wrapped step's emit through the platform's own resolved-reference field, and `RuntimeCoreIT` reports
both undeclaring steps of a two-spec ingest attached to `runtime-skills` (f9ed6976). The served
surface's tests live with the `runtime-a2a` module — `A2aEndpointOverHttpIT`, `A2aAgentCardIT` (the card compared
whole against a golden `agent-card.json`, pinning `additionalInterfaces`, `preferredTransport`,
`protocolVersion` and skill order), `A2aDeviationRecordIT`,
`A2aSurfaceDisabledByDefaultIT`, `PlatformEndpointsIT`, `PlatformEndpointsGateIT` and
`EmbabelSmithA2aLiveIT`; see [[a2a-endpoint]]. The form-step wave adds `FormStepIT` (park/resume/checkpoint
and host-restart), `SubagentCompositionIT` (named agent deploy, tool offer, dynamic consuming type, ghost
name), and `SmithGoalSpecTest` (export, input binding, byte-identity, YAML deserialization). The
guardrail wave adds `GuardRailFactoryTest`, `ReplyGuardrailCheckerTest`, `SecretsGuardRailTest`,
`SideEffectGuardrailEngineTest`, `TypedObjectGuardrailCheckerTest`, `SkillKnowledgeAlignmentCheckerTest`
and `SkillPrescriptionsTest` (snapshot pinning against a disk edit, the drifted-hash miss,
own-shadows-shared, the runtime-folder fallback), the two end-to-end outcomes —
`GuardrailEndToEndIT` (a multi-step specification's reply union composes from both scopes and halts on a
CRITICAL) and `SkillKnowledgeAlignmentOutcomeTest` (the delivered-output wiring against the
`skill-first-agent` specification's real skill text, on a mocked platform) — plus `RuntimeCoreGuardrailOutcomeTest`,
the staged-directory cleanup tests and the form checkpoint/numeric-validation tests from the bug-hunt
wave ([[adversarial-bug-hunt-2026-12]]).

## References and Jackson 3

`AgentSpecReferences` no longer reads `references.yml`; references come from `ReferenceSpec` declarations in
specification steps. The runtime constructs each declared reference into the platform reference it names (skills,
directory, document, brief), applies unfolding facades when asked, and reports refusals through
`notes()`. `AgentSpecSkills` loads own/shared skills, detects script engines, and reports `scriptState`,
ceiling, and environment.

The lifecycle sidecar, remote skills, and trace record JSON migrated from `com.fasterxml` to
`tools.jackson` (Jackson 3) across runtime-common; the migration is import-level only — no behavioural
change.
