---
title: "Architecture and module map"
type: "overview"
status: "active"
language: "default"
source_paths:
  - "pom.xml"
  - "poc/pom.xml"
  - "modules/pom.xml"
  - "modules/builder/pom.xml"
  - "modules/runtime/pom.xml"
  - "modules/README.md"
  - "docs/architecture/modules.md"
  - "poc/poc-support/README.md"
updated_at: "2026-12-26"
---

# Architecture and module map

Embabel Smith is a Maven **multi-module** project (design D1). The parent POM (`pom.xml`)
centralizes the Embabel version (1.5.6), the `repo.embabel.com` repository, the Spring Boot BOM,
and the test dependencies. There are two trees: the POCs under a `poc/` aggregator
(`poc/pom.xml`) — each independently buildable and runnable, so a failure isolates to one claim —
and the product under a `modules/` aggregator (`modules/pom.xml`) — **21 leaf modules**: seven nested
families (`spec/`, `builder/`, `skills/`, `runtime/`, `tools/`, `admin/`, `a2ui/`) wrapping seventeen of them
and three standalones (`trace`, `model-endpoints`, `studio`), extracting
proven POC logic (see [[product-phase]] for the six changes that built the first six). The durable module map is
[`docs/architecture/modules.md`](../../docs/architecture/modules.md), which opens with a mermaid module map; `modules/README.md` carries the module table, and each family now
carries its own README (`spec/`, `builder/`, `skills/`, `runtime/`, `tools/`, `admin/`), while the root
`README.md` carries only prose about what ships, no table.

One asymmetry matters day to day: **the POCs are not in the default reactor.** The root POM's default
`<modules>` is `modules`; `poc` sits inside a profile, so an ordinary `mvn` or `make`
run never builds or tests a POC — they build with `-Ppoc` (or `make … POC=1`), and `-pl poc/...` needs
the same flag. The POCs are frozen evidence, so keeping them out of the default build is deliberate.

```
embabel-smith/            parent POM (pom packaging; default reactor = modules)
├── modules/                 aggregator for the product modules (extract, never depend on POCs)
│   ├── spec/                   nested aggregator: the agent-spec contract
│   │   ├── spec-format         the agent spec FORMAT owner — shared by everyone
│   │   └── spec-sources        folder:/git: spec sources + content hash (change 02)
│   ├── trace                   the run-trace record and store
│   ├── model-endpoints         the env-driven model endpoint + Gemini profiles
│   ├── testsupport             the shared test fixtures, published as a test-jar
│   ├── builder/                nested aggregator: the builder tree
│   │   ├── builder-common      the builder machinery as a library: pipeline, eval, security, publish, the improvement loop
│   │   └── builder-cli         the CLI surface: the picocli embabel-smith commands + the native binary
│   ├── tools                   tool addons, itself an aggregator of one submodule per capability family (coding); a2a depends on it at provided scope
│   ├── skills/                 nested aggregator: the skill machinery
│   │   ├── skill-scripts-js    the in-JVM GraalJS skill-script engine — the builder and the runtime both depend on it
│   │   ├── skill-scripts-py    the GraalPy sibling, same SPI; the `graalpy` choice is refused in a native binary
│   │   └── skill-evaluator     Tier 1 static skill checks; the builder's inspect gate is its only prod consumer
│   ├── runtime/                nested aggregator: the runtime tree
│   │   ├── runtime-common      the runtime engine: run service, JSONL trace, remote-action bridge (change 03)
│   │   ├── runtime-a2a         the A2A surface: serves runs over JSON-RPC + platform introspection
│   │   ├── runtime-a2ui        the A2UI surface: renders a specification's declared presentation — and its response as widgets — into a browser surface (:18029)
│   │   ├── runtime-cli         the CLI surface: a Spring Shell REPL over the engine
│   │   ├── runtime-tui         the TUI surface: a Tamboui full-screen terminal UI over the engine
│   │   ├── runtime-copilotkit  the CopilotKit surface: the Vue chat plus the /api/copilotkit endpoint surface in one process, running the engine in-process (:18030)
│   │   └── runtime-msteams     the MS Teams surface: a Bot Framework messaging endpoint answering with Adaptive Cards (:18031)
│   ├── a2ui/                   nested aggregator: the shared render contract below the rendering surfaces
│   │   └── a2ui-render         the emitter, layout resolver, flow templates and goldens every rendering surface draws from
│   ├── admin/                  nested aggregator: the administration surface family ([[admin-surface]])
│   │   ├── admin-client        the opt-in listing library, servlet-conditional (a2a + a2ui load it)
│   │   └── admin-server        the read-only fleet window: registers, probes and follows runtimes (:18091)
│   └── studio                  the self-improving studio (changes 05–06; the loop engine now lives in the builder)
└── poc/                  aggregator for the POC modules — built only with -Ppoc; they consume poc-support's repackaged copies, never a product module
    ├── poc-1-no-code-runtime          POC 1 — keystone: ingest a specification, run a plan
    ├── poc-2-nl-compile               POC 2 — description → draft
    ├── poc-3-builder-agent            POC 3 — the builder @Agent
    ├── poc-4-agent-spec-format             POC 4 — on-demand load of one exported goal
    ├── poc-5-eval                     POC 5 — score a goal-type spec
    ├── poc-6-agent-spec-composition        POC 6 — GOAP chains two independent specifications
    ├── poc-7-runtime-adapter          POC 7 — a spec invokes a CLI (shell tool group)
    ├── poc-8-retrieval                POC 8 — lexical retriever over same-typed specs
    ├── poc-9-quality-refinement       POC 9 — eval-guided prompt rewrite
    ├── poc-10-trust-tiers             POC 10 — per-tier allowlist + input guardrail
    ├── poc-11-progressive-disclosure  POC 11 — plan context stays constant under load
    ├── poc-12-semantic-retrieval      POC 12 — retrieval at 200+ scale + the shadowing failure
    ├── poc-13-remote-mcp              POC 13 — a spec published + invoked as a remote MCP tool
    ├── poc-14-composer                POC 14 — the spec Composer (headless canvas + composite)
    ├── poc-15-composer-ui             POC 15 — the visual builder UI (canvas + panes)
    ├── poc-16-remote-action           POC 16 — the remote-action bridge (GOAP over HTTP)
    ├── poc-17-gliner-retrieval        POC 17 — GLiNER2 transformer spec classification
    ├── poc-18-agent-spec-lifecycle         POC 18 — spec lifecycle / drift detection
    ├── poc-19-small-llm-selector      POC 19 — small-LLM spec selection (Docker-served)
    ├── poc-20-semantic-embedding      POC 20 — the real semantic EmbeddingService
    ├── poc-21-agent-spec-security          POC 21 — install-time spec security / vulnerability scanning
    ├── poc-22-unified-ui              POC 22 — the unified builder UI (Vue 3 + Quasar SPA)
    ├── poc-23-remote-embedding-scale  POC 23 — remote embedding selection at scale (to 1000 specs)
    ├── poc-24-generation-approaches   POC 24 — single-shot vs the Embabel NL compiler
    ├── poc-25-skill-generation        POC 25 — blueprint → Agent Skills, with/without-skill eval
    ├── poc-26-graaljs-skill-scripts   POC 26 — Agent Skill scripts run in-JVM on GraalJS
    ├── poc-27-recursive-self-improvement  POC 27 — can the builder improve its own building process?
    ├── poc-28-a2ui-generic-ui        POC 28 — a generic A2UI renderer presents arbitrary specifications; the live leg runs a real agent
    ├── poc-29-graalpy-skill-script-spike  POC 29 — GraalPy as the second script engine: build the engine, JVM-only
    ├── poc-30-scada-control-room     POC 30 — an observation-only control room assembles from what admin-server serves
    └── poc-31-hitl-form-step         POC 31 — a HITL form step parks, survives restart, resumes on submission
```

## The dependency shape

The key structural fact: **the format is a shared contract, not a hub module**. The agent spec format
(data model, YAML I/O, validation) lives in `spec-format`, which is **framework-free** — no Embabel or
Spring imports, so it is fully offline-testable. The POCs consume **repackaged** copies of the
contract through `poc-support` and depend on no product module — the product has moved beneath the
copies: the spec format lives under `smith.specformat` in the product, under `smith.common` in
poc-support, the layout the POC sources import (`poc/poc-support/README.md`); the product modules
depend on `spec-format` and Embabel directly. The format never knows Embabel exists. Individual
files can still be byte-identical — `PromptTemplates` and the seven builder jinja prompts diff clean
against the product copies — but the tree as a whole is not verbatim.

- **POC 1** (`poc-1-no-code-runtime`) — the keystone. Consumes the format, maps it onto Embabel
  `DynamicType`/`DomainType`, ingests via `YmlStepSpecRepository`, plans and runs. See
  [[runtime-run]].
- **POC 3** (`poc-3-builder-agent`) — produces the format. Wraps Embabel's NL compiler, then
  validates and writes using the format. See [[builder-pipeline]].
- **POC 5** (`poc-5-eval`) — reuses POC 1's `StepSpecAssembler` and `AgentSpecTypeMapper` (it
  depends on `poc-1-no-code-runtime`) to deploy the target spec, then scores it via
  `AgentInvocation`. See [[eval-scoring]].
- **POC 2** (`poc-2-nl-compile`) — de-risks the NL→draft path in isolation. See [[nl-compile]].
- **POC 4** (`poc-4-agent-spec-format`) — proves the exported-goal-as-spec primitive and on-demand
  loading. See [[spec-format-on-demand]].

POCs 6–26 are independent consumers of the format, each adding one capability:
composition ([[spec-composition]]), CLI invocation ([[runtime-adapter]]), retrieval
([[retrieval-shadowing]]), eval-guided refinement ([[eval-guided-refinement]]), trust tiers
([[trust-tiers]]), progressive disclosure ([[progressive-disclosure]]), semantic retrieval at scale
(POC 12), remote/MCP invocation ([[runtime-adapter]]), the spec Composer and the visual builder UI
([[spec-composer]]), the remote-action bridge ([[runtime-adapter]]), GLiNER2 classification
([[shadowing-remedies]]), spec lifecycle / drift ([[spec-lifecycle]], applied in the POC 15
canvas), small-LLM selection ([[shadowing-remedies]]), the real semantic `EmbeddingService`
([[shadowing-remedies]]), install-time security scanning ([[spec-security-scanning]]), the unified
builder UI (POC 22, a Vue 3 + Quasar SPA over the POC 15 REST surface), and remote embedding
selection at scale (POC 23, [[shadowing-remedies]]).

POCs 24–27 step outside the spec-format envelope and probe the **generation**, **portable-unit** and
**self-improvement** questions that the product's authoring workspace now rests on: which generator
produces a usable multi-agent flow ([[generation-approaches]]), whether the portable unit can be an
Anthropic `SKILL.md` instead of a YAML spec ([[skill-generation]]), whether a skill's own JavaScript can
execute inside the agent's JVM without breaking the no-compilation rule
([[skill-scripts-graaljs]]), and whether the builder can improve the process it builds with — the
verdict there is *not proven* ([[what-the-pocs-prove]]). POC 28 goes on to the product's own surface:
one generic renderer presenting arbitrary specifications through an unmodified official renderer, its live leg
running a real agent ([[a2ui-surface]]). See [[what-the-pocs-prove]] for the per-POC verdicts.

**The product modules** (`modules/`) are a *second* set of consumers of the same format, but with a
harder rule: they depend on the shared contract modules (`spec-format`, `trace`) and Embabel directly,
**never** on a `poc-*` artifact (enforced by the enforcer ban in `modules/pom.xml`) — and the POCs,
conversely, depend on no product module at all, consuming `poc-support`'s repackaged copies
(enforced by `ban-product-dependencies` in `poc/pom.xml`). `spec-sources` is framework-free like
`spec-format`; runtime's `runtime-common` is the engine the five served surfaces ride rather than own
one — `runtime-a2a`, `runtime-cli`, `runtime-tui`, the browser-facing `runtime-a2ui` and
`runtime-copilotkit` all depend on it and run it in-process — and the builder's `builder-common` is
the library the `builder-cli` app exposes; both trees reuse the same ingest/build seams the POCs
proved.
See [[product-phase]] for the six changes that build them.

## The two "seams"

Two classes are the deliberate boundaries between the format and the framework:

- `poc/poc-1-no-code-runtime/.../AgentSpecTypeMapper.java` — maps pure-data `DynamicTypeDef`s to
  Embabel `DynamicType`s so the platform's data dictionary knows the specification's intermediate types.
- `poc/poc-3-builder-agent/.../DraftToAgentSpec.java` — maps Embabel's NL-compiler output
  (`AgentCompilationResult`) back into the format's `AgentSpec`, so the builder's downstream steps
  operate on the format's own types.

POCs 6, 7, 9, and 10 repeat the same `DynamicTypeDef → DynamicType` mapping inline (a small
`runtimeTypes(specification)` helper each) rather than centralizing it — the seam *pattern* is reused, not
the class. Keeping Embabel-specific types confined to these helpers (and the endpoint-gated
compile step) is what preserves the "format is pure data" invariant. See [[agent-spec-model]] and
[[no-code-ingestion]].

## How it fits Embabel's model

The runtime seam is: `DynamicTypeDef` → Embabel `DynamicType`; `ActionStepSpec`/`GoalStepSpec` →
Embabel `PromptedActionSpec`/`GoalSpec`; ingested via `YmlStepSpecRepository` +
`StepSpecAgentScopeBuilder.deploy()` (no compilation). The exported goal's `outputTypeName` is
the type a run returns. See [[exported-goal-as-spec]] and [[no-code-ingestion]].
