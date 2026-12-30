---
title: "What is Embabel Smith?"
type: "overview"
status: "active"
language: "default"
source_paths:
  - "README.md"
  - "pom.xml"
  - ".github/workflows/offline-verification.yml"
updated_at: "2026-12-26"
---

# What is Embabel Smith?

Embabel Smith is a **multi-module Maven project** on **Embabel 1.5.6** and **Java 25** — POC evidence
under `poc/`, a working product under `modules/`: twenty-one leaf modules in seven nested families plus three
standalones (see [[product-phase]] and [[architecture]]). `README.md` is the overview of it
— two diagrams, the sample specification, and pointers to `docs/index.md` and this wiki — and holds no command
reference. It proves one idea end to end:

> A *builder agent* turns a natural-language description into an **agent spec** (a directory of
> pure YAML, no code), validates it before writing, and emits it. A separate **fixed no-code
> runtime** ingests that agent spec with **zero compilation** and runs a plan over its exported
> goal.

Two roles, one contract:

- **Producer** — POC 3 (`poc/poc-3-builder-agent`) writes the agent spec; the product's builder
  (`modules/builder/builder-cli`, `embabel-smith build`) writes it today.
- **Consumer** — POC 1 (`poc/poc-1-no-code-runtime`) reads and runs it; the product's runtime engine
  (`modules/runtime/runtime-common`) does so today, served over A2A, the CLI, the TUI and the browser's
  A2UI surface ([[a2a-endpoint]], [[cli-surface]], [[tui-surface]], [[a2ui-surface]]), watched by the
  read-only admin fleet window ([[admin-surface]]), with a CopilotKit chat surface ([[copilotkit-surface]])
  and the studio workspace on top ([[studio-workspace-shell]]).
- **Shared contract** — `modules/spec/spec-format` owns the agent spec format so both sides are
  checked against the same schema. See [[agent-spec-format]] and [[agent-spec-model]].

## The core idea: "specs, not agents"

The POC is a vehicle for a research thesis (see
`docs/research/03-embabel-spec-agent-builder-design.md`). The claim: Embabel *already* implements the
"specs, not agents" paradigm from the agent-skills literature — it just calls specs **exported
goals** (`export: true`) and the spec router the platform's **GOAP** planner. See
[[exported-goal-as-spec]].

The full "specs layer" — a semantic **Spec Registry**, a drag-and-drop **Spec Composer**, and
**MCP/remote** runtime adapters — is the long-term target (doc 03 §6). The POCs have now built and
exercised most of it; see [[what-the-pocs-prove]] for what is proven and what is still open.

## What each POC proves

Each POC is an independent module so a failure isolates to one claim (design D1). See
[[architecture]] for the module map and [[getting-started]] for the run commands — the per-POC launchers
are in `docs/research/04-poc-run-results.md` §Re-run:

**Feasibility core (POC 1–5):**

- **POC 1** — an agent spec can be ingested with no compilation and run to a goal output.
- **POC 2** — a description can be compiled into a draft (actions + goal + types + issues).
- **POC 3** — a builder agent produces a *validated* agent spec with deterministic structure.
- **POC 4** — an exported goal is a callable spec whose chain loads on demand.
- **POC 5** — a goal-type spec can be scored, and a failing task can drive a prompt rewrite.

**GOAP-based extensions (POC 6–20):**

- **POC 6** — specs compose: GOAP chains an action from two independent specifications through a shared
  intermediate type. See [[spec-composition]].
- **POC 7** — a spec invokes a real CLI via an injected `shell` tool group. See
  [[runtime-adapter]].
- **POC 8** — a lexical retriever disambiguates among same-typed specs (spec shadowing). See
  [[retrieval-shadowing]].
- **POC 9** — eval-guided refinement lifts a weak LLM-authored spec (0% → 100%). See
  [[eval-guided-refinement]].
- **POC 10** — trust tiers gate tool groups; a global guardrail blocks a prompt injection. See
  [[trust-tiers]].
- **POC 11** — the plan context stays constant while a bundled reference grows 100×. See
  [[progressive-disclosure]].
- **POC 12** — semantic retrieval at scale: clean at 200+ distinct specs, but near-duplicate
  shadowing collapses P@1 for both the lexical and a dense retriever — a curation problem.
- **POC 13** — a spec is auto-published as a remote MCP tool and invoked over the network. See
  [[runtime-adapter]].
- **POC 14** — the spec Composer: specs chain on a type-checked canvas and export as a composite
  agent spec that runs end-to-end. See [[spec-composer]].
- **POC 15** — the visual builder UI: a drag-and-drop canvas over POC 14's model, plus a
  curation-aware **retrieval pane** (POC 18), an **author pane** (POC 2), an **eval/refinement
  pane** (POC 9), and a **curate re-eval** (POC 18). See [[spec-composer]].
- **POC 16** — a GOAP plan plans over, and executes over HTTP, a remote action running on a
  sidecar. See [[runtime-adapter]].
- **POC 17** — a GLiNER2 transformer scores the query by *meaning* and breaks the shadowing tie
  lexical and dense text-similarity cannot.
- **POC 18** — spec lifecycle / drift: a proactive re-eval moves a spec through
  incubating → active → degraded → retired (applied in the POC 15 canvas).
- **POC 19** — a small (0.6B) LLM, served in a Docker container, selects specs — beats text
  similarity, trails the transformer.
- **POC 20** — a real semantic `EmbeddingService` (an ONNX sentence-encoder) behind the
  `SpecScorer` seam.

**Nine more since (POC 21–29)** moved past the spec-format envelope into generation, portable units,
self-improvement and the product's own surfaces: install-time skill security (21), the unified builder
UI (22), remote embedding selection at 1000-spec scale (23), single-shot vs the Embabel NL compiler
(24), blueprint → Agent Skills (25), GraalJS skill scripts (26), whether the builder can improve its
own building process (27 — verdict: *not proven*), a generic A2UI renderer presenting arbitrary specifications
through the unmodified official renderer (28), and GraalPy as the second script engine (29 — verdict:
*build the engine, JVM-only*). [[what-the-pocs-prove]] carries all of them.

The per-POC verdicts, caveats, and run evidence are distilled in [[what-the-pocs-prove]].

## Offline vs. endpoint-gated

The whole project **builds and tests offline** (`make build` / `make test`, or bare `mvn verify`). Only
the steps that actually call a model are **endpoint-gated** and require a live OpenAI-compatible
endpoint — see [[model-endpoint]]. POC 8 (retrieval) and POC 11 (progressive disclosure) are fully
offline; the rest of the run paths are endpoint-gated. This split is what lets CI verify all non-LLM
logic without any model: `.github/workflows/offline-verification.yml` runs the Makefile targets
(`make build`, `make test`, `make lint`), not a bare `mvn verify`, and `make test` still excludes the
live group by tag.

Two things that trip people up: the POCs sit **outside the default reactor** (they build with `-Ppoc`,
so a plain `mvn verify` covers `modules/` only), and the endpoint-gated tests are
excluded by tag by default — `make test-live` is the opt-in, not `make test`. See
[[getting-started]] and [[build-tooling]].
