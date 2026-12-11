---
title: "The studio's process workspace: author a GOAP flow from documents"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "modules/embabel-smith-studio/frontend/src/panes/ProcessWorkspace.vue"
  - "modules/embabel-smith-studio/src/main/java/org/iromu/embabel/smith/studio/store/GenerateController.java"
  - "modules/embabel-smith-studio/src/main/java/org/iromu/embabel/smith/studio/store/SimulateController.java"
  - "modules/embabel-smith-studio/src/main/java/org/iromu/embabel/smith/studio/store/DiscoverController.java"
  - "modules/embabel-smith-studio/src/main/java/org/iromu/embabel/smith/studio/extract/ExtractController.java"
  - "modules/embabel-smith-studio/src/main/java/org/iromu/embabel/smith/studio/skill/SkillController.java"
  - "modules/builder/embabel-smith-builder/src/main/java/org/iromu/embabel/smith/builder/skill/PublishedSkillHost.java"
  - "modules/builder/embabel-smith-builder/src/main/java/org/iromu/embabel/smith/builder/blueprint/BlueprintLoader.java"
  - "modules/builder/embabel-smith-builder/src/main/java/org/iromu/embabel/smith/builder/core/SpecPromptCaller.java"
  - "modules/embabel-smith-studio/src/main/java/org/iromu/embabel/smith/studio/generate/FlowValidator.java"
  - "modules/embabel-smith-studio/src/main/java/org/iromu/embabel/smith/studio/store/PackSkillFiles.java"
  - "modules/builder/embabel-smith-builder/src/main/java/org/iromu/embabel/smith/builder/blueprint/ProcessExtractor.java"
  - "modules/builder/embabel-smith-builder/src/main/java/org/iromu/embabel/smith/builder/blueprint/BusinessProcessDiscovery.java"
  - "modules/builder/embabel-smith-builder/src/main/resources/prompts/business_process_discovery.jinja"
  - "examples/blueprints"
updated_at: "2026-12-11"
---

# The studio's process workspace

The studio's **home page** (`/`, aliased `/process`) is not a dashboard — it is a four-stage
wizard that takes you from a pile of business documents to a published agent spec
([[agent-spec-format]]). It is the product counterpart of the POC 2 / POC 3 NL-authoring path,
re-pointed at the production cores ([[embabel-smith-builder]], [[embabel-smith-runtime]]).

The wizard does not own the frame it renders in: `App.vue` is the workspace shell, and this stage flow
sits inside it with its own canvas and corner controls ([[studio-workspace-shell]]). It keeps its own
**Download** and **import** for the pack on screen (`ProcessWorkspace.vue:891,955,1576,1625`) — those now sit
beside the header's file cluster rather than replacing it, which is the difference a pane makes to a
wizard that used to draw the whole page. (Its import field takes a **filesystem path** — the shell's
toolbar Import is a different route: a browser folder pick with a preview first,
[[studio-workspace-shell]].) The stages, endpoints and delegates below are unchanged by that.

The stages: **Discover → Generate → Simulate → Publish**.

## Discover — find the processes in your documents

`POST /api/discover` (`store/DiscoverController.java:26`) runs
`builder/blueprint/BusinessProcessDiscovery.java` over a **docs path** or a **repo URL** (cloned) —
the UI's third source mode, pasted **text**, is carried into Generate as a blueprint rather than
sent to Discover (`ProcessWorkspace.vue:1050-1055,1465-1470`). It uses the
`prompts/business_process_discovery.jinja` prompt and returns the business processes it found. The
controller is **offline-safe** and records each run to the discovery history best-effort, so a
history-write failure never fails the request. History is readable at `GET /api/store/discoveries`.

`POST /api/extract` (`extract/ExtractController.java:32`,
`builder/blueprint/ProcessExtractor.java`) is the
adjacent step: run the same discovery prompt over the documents and pull the process *detail* out as
markdown, which is the blueprint Generate consumes. It calls the model through the builder's
`SpecPromptCaller` seam (`builder/core/AiSpecPromptCaller` in production) — the studio's own
raw-endpoint caller was removed with the `prod-model-layer` change ([[model-calls-go-through-ai]]) —
and, like Generate, returns the structured `MODEL_NOT_CONFIGURED` error with no endpoint configured.

## Generate — documents to a GOAP flow

`POST /api/generate` (`store/GenerateController.java:30`) is **endpoint-gated**: without
`OPENAI_CUSTOM_*` it returns the structured `MODEL_NOT_CONFIGURED` error rather than failing
([[model-endpoint]]). It reaches the model through a narrow `GenerateFn` seam, so the controller is
offline-testable.

The pipeline: `builder/blueprint/BlueprintLoader.java` reads the blueprint documents, the builder's
generator for the chosen technique asks the model for the pack, and `generate/FlowValidator.java`
checks the produced flow before the UI ever renders it (`config/StudioConfiguration.java`
`generateFn`).

**The technique selector matters.** The request carries `technique`, and the UI offers
*Single-shot* and *Embabel NL compiler* (`ProcessWorkspace.vue:1056-1059`). `StudioConfiguration`
dispatches over the builder's `Map<GenerationTechnique, AgentSpecGenerator>`, built with
`AgentSpecGenerators.production(ai, platform)`. The studio owns **no** generator of its own. The two
techniques are what POC 24 measured head to head; see [[generation-approaches]].

## Simulate and Publish

`POST /api/simulate` (`store/SimulateController.java:27`, a `SimulateFn` seam) dry-runs the flow so
you see the plan before committing it. The seam (`config/StudioConfiguration.java`) writes the pack to
a fresh named subdirectory of a throwaway temp dir — the folder source scans immediate subdirectories —
and runs it through the run service. One thing it does before the run that is easy to miss
(`b210e58`): the in-memory model carries no skills, so a pack whose steps `reference` skills would, as a
throwaway copy, declare references it carries nothing for and the folder source would refuse it. The
skill files the studio stored for the pack therefore go back under the copy first
(`store/PackSkillFiles.java`'s `restore`, from the store's `pack_files` rows — see
[[embabel-smith-studio-storage]]); unbound storage restores nothing and lets the source's own message explain
the refusal. Pinned by `StudioConfigurationSimulateFnTest` and `PackSkillFilesTest`.

`Publish` sends the pack to a chosen source
(`folder:` or `git:`) through the builder's publishers — the same `builder.publish.*` classes the CLI
uses ([[embabel-smith-builder]], [[spec-sources]]). Saving a pack to the durable store goes through
`POST /api/store/packs` ([[embabel-smith-studio-storage]]).

The publish panel also lists **published skills** (`skill/SkillController.java` → the builder's
`skill/PublishedSkillHost.java`), read from the directory at `embabel-smith.studio.skills-dir` and listed only
as name, description and script count — the flow model knows steps and a goal, so a skill is never a
node. The two catalogs share no entries: `builder-skill-from-process` is a spec-pack manifest,
`interpreter-escalate` exists only in the durable store, and `skill-card-generator` is a shipped skill
with no pack entry. Listing them is therefore orientation, not a loader.

## Where the sample blueprints live

`examples/blueprints/` holds five worked examples the workspace is designed against: **Aurora**
and **Sentinel** (each a single `system_specification.md`) and **TradingAgents**,
**agentic-software-factory** and **deer-flow** (each a multi-document set: overview, actors, rules,
states, workflows, exceptions). Feed one of these directories to Discover as a docs path.

**Tests:** `GenerateControllerTest`, `ProcessExtractorTest`, `StudioConfigurationGenerateFnTest`,
`StudioConfigurationSimulateFnTest` (the simulate seam restores stored skill files, and runs on anyway
with unbound storage), `PackSkillFilesTest` (the capture/restore round-trip),
plus the front-end Vitest suite. Related: [[studio-compose-editor]], [[studio-workspace-shell]],
[[embabel-smith-studio-web]].
