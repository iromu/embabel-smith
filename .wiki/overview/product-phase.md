---
title: "The product phase: from POCs to modules/ modules"
type: "overview"
status: "active"
language: "default"
source_paths:
  - "modules/pom.xml"
  - "pom.xml"
  - "modules/spec/spec-format/src/main/java/org/iromu/embabel/smith/specformat/model/MultiAgentSpec.java"
  - "modules/spec/spec-sources/README.md"
  - "modules/runtime/runtime-common/README.md"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/RuntimeCore.java"
  - "modules/builder/builder-cli/README.md"
  - "modules/skills/pom.xml"
  - "modules/admin/pom.xml"
  - "modules/runtime/runtime-cli/pom.xml"
  - "modules/runtime/runtime-tui/pom.xml"
  - "modules/studio/README.md"
  - "docs/architecture/modules.md"
  - "docs/architecture/admin.md"
  - "docs/concepts/presentation-declaration.md"
  - "docs/reference/spec-sources.md"
  - "docs/architecture/runtime.md"
  - "docs/architecture/builder.md"
  - "docs/architecture/studio.md"
  - "docs/architecture/self-improvement-loop.md"
  - "docs/architecture/model-layer.md"
  - "docs/evidence/backlog.md"
updated_at: "2026-12-30"
---

# The product phase

The POCs under `poc/` are **frozen evidence** — each proves one load-bearing claim, nothing more.
On 2026-11-05 the project moved to the **product phase**: a new `modules/` tree that turns the proven POC
logic into a working product — a CLI builder, a CLI runtime, and a self-improving studio. It began as
four modules and has since grown to **twenty-one leaf modules** — six nested families plus four standalones.
The POCs are not deleted; they are the source the product *extracts from*.

## The extract-don't-depend rule

Product modules **copy and generalize** proven POC logic; they must never depend on a `poc-*`
artifact. This is enforced live by a Maven enforcer `bannedDependencies` rule in `modules/pom.xml`
(execution `ban-poc-dependencies`, excluding `org.iromu.embabel.smith:poc-*` — `modules/pom.xml:58`),
inherited by every child. A product module that imports a POC fails the build. The POCs keep working
exactly as before; the product is a clean re-derivation of their logic against `spec-format` (the
format owner) and Embabel directly.

The ban was verified live (change 01, task 3.3, re-verified 2026-11-08): with a temporary
`poc-1-no-code-runtime` dependency added to `embabel-smith-specsource`, the build failed at the
`validate` phase with `BannedDependencies` naming the banned artifact. That captured console output is
no longer reproducible word for word — the groupId was renamed to `org.iromu.embabel.smith`
(`pom.xml:7`) and the ban was repointed with it, so the failing coordinate today reads
`org.iromu.embabel.smith:poc-1-no-code-runtime:jar:0.1.0-SNAPSHOT`, not the
`org.iromu.embabel.smith:` form this page used to quote.

The temporary dependency was removed afterwards; the reactor is green again.

## The module tree

`modules/pom.xml` now aggregates eleven top-level entries wrapping **twenty-one leaf modules**: seven nested
families (`spec/`, `builder/`, `skills/`, `runtime/`, `tools/`, `admin/`, `a2ui/`) plus three standalones
(`trace`, `model-endpoints`, `studio`). The tree grew past the numbered phase — the
original account of "four modules", and the later count of eight, no longer match it. The durable
module map is [`docs/architecture/modules.md`](../../docs/architecture/modules.md) and the full tree
is [[architecture]]; `README.md` no longer carries one.

| Module | What it is | Status |
| --- | --- | --- |
| `modules/spec/spec-format` | The agent spec **format** owner — a framework-free data model, YAML I/O and validation, consumed by the builder, the runtime, the studio and the POCs' repackaged copies (through `poc-support`, which keeps the format under `smith.common` while the product carries it under `smith.specformat`). | done (change 01) |
| `modules/spec/spec-sources` | Spec sources: `file:` / `git:` URIs (`folder:` accepted as an alias, `#<ref>` pinning), specification discovery, cache, content hash. Shared by runtime (reads) and builder (publishes). | done (change 02) |
| `modules/builder/builder-common` | The builder machinery as a library: pipeline, eval, security gate, publish, the improvement loop. | added later |
| `modules/builder/builder-cli` | The builder product: `embabel-smith build` CLI — NL description → two candidates (a single-agent specification / a multi-agent specification), or a `SKILL.md` with `--target skill` → eval → security gate → lifecycle stamp → publish the winner. `embabel-smith build` also takes `--flow` with four values — `java` (the shipped default), `specification`, `agentic` and `harness` — that differ only in who issues the generation call, six specifications sitting under `modules/builder/builder-common/src/main/resources/specs/` as classpath resources, three of them wired to a flow ([[embabel-smith-builder]]). | done (change 04, extended by the two builder changes) |
| `modules/skills/skill-scripts-js` | The in-JVM GraalJS skill-script engine — extracted from the builder into a shared module both hosts depend on (a pure rename of the original `skill-scripts`). The builder publishes it behind `embabel-smith.builder.skill-scripts.enabled`; the runtime selects it with `embabel-smith.tools.scripts.engine=graaljs`, whose `fetch` reaches only the domains `embabel-smith.tools.scripts.fetch-domains` allows. | added later ([[skill-scripts-graaljs]], [[embabel-smith-runtime]]) |
| `modules/skills/skill-scripts-py` | The GraalPy sibling engine — same SPI, same four budgets, chosen with `...engine=graalpy`; the native binary refuses the choice. | added later ([[skill-scripts-graalpy]]) |
| `modules/skills/skill-evaluator` | The Tier 1 skill validator: a static, zero-model check pipeline the builder's `inspect` gate is the only production consumer of. | added later ([[skill-output-target]]) |
| `modules/runtime/runtime-common` | The runtime engine: ingest specifications from a source, run an exported goal, enforce trust tiers, refuse a specification the lifecycle retired at ingest (`RuntimeCore` skips a specification whose `LifecycleSidecar` says retired, and a source left empty by that refusal fails), record a JSONL trace, offer every step of every ingested agent the runtime's skills folder (`embabel-smith.skills-dir`, five location forms), and type a reply as the model produces it. The served surfaces depend on it and run it in-process. | done (change 03) |
| `modules/runtime/runtime-a2a` | The A2A surface: serves the runs over JSON-RPC (`POST /a2a`) and the platform's introspection endpoints — the A2A classes live here, not in the engine ([[a2a-endpoint]]). | added later |
| `modules/runtime/runtime-a2ui` | The A2UI surface: depends on the runtime for the engine and renders a specification's declared presentation — and its response as widgets — into a browser surface in-process, one page and the module's own A2A leg (`POST /a2a`, the agent card offering one skill per goal), plus the page's chrome (`GET /api/layout`, `GET /api/status`) and the run listing the admin observer pulls, port 18029 by default. | added later ([[a2ui-surface]]) |
| `modules/runtime/runtime-cli` | The CLI surface: a Spring Shell REPL over the engine. | added later ([[cli-surface]]) |
| `modules/runtime/runtime-tui` | The TUI surface: a Tamboui full-screen terminal UI over the engine. | added later ([[tui-surface]]) |
| `modules/runtime/runtime-copilotkit` | The CopilotKit surface: the Vue chat in `frontend/` served by the Java runtime that speaks the `/api/copilotkit` endpoint surface and runs `runtime-common` in-process, port 18030 by default. | added later ([[copilotkit-surface]]) |
| `modules/tools` | Tool addons, itself an aggregator of one submodule per capability family (`tools-coding`). The runtime depends on the addon at **provided** scope, so the runtime's own boot answers the `file` tool-group role while the studio's resolves neither — pinned from both sides by `CodingToolGroupsOnThisBootIT` and `CodingToolGroupsAbsentIT`. | added later |
| `modules/admin/admin-client` | The opt-in listing library: an event-ledger plus trace-store reader serving `GET /api/admin/runs` and the steps of one recorded run, pushing to the server when one is configured. Five runtime surfaces carry the dependency, but only the a2a and a2ui launchers set the flag from `EMBABEL_SMITH_ADMIN_CLIENT_ENABLED`; the beans are servlet-conditional, and cli and tui pin `web-application-type: none`, so the client never loads there. | added later ([[admin-surface]]) |
| `modules/admin/admin-server` | The read-only fleet window: registers runtimes, probes them over their standard served endpoints, and follows their runs (:18091). | added later ([[admin-surface]]) |
| `modules/trace` | The shared run-trace contract: one record shape the runtime writes and the studio and builder read. | added later |
| `modules/model-endpoints` | The env-driven model endpoint gate and the Gemini profiles (see [[model-endpoint]]). | added later |
| `modules/testsupport` | The fixtures the surfaces share so their contract tests cannot drift apart, published as a test-jar. | added later |
| `modules/studio` | The self-improving studio: the self-improvement loop (change 05) exposed as a web product — REST surface + Vue UI + loop scheduling (change 06). | done (change 06) |

See [[spec-sources]], [[embabel-smith-runtime]], [[embabel-smith-builder]], and [[embabel-smith-studio]] for each module's
behaviour.

The newest arrivals are one wave of December 2026 work: the **admin** family ([[admin-surface]]),
the GraalPy engine sibling ([[skill-scripts-graalpy]] — the verdict of POC 29, *build the engine,
JVM-only*), and the **runtime-copilotkit** chat surface ([[copilotkit-surface]]). The POC count the
product extracts from stands at 29 ([[what-the-pocs-prove]]).

## The six changes

The product is built in six numbered OpenSpec changes (01–06). Their folders and the main specs they
created were consolidated into `docs/` on 2026-11-15, so the paths below no longer exist — the durable
statement of each is the linked documentation page:

1. **01-product-module-foundation** — the `modules/` aggregator + the four skeleton modules + the
   enforcer ban. POCs frozen. **Archived 2026-11-08**; now [`docs/architecture/modules.md`](../../docs/architecture/modules.md).
2. **02-spec-sources-git-folder** — the `spec-sources` module (folder + git sources, content hash).
   **Archived 2026-11-08**; now [`docs/reference/spec-sources.md`](../../docs/reference/spec-sources.md) ([[spec-sources]]).
3. **03-smith-runtime-product** — the runtime: multi-agent ingest, per-run planner, trust tiers,
   JSONL trace. **Archived 2026-11-09**; now [`docs/architecture/runtime.md`](../../docs/architecture/runtime.md) ([[embabel-smith-runtime]]).
4. **04-smith-builder-product** — the builder: the full build pipeline and publish to a source.
   **Archived 2026-11-09**; now [`docs/architecture/builder.md`](../../docs/architecture/builder.md) ([[embabel-smith-builder]]).
5. **05-smith-self-improvement-loop** — the self-improvement loop (the `incubating →
   active` promotion and re-eval cycle that owns the lifecycle transitions). **Archived
   2026-11-09**; now [`docs/architecture/self-improvement-loop.md`](../../docs/architecture/self-improvement-loop.md) ([[embabel-smith-studio]]).
6. **06-smith-studio-product** — the studio's REST surface and web UI (thin controllers over the
   production cores, a Vue 3 + Quasar front end, and loop scheduling). **Archived 2026-11-09**; now
   [`docs/architecture/studio.md`](../../docs/architecture/studio.md). See [[embabel-smith-studio-web]].

All six changes (01–06) are implemented, committed, and archived. The product phase is **not**
finished, though — the work continued past the numbered set under its own change names (see below).

## After the six numbered changes

Follow-on work kept using the same OpenSpec process but dropped the numbering. The six changes below
landed and were archived in that window; their folders were consolidated into `docs/` on 2026-11-15,
and so were the main specs they created — the "new main spec" names in the table are lineage, not live
paths.

| Change | Landed | What it did |
| --- | --- | --- |
| `2026-11-12-agent-spec-rename` | 2026-11-12 | Renamed the vocabulary from "skill-pack" to **agent spec** across the repo — the unit is a spec, not a skill. Renamed the `skillsource` module to `specsource` and the `skill-*` main specs to `agent-spec-*` / `spec-sources`. |
| `2026-11-13-smith-studio-postgres-storage` | 2026-11-13 | Postgres-backed specification/discovery/trace storage with a hot-swappable binding → the `studio-storage` contract ([[embabel-smith-studio-storage]]). |
| `2026-11-14-builder-generation-engine` | 2026-11-14 | Moved generation out of the studio into the builder as the `AgentSpecGenerator` / `GenerationTechnique` seam, and added the `--technique` CLI option ([[embabel-smith-builder]], [[generation-approaches]]). |
| `2026-11-14-smith-studio-process-workspace` | 2026-11-14 | The Author-a-process home workspace and the Compose pane ([[studio-process-workspace]], [[studio-compose-editor]]). |
| `2026-11-14-builder-skill-target` | 2026-11-14 | `--target skill`: a second build output that emits a `SKILL.md` folder gated on with/without-skill lift → the skill build-gate contract ([[skill-output-target]]). |
| `2026-11-15-builder-process-target` | 2026-11-15 | The **two-candidate build** — one description, a single-agent spec and a multi-agent specification (multi-agent), both scored, one recommended ([[two-candidate-build]]). |

The second candidate is an **multi-agent specification**: a manifest naming an ordered set of member directories,
each of them an unchanged agent spec the runtime ingests on its own. The name arrived on 2026-11-26,
when the docs' "N-pack process" jargon retired and the classes followed it
(`spec-format`'s `model/MultiAgentSpec` + `model/MultiAgentSpecManifest`, `io/MultiAgentSpecReader` /
`MultiAgentSpecWriter`, `validation/MultiAgentSpecValidator`, and the builder's `MultiAgentSpecGenerator`,
`MultiAgentSpecRepair`, `MultiAgentSpecInvokerFactory`, `MultiAgentSpecPublishable`). The wire did not move with
it then: its keys are still `process` / `version` / `agents`, and the `@LlmTool` is still
`validateProcess` on the `process` tool group. The file itself moved on 2026-12-30 — `process.yml`
became `agents.yml`, and its `agents` list gained a second form, an entry carrying the member's
`computedHash`, `version`, `createdAt` and `updatedAt` beside its name — so a specification published
before the rename needs its manifest renamed to read. `ProcessStore` and POC 24's `gencmp.ProcessSpec`
kept their names on purpose.

The specification flows also moved where the improvement loop's mutable boundary sits. Of the builder's eight
`.jinja` prompts, five serve generation — `process_to_flow`, `process_to_flow_multi`,
  `business_process_discovery`,
`generate_skill`, `generate_evals` — and are the surface an improvement loop rewrites; `generate_skill`
is now on that mutable side and asks the model to author `scripts/*.js` beside the `SKILL.md`. The other
three are the scoring instrumentation — `grade_eval` plus the two eval arms `agent_baseline` and
`agent_with_skill` — and stay off the mutable surface **by placement**: they are classpath resources
under `src/main/resources/prompts`, while the builder's flow also lives as specifications under
`modules/builder/builder-common/src/main/resources/specs/` — classpath resources too now, which is the half
that moved. The boundary is directory rather than class membership: `prompts/` holds the referee and
`specs/` the surface an improvement loop rewrites, and each specification-driving generator names its specification as
`core/BuilderAgentSpecPaths.directory(<specification>)` over `spec-format`'s `SpecFolders.classpath` instead of a
`Path.of` resolved against the working directory. So
the split is by directory and by kind of surface at once. That
placement is why `skill/ScorerPromptBoundaryTest` can hold the line at all — a mutation
confined to specification files has no route to the referee, and what the test still has to catch is someone
copying the referee's own wording into a step prompt.

**`prod-model-layer` is finished and settled.** It unified the production modules' model layer on
Embabel's `Ai`, deleting the hand-rolled OpenAI-compatible callers the POC-era code carried into
`modules/`. The rule is now stated in
[`docs/architecture/model-layer.md`](../../docs/architecture/model-layer.md)
("Every model call under `modules/` goes through Embabel's `Ai` layer"), enforced by two
ArchUnit rules — `BuilderArchitectureTest` and `StudioArchitectureTest`, each module pinning its own
bytecode check over its production classes. See [[model-calls-go-through-ai]].

## What the contract looks like now

There is no specs tree to read any more. Archiving with plain `openspec archive` regenerates capability
specs under `openspec/specs/` as it promotes each change's delta into them, so after the 2026-11-15 purge
the trees had refilled to 140 files — 25 capability specs and 20 archived folders, nothing active — and
`docs/` absorbed and deleted them a second time on 2026-11-25. The purge has recurred since: the most
recent instance is the **sixth**, 2026-12-15, whose four never-archived folders (`admin-client`,
`admin-server`, `poc-29-graalpy-skill-script-spike`, `studio-renders-a2ui`) went into `docs/` the same
day — the admin contracts into [`docs/architecture/admin.md`](../../docs/architecture/admin.md) and
`studio-renders-a2ui`'s open boxes into [`docs/evidence/backlog.md`](../../docs/evidence/backlog.md)
§Studio. Before it, `a2ui-generic-ui`: archived 2026-12-09 with its fourteen requirements as two
capability specs (`specification-presentation` and `runtime-ui-surface`), then folded the same day — the
presentation contract was already carried by
[`docs/concepts/presentation-declaration.md`](../../docs/concepts/presentation-declaration.md),
and the surface contract joined [`docs/architecture/runtime.md`](../../docs/architecture/runtime.md) §A2A
surface — leaving `openspec/` at the same three files. At HEAD `openspec/` holds only
`config.yaml` and two `.gitkeep` placeholders; the check for whether another purge is owed is
`find openspec -type f | wc -l`, where 3 is clean — the config plus the two placeholders. Counting only
`openspec/changes` and `openspec/specs` prints 2, because `config.yaml` sits above both trees.
[`docs/evidence/backlog.md`](../../docs/evidence/backlog.md) §Re-creating a planning change owns that account,
including why the workflow survives the deletion: `make setup` still installs the OpenSpec CLI, so
starting a change is still valid and the capability specs it would edit are these `docs/` pages.

So the capability names this page used to enumerate are lineage, not paths: they are the promoted
requirements of changes that shipped, carried now by the `docs/` pages they were folded into, where they
overlap the reference prose rather than replacing it. `docs/` remains the durable reference and the code
outranks both where they disagree. Nothing remains open — the four boxes that were still unchecked when
the trees went are recorded in [`docs/evidence/backlog.md`](../../docs/evidence/backlog.md) §Pending right now, and
none of them is code.

## How it maps to the POCs

- `spec-sources` generalizes POC 18's content-hash / drift input and the specification-reading the POCs did
  ad hoc ([[spec-lifecycle]], [[agent-spec-format]]).
- `runtime` extracts POC 1's no-code ingest + run and generalizes it to **multi-agent** (POC 6),
  adds POC 10's trust tiers and a per-run JSONL trace ([[runtime-run]], [[trust-tiers]]).
- `builder` extracts POC 2/3 (build), POC 5 (eval), POC 9 (refine), POC 21 (security gate), and
  POC 18 (lifecycle stamp) into one deterministic pipeline ([[builder-pipeline]],
  [[eval-guided-refinement]], [[spec-security-scanning]]).
- `studio` runs the self-improvement loop over the runtime's traces: it detects failure / regression
  / drift, refines the failing steps, gates the candidate (validate → security → re-eval → strict
  baseline), and republishes through the builder's publishers ([[embabel-smith-studio]], [[spec-lifecycle]]).
  The engine behind that bullet moved into the builder on 2026-11-21 (`builder/improve`), so the studio
  now drives the loop rather than containing it; nothing about the loop's behaviour changed, and this
  page's account of the original change 05 split still describes what the code does.

The format contract is unchanged — the product reads and writes the same YAML agent specs the POCs
do ([[agent-spec-format]], [[validate-before-write]]).
