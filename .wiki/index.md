---
title: "Embabel Smith Wiki"
type: "index"
status: "active"
language: "default"
last_commit: "0150bde1c2902cff2d6d2d08179e67faa8f2a55f"
updated_at: "2026-12-30"
---
# Embabel Smith

A **GOAP-based agent builder** on the Embabel platform (v1.5.6, Java 25). One part *builds* a
spec; the other part *runs* one. The POCs under `poc/` prove the idea end to end; the product
modules under `modules/` ([[product-phase]]) turn that proven logic into a working builder and runtime.
This wiki explains how the pieces fit so a newcomer can orient fast and verify claims in code.

## 1. What is this?

Embabel Smith is a multi-module Maven project that proves one idea end to end — **a builder agent
can turn a natural-language description into a deployable, no-code "agent spec", and a fixed runtime
can ingest that agent spec and run it — with zero compilation** — and ships it as a working product:
the POCs under `poc/` are the evidence, claim by claim; the modules under `modules/` are a builder
CLI, the served runtime surfaces, and a browser studio ([[product-phase]]).

An **agent spec** is a small directory of pure YAML (no code, no build step). It is the unit of
capability that the builder emits and the runtime ingests. See [[agent-spec-format]].

## 2. Get started

- **Build & test everything (offline):** `mvn -q verify` — that is the **default reactor**
  (`modules/`); the POCs sit behind `-Ppoc` / `POC=1`. Tests pass with no model endpoint
  because the model-touching ones carry the `live` tag, which the build excludes by default.
- **Prefer the Makefile targets** (`make build`, `make test`, `make test-module MODULE=…`, `make lint`)
  — those are what CI runs. `make test` sources `~/.config/env/llm.env` first, but the tag exclusion
  still applies, so **`make test-live` is the only opt-in** that runs the endpoint-gated tests
  ([[build-tooling]]).
- **Once per clone:** `make setup` installs the pre-commit hooks (gitleaks, whitespace, `make lint`).
  Without it, a fresh clone commits unchecked.
- **Run a POC:** `mvn install -DskipTests` once (so sibling modules resolve), then run one module —
  with `-Ppoc`, since the POCs are outside the default reactor and `-pl poc/...` matches nothing
  without it:
  `BUILDER_PACK_DIR="$PWD/agent-specs/explainer" BUILDER_INPUT="Explain how a coffee machine
  works" mvn -Ppoc -pl poc/poc-1-no-code-runtime spring-boot:run`. Inputs are OS env vars
  (`BUILDER_*`), not `-D`.
- **In the browser:** start the studio. It boots through a splash curtain that checks the model
  endpoint and the database, then a welcome screen, and into a fixed workspace shell — header crumbs
  naming the loaded specification and agent, an icon rail, and a canvas — not a sidebar app with a page inside
  it; a deep link like `/eval` floats that pane over the canvas rather than navigating away
  ([[studio-workspace-shell]]). Its **Process** workspace goes from business documents to a published
  spec, and the **Compose** pane wires one by hand ([[studio-process-workspace]],
  [[studio-compose-editor]]). A step-by-step version with live screenshots is
  `docs/guides/quickstart-studio.md`.
- **Required to run (not to build):** a model endpoint via env vars, **detected** from whichever is
  set — `OPENAI_CUSTOM_BASE_URL` + `OPENAI_CUSTOM_API_KEY` + `OPENAI_CUSTOM_MODELS` (any
  OpenAI-compatible server), or `OPENAI_API_KEY`, or `ANTHROPIC_API_KEY`, plus
  `EMBABEL_MODELS_DEFAULT_LLM` naming the model. Without any of them, endpoint-gated POCs fail with a
  **clear configuration error**, not an opaque model error — see [[model-endpoint]].
- **First files to read:** `README.md`, `docs/index.md` (the map of `docs/`),
  `docs/reference/spec-format.md`, `agent-specs/explainer/` (the sample specification), then
  `poc/poc-1-no-code-runtime/src/main/java/org/iromu/embabel/smith/runtime/SpecRunner.java`.
  To run something rather than read it, `docs/guides/` is the task-shaped half of the docs: one page
  per thing you do, each with prerequisites, the command, what you should see, and what to check when
  it fails.
- **One safe first change:** edit a prompt in `agent-specs/explainer/steps/writeExplainer.yml` and
  re-run POC 1 — you only change data, never code.
- **One tempting dangerous change:** deleting the validate-before-write guard in
  `poc/poc-3-builder-agent/.../BuilderAgent.java` (`writeAgentSpec`). That is the single invariant
  that keeps "generate with no code" safe — see [[validate-before-write]].

Full orientation: [[getting-started]].

## 3. Why does it exist?

It is a research/POC vehicle for the **"specs, not agents"** paradigm on Embabel. The thesis (see
`docs/research/03-embabel-spec-agent-builder-design.md`): Embabel *already* is a specs runtime — a
**spec** is just an **exported goal** (`export: true`), and the platform's non-LLM **GOAP**
planner *is* the spec router. The POCs prove the load-bearing facts (YAML ingestion
without compilation, NL→draft compilation, deterministic builder structure, spec composition, CLI
invocation, retrieval, eval-guided refinement, trust tiers, progressive disclosure, semantic
retrieval at scale, remote/MCP invocation, the spec Composer, the visual builder UI, the
remote-action bridge, GLiNER2 spec classification, spec lifecycle / drift detection, small-LLM
spec selection, and the real semantic `EmbeddingService`).
All three Phase 1 specs-layer components doc 03 lists (registry, composer, runtime adapter) are
built, and every hypothesis gap doc 03 §2 lists — including a real semantic `EmbeddingService`
(POC 20) — is now closed.
**POCs 24–33 probe what comes next**, outside the original claim set: which generation mechanism
produces a usable multi-agent flow ([[generation-approaches]]), whether the portable unit can be an
Anthropic `SKILL.md` instead of a YAML spec ([[skill-generation]]), whether a skill's own JavaScript can
execute inside the agent ([[skill-scripts-graaljs]]), whether the builder can improve the process it
builds with — the verdict there is *not proven* ([[what-the-pocs-prove]]) — whether one generic renderer
can present arbitrary specifications ([[a2ui-surface]], POC 28), whether a second script engine can run a
skill's Python in the same JVM ([[skill-scripts-graalpy]], POC 29 — build the engine, JVM-only),
whether an observation-only control room assembles from what admin-server already serves
([[scada-control-room]], POC 30 — proven), whether a HITL form step wires onto upstream primitives
([[hitl-form-step]], POC 31 — binds), whether specification-declared output guardrails sit at the platform's
three output seams ([[output-guardrails]], POC 32 — settled), and whether delivered output can be
validated against a skill's prescriptions ([[skill-knowledge-alignment]], POC 33 — settled). Two of those
landed in the product: POC 24's measurement is the builder's default technique *and* the reason the build now
weighs two candidate shapes ([[two-candidate-build]]), and POC 25's became the `--target skill`
output ([[skill-output-target]]).
See [[exported-goal-as-spec]] and [[what-the-pocs-prove]].

## 4. What happens when I run it?

Three entry points matter:

- **Run a spec (POC 1):** the fixed runtime loads an agent spec, validates it, ingests the YAML
  with zero compilation, plans a path from `UserInput` to the goal's output type, executes it
  (only the action bodies call the model), and returns the goal output. See [[runtime-run]].
- **Build a spec (POC 3):** the builder agent plans `compileFromDescription → validateDraft →
  writeAgentSpec`. Only the first step calls the model; validate and write are pure Java, and an
  invalid draft is never written. See [[builder-pipeline]].
- **Compose specs (POC 6):** two independent specifications are loaded into one platform and the GOAP
  planner chains an action from each through their shared intermediate type. See
  [[spec-composition]].
- **Author a composite spec (POC 14):** specs are chained on a type-checked canvas and exported
  as a single composite agent spec, which then runs through the no-code runtime. See
  [[spec-composer]].
- **Build a spec in the browser (POC 15):** the visual builder UI — a drag-and-drop canvas that
  loads the spec palette, snaps only type-compatible connections, live-validates the chain, and
  exports the composite over REST — plus a curation-aware **retrieval pane** (POC 18 lifecycle), an
  **author pane** (POC 2), an **eval/refinement pane** (POC 9), and a **curate re-eval** (POC 18).
  See [[spec-composer]].
- **Author a process in the product (studio):** the home **Process** workspace runs
  Discover → Generate → Simulate → Publish over your business documents, and the **Compose** pane
  wires a GOAP flow by hand on a type-checked canvas and publishes it. See
  [[studio-process-workspace]] and [[studio-compose-editor]].

## 5. Where is data saved?

- **Agent specs** live under `agent-specs/<name>/` (samples: `explainer`, `compose-extract`,
  `compose-explain`, `shell-runner`, `reference-heavy`, `coding-agent`, `skill-first-agent`,
  `arithmetic`, `throwaway`, `topic-brief`, `auto-ontology`, `guardrails`). `coding-agent/` and
  `skill-first-agent/` are folders holding several specifications, and a step's `references:` key declares
  what it may borrow — inline for everything the specification does not carry automatically — see
  [[spec-references]]. Two specifications carry an `a2ui.yml` presentation
  declaration — `topic-brief` the bare flow, `auto-ontology` all eight answer properties mapped to
  widgets; `auto-ontology` also carries both runtime-wiring declarations, `tool-groups.yml` and
  `mcp.json`, so the specification is fully self-describing ([[agent-spec-format]], [[coding-tool-addon]]).
- **Built specifications** are written by the builder to `./built-specs/<name>/` (configurable via
  `builder.output-dir`).
- **Blueprints** to author from live in `examples/blueprints/` — six corpora: Aurora, Sentinel,
  TradingAgents, agentic-software-factory, deer-flow, user-guide-validator. `embabel-smith blueprint` (or
  `examples/generate-blueprint.sh`) reconstructs one from a codebase. A blueprint is an *input*, so it
  is tracked; what a run writes under `examples/out/` is not, and is gitignored.
- **Fourteen worked examples** of real upstream agents rewritten as specifications live in
  `examples/embabel/embabel-examples/` — 15 specifications, all valid, three with no plan. See
  [[upstream-example-corpus]].
- **Intermediate types** are pure data in the specification's `types/` directory — no compiled classes.
- The POCs, the runtime, and the `embabel-smith build` builder have **no database** —
  persistence is plain files on disk (the runtime assembles a temp directory per run and leaves the
  source specification untouched). The **studio** optionally adds a **Postgres** database for saved specifications,
  the discovery history, and run traces — hot-swappable from the UI, and the app still boots with
  none: when the configured endpoint is unreachable at startup it falls back to a file-backed H2,
  warns until an external database is set up, and migrates the data out on demand
  ([[embabel-smith-studio-storage]]). Its dev database is `docker/docker-compose-infra.yml` on port
  5433 ([[build-tooling]]).

## 6. What are the important moving parts?

- `spec-format` — the **format owner**: data model, YAML I/O, and validation. Framework-free.
  See [[agent-spec-model]] and [[validation-codes]].
- `trace` — the run-trace record and store: the runtime writes it, the studio and the builder read it.
- `poc/poc-1-no-code-runtime` (POC 1, **keystone**) — proves the no-compilation ingest + run path.
  See [[runtime-run]].
- `poc/poc-3-builder-agent` (POC 3) — the builder as a code-backed `@Agent`. See
  [[builder-pipeline]].
- `poc/poc-2-nl-compile` (POC 2), `poc/poc-4-agent-spec-format` (POC 4), `poc/poc-5-eval` (POC 5) — see
  [[architecture]].
- `poc/poc-6`…`poc-23` — the GOAP-based extensions: composition, runtime adapter, retrieval,
  eval-guided refinement, trust tiers, progressive disclosure, semantic retrieval at scale,
  remote/MCP invocation, the spec Composer, the visual builder UI, the remote-action bridge,
  GLiNER2 spec classification, spec lifecycle / drift detection, small-LLM spec selection, the
  real semantic `EmbeddingService`, install-time security scanning, the unified builder UI (POC 22),
  and remote embedding selection at scale (POC 23). See [[what-the-pocs-prove]].
- `poc/poc-24`…`poc-33` — the generation, portable-unit, self-improvement, engine and output-check
  wave: single-shot vs the Embabel NL compiler ([[generation-approaches]]), blueprint → Agent Skills
  ([[skill-generation]]), in-JVM GraalJS skill scripts ([[skill-scripts-graaljs]]), whether the
  builder can improve the process it builds with — verdict *not proven*
  ([[what-the-pocs-prove]]) — a generic A2UI renderer presenting arbitrary specifications
  ([[a2ui-surface]]), GraalPy as the second in-JVM script engine
  ([[skill-scripts-graalpy]]), the observation-only control room ([[scada-control-room]]), the HITL
  form step ([[hitl-form-step]]), specification-declared output guardrails ([[output-guardrails]]) and the
  skill-knowledge alignment check ([[skill-knowledge-alignment]]).
- `modules/` — the **product phase** ([[product-phase]]): `spec-sources` (folder/git sources +
  content hash), the runtime (the engine now — a library, not a command: multi-agent ingest + trust
  tiers + the retired-spec gate + goal choice for a message that names none +
  JSONL trace + output guardrails and the skill-knowledge alignment check on the delivered output +
  the remote-action bridge the studio's Remote pane drives), the
  `embabel-smith build` builder (one description → **two candidates**, a single-agent specification and an
  multi-agent specification, both scored and one recommended, behind an `AgentSpecGenerator` technique
  seam and a `--flow` seam with four routes (`java|specification|agentic|harness`) that can hand the generation
  call to the builder's own specification — two of which let that specification decide what to read next — or a
  `SKILL.md` with `--target skill` — and the same CLI's `diagram` subcommand draws a specification's
  README graph ([[spec-diagram-skill]]); [[embabel-smith-builder]], [[two-candidate-build]],
  [[skill-output-target]]), and the `studio` (the driver of the self-improvement loop that rewrites
  failing steps from traces and republishes on proven improvement — the engine itself,
  `builder/improve/`, has lived in the builder since 2026-11-21 — exposed as a web product: REST
  surface + Vue UI + loop scheduling + the process workspace). All model calls in `modules/` go through Embabel's `Ai`,
  not the endpoint directly. The served A2A and platform-introspection surface is its own module,
  `runtime-a2a`: it depends on the runtime and runs the engine in-process, and it is the
  prod module that declares `embabel-agent-starter-a2a` and `spring-boot-starter-web`, so it is the one
  that gains a servlet engine and serves runs — its launcher boots a servlet host that answers `/a2a`
  and the platform's introspection endpoints, on by default (`embabel-smith.a2a.enabled`, overridable
  by `EMBABEL_SMITH_A2A_ENABLED`). The studio hosts no part of the surface — it never named
  `embabel-agent-starter-a2a` itself; the classes reached it through the runtime's declaration, which
  moved out of the runtime — and binds a port anyway because it is the UI. The served endpoint is an unauthenticated local development surface for another
  process to ask for a run ([[a2a-endpoint]]). The old standalone `embabel-smith-a2a-starter`
  module is gone; its classes moved into the runtime, and then into `runtime-a2a` when the runtime
  became the engine alone. The sibling surfaces ride the same engine: `runtime-a2ui` renders a
  specification's declared presentation — and its declared response as widgets — into a browser workbench
  (Vite + Vue 3, riding the module's own A2A leg; [[a2ui-surface]]), `runtime-tui` renders the same
  declaration as a full-screen chat ([[tui-surface]]), `runtime-cli` is a Spring
  Shell REPL ([[cli-surface]]), and `runtime-copilotkit` is the humans' surface: the Vue chat
  served by the Java runtime that speaks the `/api/copilotkit` endpoint surface — and, where a specification
  declares a presentation, the generated interface the run answers with — running the engine
  in-process ([[copilotkit-surface]]). The two A2UI surfaces draw their rendering from one
  shared-contract module — `modules/a2ui/a2ui-render` (the emitter, the layout resolver, the flow
  templates, the goldens) — which the engine module is enforcer-banned from depending on. The
  `admin/` family is the
  operator's read-only fleet window: `admin-client` is a listing library all five runtime surfaces
  carry but only the a2a and a2ui launchers switch on, and `admin-server` (:18091) registers, probes and
  follows them from a tabbed workspace of overview, agents, runs, signals, fleet and metrics views over
  a scheduled board cache — failure signals, hash-routed drill-ins for runs and runtimes, a
  reachability history, an in-memory metrics ring, and a CSV export of the runs
  ([[admin-surface]]). Shared configuration is one key set every surface reads —
  `embabel-smith.{source,trust-tier,trace-dir,layout,skills-dir}` — the tier defaulting to `HIGH`
  everywhere, and the skills folder (a path, a classpath location, a `file://` path, a git
  repository, or a `skills-lock.json`) offered to every step of every agent
  ([[embabel-smith-runtime]]).
  The skills family carries the two in-JVM script engines — `skill-scripts-js` (GraalJS) and its
  sibling `skill-scripts-py` (GraalPy, same SPI, refused in a native binary;
  [[skill-scripts-graalpy]]) — and
  `skill-evaluator` is the Tier 1 **static skill validator** — a
  zero-model-call port of a Python `tier1` validator — and its only consumer is the `inspect`
  gate of the builder's skill target ([[skill-output-target]]). See
  [[spec-sources]], [[embabel-smith-runtime]], [[embabel-smith-builder]], [[embabel-smith-studio]], [[embabel-smith-studio-web]],
  [[studio-process-workspace]], [[studio-compose-editor]], [[studio-workspace-shell]] and
  [[model-calls-go-through-ai]].
- Root tooling — the `Makefile` (stable Maven entry points), `setup.sh` (developer setup), the
  pre-commit hooks, and the SpringChecks/style gate that runs at Maven's `validate` phase.
  See [[build-tooling]].

## 7. What should I avoid breaking?

- **Validate-before-write** (design D5): the builder must never write a draft that fails
  validation. See [[validate-before-write]].
- **The format contract**: builder (producer) and runtime (consumer) both depend on
  `spec-format`; changing field names or the layout breaks both sides. See [[agent-spec-format]].
- **Endpoint gating**: keep the model endpoint env-driven and keep the "clear config error when
  unresolvable" behaviour. See [[model-endpoint]].
- **The style gate**: SpringChecks + the mandatory SPDX license / author header run at Maven's
  `validate` phase for every module's main sources, so a violation fails the build before
  compilation. See [[build-tooling]].
- **No direct endpoint calls in `modules/`**: every production model call goes through Embabel's `Ai`,
  and two source-level tests — the builder's and the studio's — fail the build on a `java.net.http` import
  under `src/main/java`. The ban is per-module: `modules/runtime/runtime-common` carries no such test and its
  `remote/RemoteActionBridge.java` already uses that client for a remote-action sidecar, a different
  endpoint, so in the runtime this is a convention a reviewer holds rather than a gate. Adding a raw model
  caller reintroduces a second, silent model-name decision. See [[model-calls-go-through-ai]].
- **The studio's forced servlet mode**: `main()` sets `web-application-type=SERVLET` as a system
  property for a non-obvious reason (a transitive jar ships a `none` default). Do not "clean it up".
  See [[embabel-smith-studio-storage]].
- **The recommendation rule**: the multi-agent candidate wins only when it is valid *and* strictly
  out-scores the single-agent specification. Weakening `>` to `>=`, or letting an invalid process be
  recommended, silently ships the riskier shape. See [[two-candidate-build]].
- **The `Publishable` seam**: `Publisher.publish(Publishable, overwrite, push)` is the one abstract
  method every artifact publishes through. Changing its signature breaks *dependent modules' test
  lambdas*, not their main code — so it stays invisible until someone test-compiles another module.
  Run `mvn -pl <module> -am test-compile` across `modules/` after touching it.
- **The reply envelope named in the drafting steps**: three of the six builder specifications — the three that
  draft an agent spec — spell the one-key object (`{"json": …}`) their goal type declares
  (`builder-spec-one-shot`, `builder-agentic-blueprint`, `builder-harness`). No validator reads prose about
  output shape, so dropping one of those sentences surfaces only as "did not return valid agent spec JSON"
  after a paid build. `BuilderAgentSpecSpecTest` pins it by reading the key from the type, not from a Java
  literal. See [[embabel-smith-builder]].

## 8. Where do I look first?

| Question | Start here |
| --- | --- |
| How do I actually do a thing (build a specification, run one, start the studio)? | `docs/guides/` — `quickstart`, `quickstart-studio`, `quickstart-runtime`, `quickstart-copilotkit`, `build-a-spec`, `operate-the-studio` |
| What did the POCs actually prove? | [[what-the-pocs-prove]] · `docs/research/04-poc-run-results.md` |
| How is an agent spec laid out? | [[agent-spec-format]] · `docs/reference/spec-format.md` |
| How does a specification declare the runtime wiring it runs over (tool groups, MCP servers)? | [[agent-spec-format]] · [[coding-tool-addon]] · `agent-specs/auto-ontology/tool-groups.yml` |
| How does the engine choose a goal when the message names none? | [[runtime-run]] · `AgentSpecRunService.java` |
| What are the data classes? | [[agent-spec-model]] · `modules/spec/spec-format/.../specformat/model/` |
| How does a spec run? | [[runtime-run]] · `SpecRunner.java` |
| How is a spec built? | [[builder-pipeline]] · `BuilderAgent.java` |
| How are specs composed? | [[spec-composition]] · `CompositionRunner.java` |
| How is a composite spec authored + exported? | [[spec-composer]] · `poc/poc-14-composer/` |
| How do I build a spec in the browser (builder UI)? | [[spec-composer]] · `poc/poc-15-composer-ui/` |
| How does a spec call a CLI? | [[runtime-adapter]] · `shell-runner/` specification |
| How does a spec invoke a remote action over HTTP? | [[embabel-smith-runtime]] · [[runtime-adapter]] · `poc/poc-16-remote-action/` · prod: `runtime/remote/` |
| How is a spec scored / refined? | [[eval-scoring]] · [[eval-guided-refinement]] |
| How are specs retrieved at scale? | [[retrieval-shadowing]] · [[shadowing-remedies]] · prod: [[embabel-smith-studio-web]] |
| How are trust tiers enforced? | [[trust-tiers]] · [[spec-security-scanning]] |
| How is a spec vetted before install? | [[spec-security-scanning]] |
| How does a spec's lifecycle / drift work, and what does it block? | [[spec-lifecycle]] · [[embabel-smith-runtime]] |
| How does progressive disclosure bound context? | [[progressive-disclosure]] |
| What is an "exported goal"? | [[exported-goal-as-spec]] |
| How does zero-compilation work? | [[no-code-ingestion]] |
| How do the POCs become the product? | [[product-phase]] · `modules/` |
| How are spec sources (folder/git) resolved? | [[spec-sources]] |
| How does the runtime work (served surface + trace)? | [[embabel-smith-runtime]] |
| How does another process ask this product to run a goal (A2A)? | [[a2a-endpoint]] · `modules/runtime/runtime-a2a/` (`org.iromu.embabel.smith.a2a`) |
| How does a person see a run in a browser? | [[a2ui-surface]] · `modules/runtime/runtime-a2ui/` |
| How does a person run a goal at the terminal? | [[cli-surface]] · `modules/runtime/runtime-cli/` |
| How does a person run a goal in a full-screen terminal? | [[tui-surface]] · `modules/runtime/runtime-tui/` |
| How does a specification's declared response render as widgets? | [[a2ui-surface]] · [[tui-surface]] · `agent-specs/auto-ontology/a2ui.yml` |
| How do I chat with an agent through CopilotKit? | [[copilotkit-surface]] · `modules/runtime/runtime-copilotkit/` |
| How do I chat with an agent through MS Teams? | [[msteams-surface]] · `modules/runtime/runtime-msteams/` |
| What does a SCADA control room look like as an agent surface? | [[scada-control-room]] (POC 30) |
| How does a human-in-the-loop form step work? | [[hitl-form-step]] (POC 31) · [[embabel-smith-runtime]] |
| What does a specification declare as output guardrails, and what is enforced today? | [[output-guardrails]] (POC 32) · `agent-specs/guardrails/` |
| How is delivered output checked against a skill's prescriptions? | [[skill-knowledge-alignment]] (POC 33) · `runtime/guardrails/SkillKnowledgeAlignmentChecker.java` |
| Which LLM role does a call run under? | [[llm-role-ontology]] · `docs/reference/llm-role-ontology.md` |
| What did the adversarial bug hunt fix, and what is still open? | [[adversarial-bug-hunt-2026-12]] · `docs/evidence/BUG_HUNT_BACKLOG.md` |
| How do I watch a fleet of runtimes? | [[admin-surface]] · `modules/admin/admin-server/` (:18091) |
| How does the `embabel-smith build` builder work (pipeline + publish)? | [[embabel-smith-builder]] |
| How does the build choose between a single agent and a multi-agent specification? | [[two-candidate-build]] · `builder/core/CandidateRecommender.java` |
| How do I build a `SKILL.md` instead of a specification? | [[skill-output-target]] · `builder/skill/` |
| How is a drafted skill vetted before the eval is paid for? | [[skill-output-target]] · `builder/skill/SkillInspector.java` |
| How do I draw a specification the way the studio canvas draws it? | [[spec-diagram-skill]] · `builder-cli/.../cli/SpecDiagramCommand.java` |
| How does a spec self-improve from its traces? | [[embabel-smith-builder]] · `builder/improve/` · control surface in [[embabel-smith-studio-web]] (`studio/improve/`) |
| How is the studio exposed as a web product (REST + UI + loop control)? | [[embabel-smith-studio-web]] |
| How does the studio store specifications/traces in Postgres (hot-swap + pluggable traces)? | [[embabel-smith-studio-storage]] |
| How do I author a process from business documents in the studio? | [[studio-process-workspace]] · `examples/blueprints/` |
| How do I wire a GOAP flow by hand in the studio? | [[studio-compose-editor]] · `frontend/src/compose/model.ts` |
| What is the studio's UI actually built on (frame, state, CSS order)? | [[studio-workspace-shell]] · `frontend/src/App.vue` |
| What are the studio's UI rules (palette, button roles, where every close lands)? | [[studio-workspace-shell]] · `docs/architecture/studio-ui-design-language.md` |
| Which generation technique should I use, and why? | [[generation-approaches]] (POC 24) · `poc/poc-24-generation-approaches/results/comparison.md` |
| Which model does production actually call, and who decides? | [[model-calls-go-through-ai]] · `builder/core/AiSpecPromptCaller.java` |
| What stops a live build on this endpoint, and how do I read the parity columns? | [[model-endpoint]] · `examples/parity-agentic.sh` |
| How does the builder pick a generation technique? | [[embabel-smith-builder]] · `builder/core/GenerationTechnique.java` |
| Can a specification's own agent call the format validators? | [[embabel-smith-builder]] · `builder/tools/` |
| Who issues the generation call — the Java stages or the builder's own specification? | [[embabel-smith-builder]] · `builder/cli/BuildFlow.java` |
| What does CI actually verify, and what does a green run not cover? | [[build-tooling]] · `.github/workflows/offline-verification.yml` · `.github/workflows/binary.yml` · `.github/workflows/main.yml` |
| How do I get a `embabel-smith` binary with no JVM, and what does its CI prove? | [[native-binary]] · `make native` |
| Can the portable unit be a `SKILL.md` instead of a YAML spec? | [[skill-generation]] (POC 25) |
| How does a skill's JavaScript run inside the agent? | [[skill-scripts-graaljs]] (POC 26) |
| How does a skill's Python run inside the agent? | [[skill-scripts-graalpy]] (POC 29) |
| How do I write a skill script that runs on both hosts? | [[skill-script-javascript]] · `docs/concepts/skill-scripts.md` |
| What build commands should I use? | [[build-tooling]] · `Makefile` |
| How do I run the product in containers, and what does CI prove there? | [[containers]] · `docker/docker-compose.yml` · `.github/workflows/docker.yml` |
| How does a step borrow another specification's skills, documents, or brief? | [[spec-references]] · `runtime/core/ReferenceAwareStepSpecRepository.java` |
| What actually stops a run — cost, actions, tokens — and what is inert? | [[run-bounds-and-posture]] · `runtime/core/RunBounds.java` |
| Where do the `file` and `command` tool groups come from? | [[coding-tool-addon]] · `modules/tools/tools-coding/` |
| What do real upstream agents look like rewritten as specs, and what breaks? | [[upstream-example-corpus]] · `examples/embabel/embabel-examples/README.md` |

## Page catalog

**Overview** — [[what-is-embabel-smith]] · [[getting-started]] · [[architecture]] ·
[[what-the-pocs-prove]] · [[product-phase]] · [[build-tooling]] · [[native-binary]]
**Entities** — [[agent-spec-format]] · [[agent-spec-model]]
**Concepts** — [[exported-goal-as-spec]] · [[no-code-ingestion]] · [[model-endpoint]]
**Flows** — [[runtime-run]] · [[builder-pipeline]] · [[eval-scoring]] · [[spec-composition]] ·
[[eval-guided-refinement]]
**Features** — [[nl-compile]] · [[spec-format-on-demand]] · [[runtime-adapter]] ·
[[retrieval-shadowing]] · [[shadowing-remedies]] · [[spec-lifecycle]] · [[trust-tiers]] ·
[[spec-security-scanning]] · [[progressive-disclosure]] · [[spec-composer]] · [[spec-sources]] ·
[[embabel-smith-runtime]] · [[a2a-endpoint]] · [[a2ui-surface]] · [[cli-surface]] · [[tui-surface]] · [[copilotkit-surface]] · [[admin-surface]] · [[embabel-smith-builder]] · [[embabel-smith-studio]] · [[embabel-smith-studio-web]] ·
[[embabel-smith-studio-storage]] · [[studio-process-workspace]] · [[studio-compose-editor]] · [[studio-workspace-shell]] ·
[[generation-approaches]] · [[skill-generation]] · [[skill-scripts-graaljs]] · [[skill-scripts-graalpy]] ·
[[skill-script-javascript]] · [[two-candidate-build]] · [[skill-output-target]] ·
[[spec-references]] · [[run-bounds-and-posture]] · [[coding-tool-addon]] · [[containers]] ·
[[msteams-surface]] · [[scada-control-room]] · [[hitl-form-step]] ·
[[output-guardrails]] · [[skill-knowledge-alignment]] · [[spec-diagram-skill]]
**Bug fixes** — [[adversarial-bug-hunt-2026-12]]
**Risks** — [[validate-before-write]] · [[model-calls-go-through-ai]]
**Reference** — [[validation-codes]] · [[sample-explainer]] · [[upstream-example-corpus]] ·
[[llm-role-ontology]]
**Notes** — [[ingest-log]]

## Excluded sources

Never a wiki source: not selected for ingest, not the basis of a page, never listed in a page's
`source_paths`. A change under one of these paths makes no page stale and does not hold back
`last_commit`.

- `docs/research/**` — the research and design history (`01`–`03`) and the POC record read against it
  (`04`). Inquiry and argument, kept in the register they were written in. Current state lives in
  `docs/architecture/`, `docs/guides/` and `docs/evidence/`.

When exporting a bundle, pass the folder names here to `--ignored-folders` as well.

## Ingest ledger

One row per pass, newest first. What a pass actually did is in [[ingest-log]]. The frontmatter
`last_commit` is the only checkpoint: **held** means the pass was scoped to part of the tree, not that
the rest was found clean, and a held checkpoint is why a full ingest is owed.

| Date | Pass | Scope | `last_commit` |
| --- | --- | --- | --- |
| 2026-12-30 | Full | 66 files changed since `fc620eff` — the iteration-13 wave's landing tail: the `agents.yml` wire and its `AgentSpecEntry` provenance form (the scoped pass above had already described them — verified current against HEAD, including the studio's backend strings and `compose/model.ts`'s entry interface), the spec-diagram skill's multi-agent merge + the CLI's `diagram` dispatch + `SpecDiagramRefresh`'s per-agent READMEs ([[spec-diagram-skill]] added; every flat specification's README carries its graph section), the docs-site rebuild (`docs/site/` owns the builder's `package.json` + lockfile, the guide moved to `docs/site/guide.html`, `wiki-pages.yml` installs with `npm ci` there), and the release wave's three workflows (`main.yml`'s coverage build + SNAPSHOT publish on main, `tags.yml`'s Central deploy on `v*`, manual `release.yml`) over the pom's `publish` profile — [[build-tooling]]'s workflow coverage rewritten, its wiki-pages paragraph having described the retired `.wiki` deploy. The corpus's ten new per-agent READMEs and five skill cards are noted, not given prose (the card shape is [[skill-script-javascript]]'s). One studio citation re-anchored (`AgentSpecUploadController.java:256`). The owed list closed: the CI coverage landed here, the Pages re-publish ran green on the wave's merge. All source_paths resolve at HEAD | advanced to `0150bde1` |
| 2026-12-30 | Scoped | the multi-agent specification's manifest renamed `process.yml` → `agents.yml` (`34aa62cf`), with its `agents` list gaining a provenance entry form — an entry is the member's bare spec name or an object carrying `computedHash`, `version`, `createdAt`, `updatedAt` beside it (`AgentSpecEntry`). Five pages describing the wire corrected: [[agent-spec-model]] (writer/reader filename, the entry form, the round-trip clause), [[studio-workspace-shell]] (the import preview's routing), [[two-candidate-build]] and [[embabel-smith-builder]] (the publishable layouts), [[product-phase]] (the November paragraph's "the file is still `process.yml`" claim rewritten). The frozen `poc/` pair keeps its own `process.yml` behind the poc profile; the historical ingest-log entry naming `process.yml` "not moved" is left as that pass's record. `last_commit` held — the checkpoint predates this rename and `a07ab093`'s flat-spec graph sections, full ingest still owed | held |
| 2026-12-30 | Full | the pack-retirement nomenclature wave (`c9a07e52`, ruled `ea37f2da`, followed by `00071ffd`'s test-constant renames and `95897fef`'s audit corrections) propagated across the wiki: every `pack`/`packs`/`agents-pack` token in page prose, camelCase identifiers and hyphenated compounds renamed to the specification vocabulary — agent specification, multi-agent specification, `spec` — while the frozen poc-27 on-disk names (`BuilderPacks`, `PACK_ROOT`, `packsRoot`, `withStepPrompt`), the frozen POC runner parameters, `BUILDER_PACK_DIR` and the package-sense tokens were preserved. [[spec-references]] renamed from `pack-references` with its title and every inbound link; [[adversarial-bug-hunt-2026-12]] marked stale (its two source reports moved to the gitignored `.qwen/handoff/` agent state, the ten open leads folded into `docs/evidence/backlog.md`); [[architecture]]'s module-map reference re-pointed from the retired graphviz SVG to the mermaid block. The spec-diagram skill (`18ade3b2`) landed after the checkpoint and is noted, not given dedicated prose. All source_paths resolve at HEAD | advanced to `fc620eff` |
| 2026-12-30 | Full | 345 files changed since `2f5b13f9` — the iteration-13 wave (122 commits): output guardrails as a format feature (POC 32 settled against the pinned 1.5.6 jars by interface inspection and decompile — eleven probes; agent- and step-level scopes composing as a union; three run-level seams; `secrets` the only concern with built-in detection today) with `agent-specs/guardrails` as the ninth flat specification; skill-knowledge alignment wired into `RuntimeCore` (POC 33 settled — seven detectors, four CRITICAL fail-before-delivery, prescriptions snapshotted at ingest because `skills/` is outside the specification hash); the eight-role LLM ontology scaffolded into every `application.yml`; the adversarial bug hunt (21 findings fixed 2026-12-29, each pinned by a regression test — path containment via `SpecPaths`/`UNSAFE_NAME`, write refusals, publisher git-push requirement, process-tree cancellation, script-engine budgets, strict trust-tier parsing, SSE timeouts, staged-directory cleanup); the resume lifecycle gate; git runners redirected to temp files so the bounded waits are live; A2A `message/stream` on a virtual-thread executor; the REST transport folded into `migrate-a2a-to-official-sdk` per the 2026-12-29 ruling; offline verification reshaped push-only with a `~/.m2` cache; the model-name catalog rename (`instruct`/`thinking`). Four new pages ([[output-guardrails]], [[skill-knowledge-alignment]], [[llm-role-ontology]], [[adversarial-bug-hunt-2026-12]]); ten existing pages updated, `validation-codes` with every line citation re-anchored; `what-the-pocs-prove` extended to POC 33. All source_paths resolve at HEAD | advanced to `400fb2fa` |
| 2026-12-26 | Full | 487 files changed since `ae470157` — the iteration-12 wave (21 commits): MS Teams surface (Adaptive Cards, widget-bridge gap, AI-disclosure greeting), POC 30 (SCADA control room) and POC 31 (HITL form step) proved, runtime-common grew form steps (`SmithFormStepSpec`, `FormAwaitable`, `FormParkAction`, `FormAwaitableSerializer`) and goal staging (`SmithGoalSpec`), subagent composition, thread-scope streaming (`ScopePropagatingAsyncer`), model-pinning report (`modelNotes()`), references refactored from `references.yml` to inline `ReferenceSpec` declarations, Jackson 3 migration across runtime-common; studio Author pane build fix (q-select emit-value), build streams tokens + both candidates; skill build answers with the specification it built (SKILL.md + scripts); promised-but-missing scripts become blocking redraft findings; CopilotKit quickstart gains auto-ontology widgets capture + timeout notes; Embabel platform pin 1.5.5 → 1.5.6; Babel-tower art iterations (no wiki coverage owed). Three new pages ([[msteams-surface]], [[scada-control-room]], [[hitl-form-step]]); runtime page rewritten around form/goal/subagent/streaming additions; module count corrected to twenty-one leaf modules (seven families + three standalones); all 1.5.5 references swept to 1.5.6; deleted guides re-pointed in getting-started and build-tooling. Solo execution after six-teammate wave proved dead (~21h zero output). All source_paths resolve at HEAD | advanced to `2f5b13f9` |
| 2026-12-23 | Scoped | the `references.yml` retirement (`da69addd`, with the docs wave `3010f8e9`/`84cab4f5`/`0d1dd3cc`): reference declarations ride inline in the step files' `references:` key — `ReferenceSpec` in the model, the writer emits them, the preservation advisory retired with the file — so the pages describing the sidecar were corrected to the inline shape: [[spec-references]] (declarations-in-the-model, `REFERENCE_CONFLICT`, current `AgentSpecReferences` and validator anchors), [[agent-spec-format]] (layout tree, the references section rewritten, validation group reworded), [[validation-codes]] (groups 6 and 8, the code table re-anchored to HEAD, the retired advisory row removed, `REFERENCE_CONFLICT` added), [[spec-sources]] (the hash allowlist lost the sidecar; the `|refs:` clause now carries the whole declaration, so a retargeted path is visible), [[progressive-disclosure]] (the dead source path replaced, the declaration citation re-pointed), [[agent-spec-model]] (the check-family paragraph re-anchored). `last_commit` held — the checkpoint predates the iteration-11 waves, full ingest still owed | held |
| 2026-12-23 | Scoped | the demo flag wave (`88253b84`): the admin server's demo mode left the `demo` profile for the `embabel-smith.admin.demo.enabled` flag — the three `@Profile("demo")` components gate on `@ConditionalOnProperty`, off by default, and `DemoProfileIT` became `DemoFeatureFlagIT`. [[admin-surface]]'s demo bullet restated around the flag and its source list re-pointed to the renamed IT. `last_commit` held — full ingest still owed | held |
| 2026-12-23 | Scoped | the admin server's disk-persistence removal (`865e4916`): the operator ruled admin writes no file state — `RegistryStore` (the `registry.json` writer) and `MetricsHistoryStore` (the `metrics-history.ndjson` writer) came out with the directory property, the registry and the metrics ring live in memory only, a restart starts empty and the runtimes re-register by push. [[admin-surface]]'s registry and metrics claims corrected and its source list pruned of the removed store; the front door's admin paragraph gave up "a metrics ring that survives restarts". `last_commit` held — the checkpoint predates the iteration-11 admin wave's landing commits, full ingest still owed | held |
| 2026-12-23 | Scoped | the a2ui-render extraction (`5522b987`): the A2UI rendering machinery left `runtime-common` for the new `a2ui` family — `modules/a2ui/a2ui-render` (package `org.iromu.embabel.smith.a2uirender`): the emitter, the layout resolver, the five Jinja flow templates, the built-in `chat` layout and the twelve goldens — with `runtime-common`'s pom enforcer-banned from depending on the family. [[a2ui-surface]]'s four moved source paths re-pointed and its machinery claims corrected, [[copilotkit-surface]]'s directory anchor and prose re-pointed, [[build-tooling]]'s goldens-location sentence corrected, the front door's surfaces paragraph gained the family. `last_commit` held — 66 commits since the checkpoint (the msteams surface, the admin control room, the spec-format gap-fix waves, the studio build stream, this extraction), full ingest still owed | held |
| 2026-12-21 | Scoped | the iteration-11 admin wave (7 commits `09fb44df`..`7320a928`): the board cache behind the reads with the fleet's listing merged server-side, hash-routed views with the stale flag and visibility-aware polling, the Signals view, per-runtime reachability transition histories, the runtime drill-in under the fleet tab, the persisted hour-long metrics ring, and the runs table's CSV export. [[admin-surface]] rewritten around them and its `source_paths` grown with the cache, the reachability pair, the signals pair, the history store and `export.ts`; the front door's admin paragraph took the six views. One non-admin file (`StoredSpecInfo.java`) changed since the checkpoint and sits outside this scope | held |
| 2026-12-21 | Full | 26 files changed since `77818ac8` — the README wave (6 commits): nine module READMEs landed (the five family aggregators `builder/`, `runtime/`, `skills/`, `spec/`, `tools/`, the admin family's three pages, and `poc/poc-support`), `modules/README.md` grew the admin rows and named `admin/` in the aggregator list, the five architecture docs each gained a graphviz diagram under `docs/assets/diagrams/`, and `docs/architecture/admin.md` caught up with the tree — the steps endpoint, five surfaces carry the client, the no-trace-store bullet. Four pages corrected: [[architecture]] and [[product-phase]] gave up their "verbatim copies" claims for the README's repackaged account (the format sits under `smith.common` in the copies, `smith.specformat` in the product); [[architecture]]'s engine rides five served surfaces, not four; [[product-phase]]'s admin-client row moved four surfaces → five and gained the steps endpoint; [[admin-surface]]'s trace bullet took the doc's new framing and the three admin READMEs joined its sources. The per-file "verbatim extraction" claims (`PromptTemplates`, the seven builder jinja prompts) were diffed against the product copies and hold — byte-identical. All 954 `source_paths` resolve at HEAD; zero broken links | advanced to `ae470157` |
| 2026-12-21 | Full | ~326 files changed since `3a2957f1` — the iteration-10 wave (68 commits): the admin server became a tabbed workspace (five views, the dashboard/metrics/demo packages, concurrent board pulls, the local-profile default); the runtime grew `embabel-smith.skills-dir` — five location forms, the `runtime-skills` container riding every step — plus the platform-endpoints gate and the reply-streaming package; every prompt in the repo moved from Java into jinja templates behind `PromptTemplates`; the studio gained the H2 fallback with on-demand migration, the Improve button, the planner choice with graph-to-spec sync, the one-list store and the empty boot canvas; the A2UI surface's A2A leg and the CopilotKit surface's single-process repatform verified current from the 2026-12-20 scoped pass; the two run guides retired and every citation re-pointed — the per-POC commands orphaned, stated plainly. Four parallel writers over disjoint page sets — 27 pages owned, 23 updated, 4 verified OK left untouched ([[two-candidate-build]], [[agent-spec-format]], [[a2ui-surface]], [[copilotkit-surface]]); the front door's guide list, storage fallback, admin-client count and skills key set corrected. Two trailing doc/javadoc commits (`4b4b0d8f`, `77818ac8`) verified against the corpus before the checkpoint moved. All 949 `source_paths` across 60 pages resolve at HEAD; zero broken links | advanced to `77818ac8` |
| 2026-12-20 | Scoped | the generated-interfaces wave's wiki half, two pages: the A2UI rendering machinery moved `runtime-a2ui` → `runtime-common` (emitter, layout resolver, flow templates, built-in `chat` layout, twelve emitter goldens — package `org.iromu.embabel.smith.runtime.a2ui`), and `runtime-copilotkit` grew a second answer — a declaring specification's run rides an `ACTIVITY_SNAPSHOT` `a2ui-surface` activity the frontend draws through `@a2ui/web_core`'s v1.0 `MessageProcessor`, an undeclared one keeps the text triple; [[a2ui-surface]]'s four moved source paths re-pointed, [[copilotkit-surface]] gained the gate, renderer registration, `GET /api/layout`, draft-token snapshots and corrected test counts. Both gate directions verified against HEAD; `last_commit` held — 55 commits since the checkpoint, full ingest still owed | held |
| 2026-12-18 | Full | ~170 files changed since `c5b6db80` — the iteration-9 wave (50 commits): a specification can declare its runtime wiring (`tool-groups.yml` + `mcp.json`, twelve new validation codes, both counted by the content hash, `auto-ontology` fully self-describing); the engine chooses the goal of a message that names none (Embabel's `Ranker`, the refusal kept without the bean, every host passes its ranker through); the admin wiring completed — all four surfaces carry `admin-client` though only the servlet hosts load it, the push carries `selfUrl` and a `name:port` default id, the server seeds a terminal run's steps from its trace, ITs contained by test shadows; the TUI's four screens retired into one chat view; the A2A root renders the agent card from a Jinjava template behind a default `local` profile; a2ui ships the introspection reach the observer pulls over; the copilotkit chat gained a goal selector; the studio boots splash → welcome into the shell, wears one design language end to end, and `/author` builds without publishing; `run-loop.sh` and the package-audit page removed, the `quickstart-studio` guide added. Four parallel writers over disjoint page sets — 37 pages owned, 30 updated, 7 verified OK — plus the front door's boot, admin-wiring, specification-wiring and goal-choice corrections; all 853 `source_paths` resolve at HEAD (10 are directory anchors), the broken-link hits are dated ingest-log history and one grep pattern inside a code span | advanced to `3a2957f1` |
| 2026-12-17 | Full | ~378 files changed since `a9b74b06` — the iteration-8 wave landed as one squashed commit (`8b6b68d8`, merged as `c5b6db80`): the admin family (fleet observation, :18091), GraalPy as the second in-JVM script engine (POC 29), a specification's declared `a2ui.yml` response rendering as widgets from the terminal to the playground, the A2UI surface replatformed onto Vite + Vue 3 + CopilotKit with the AG-UI endpoint, config keys unified to `embabel-smith.{source,trust-tier,trace-dir,layout}` with the tier defaulting HIGH, the `file:`/`#ref` URI grammar, the studio's Settings rail replacing StoragePane plus the StartSplash boot screen and the docs-upload door, the three-image native matrix, 38 mutation survivors killed, and the Java 25 / Embabel 1.5.5 / GraalVM 25.6.5.1 toolchain. Three pages added ([[admin-surface]], [[skill-scripts-graalpy]], [[copilotkit-surface]]); the wave's own wiki half (18 pages of path remaps) was verified, and four parallel batches corrected the remaining 22 drifted pages, 3 verified OK. All 814 `source_paths` across 60 pages resolve. Note: wave-branch hashes cited in older prose (`812ab7d0`, `033472cb`, …) exist as objects but are not ancestors of HEAD — the landing squashed them; kept as history | advanced to `c5b6db80` |
| 2026-12-12 | Full | ~1280 files changed since `04c5c2b4`: 132 added, 114 modified, 1 deleted, ~1040 renames across four waves — the studio feature packages + first ban enforcement (`5cbc2aa3`, `0bead5c4`), the family-prefix rename (`6871c402`, `f4c6630b`), the `embabel-smith-common` dissolution with POC isolation (`5fc79033`…`79383818`, `26462fcb`), and the spec/skills family extraction (`1617b4fc`, `1b45fdc2`). Three wiki sweeps had already landed inside those commits, so this pass verified rather than rewrote: all 731 `source_paths` across 57 pages resolve, the lint is clean (the broken-link hits are dated ingest-log history and two false positives), and the content spot-checks land on HEAD — four workflows, `docker/README.md:7`, 14 folders/15 specifications, 28 POCs, the widened ban wording. `check-specs.sh`'s dead `-pl` path — which had broken [[upstream-example-corpus]]'s run commands — fixed in `4b031c07` | advanced to `4b031c07` |
| 2026-12-11 | Full | 1146 files changed since `57f9580`: 1011 renames (951 R100, 60 non-R100), 46 modified, 81 added, 8 deleted. The repo restructure wave moved `prod/` → `modules/` with nested aggregators (`builder/`, `runtime/`), renamed runtime-common, and split docs into task-oriented folders. This pass verified all java/ts-file line citations across ~20+ pages against HEAD and corrected stale package-path references: controllers cited under `rest/` actually live in functional packages (`store/`, `extract/`, `compose/`, `status/`, `source/`, `run/`, `remote/`, `skill/`, `build/`, `retrieve/`). Comment-hygiene sweeps condensed javadoc blocks shifting many declarations upward; formatter auto-apply re-wrapped long comment lines. Fixed useSpecFiles.ts function lines, upload.ts, client.ts, SpaWebConfig.java, LoopPublishPolicy.java, ValidationToolGroup.java, BuildCommand.java, AgentSpecSkills twin block, stageDescription brief assembly. All edits applied cleanly after reading files first | advanced to `04c5c2b4` |
| 2026-12-11 | Full | The checkpoint `316d464` is off-lineage (it sits on `poc/iteration-5_backup`), so a whole-corpus verification rather than an incremental diff. The package rename (`com.embabel.smith` → `org.iromu.embabel.smith`) had already reconciled the pages' source paths and inline citations at `244cd244`; this pass closed the content coverage — three images and five compose services, the manual-only binary/docker workflows with wiki-pages as the fourth workflow, the `exports`/`run-tui`/`run-cli` targets, dependabot and its runtime-tui gap, the ArchUnit invariant and golden-fixture gates, the a2ui default-source correction and the runtime seam invariants — and added the TUI surface page. Every page's `source_paths` resolve at HEAD; the only broken links are dated ingest-log entries naming pre-rename pages, left as history | advanced to `57f9580` |
| 2026-12-09 | Verification | Two commits since `9034a22`: the Test→IT split and the live Maven profile — its wiki half landed inside that commit, 18 pages — then the three deferred `modules.md` corrections. Corpus verified against both: zero stale test citations, no stale counts or attributions, Makefile and pom agree with the pages' new wording, lint clean after a non-vacuity injection | advanced to `316d464` |
| 2026-12-09 | Full | 100 files, 25 commits since `aa3d77e` (the true content baseline — the saved checkpoint `152d1c5` is off-lineage), six areas: A2UI surface, shared skill-scripts module, studio import preview, decker example + guides, evidence docs, architecture docs. 21 pages corrected, 1 added | advanced to `9034a22` |
| 2026-12-04 | Full | 609 files, 168 commits since `e57bbbe`, six areas: runtime + A2A, studio, builder + spec format, skills, the example corpus and specifications, CI/containers/docs. 26 pages corrected, 4 added | advanced to `152d1c5` |
| 2026-12-03 | Scoped | the `docs/` re-file: every citation repointed, the 20 pages citing `docs/` refreshed, this index and its log re-filed | held |
| 2026-12-03 | Scoped | studio frontend workspace shell | held |
| 2026-12-02 | Targeted | studio published-skill listing, one commit | held |
| 2026-12-01 | Scoped | `runtime-web-app` change, three commits | held |
| 2026-11-26 | Incremental | the multi-agent specification rename | advanced |
| 2026-11-25 | Full | 190 files, 28 commits | advanced to `f96ecbe` |
| 2026-11-25 | Targeted | A2A rename, two commits | held |
| 2026-11-25 | Targeted | A2A split, two commits | held |
| 2026-11-24 | Targeted | skill-script host, fourth pass | held |
| 2026-11-24 | Targeted | skill-script host, third pass | held |
| 2026-11-24 | Targeted | specification move, second pass | held |
| 2026-11-24 | Full | 128 files, 107 commits since `80ec309` | whole-tree pass |
| 2026-11-23 | Scoped | builder agentic tool surface | held |
| 2026-11-23 | Scoped | builder as an agent harness | held |
| 2026-11-23 | Scoped | harness change's documentation tail | held |
| 2026-11-23 | Scoped | builder-side skill-script host | held |
| 2026-11-22 | Full | second full pass that day | advanced to `80ec309` |
| 2026-11-22 | Scoped | studio Retrieve and Remote panes | held |
| 2026-11-22 | Scoped | builder specification flow (`--flow java\|specification`) | not stated |
| 2026-11-22 | Full | 1311 files, five partitions | whole-tree pass |
| 2026-11-21 | Scoped | improvement engine moved studio → builder | held |
| 2026-11-20 | Scoped edit | `specifications` table key is `(name, version)` | held |
| 2026-11-19 | Scoped | A2A surface pages | held |

Owed after this pass: nothing structural. The CI wave's coverage landed in this pass
([[build-tooling]]), and the Pages re-publish cleared itself — the wave's merge to `main` pushed
`docs/**`, and `wiki-pages.yml` ran green on it (2026-12-30, run `52807741271`; the deploy path's
history is in `docs/evidence/blockers.md` §1). Two smaller debts are open by choice. Several pages
run well past the length guideline (`embabel-smith-runtime` at ~430 lines, `admin-surface` at ~1240 body
words after the tabbed-workspace rewrite, the two skill-script pages) and would split into
pages of their own rather than stay long. And inside `poc/` there are 40 references to the
retired `docs/NN-*.md` pages across 27 files — countable with `git grep -c "docs/[0-9][0-9]" -- poc/`
— that the sweeps have deliberately left alone: the POCs are frozen evidence, so repainting them is a
ruling, not a drift fix.
