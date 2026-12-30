---
title: "What the POCs prove (vs. the theory)"
type: "overview"
status: "active"
language: "default"
source_paths:
  - "docs/architecture/builder.md"
  - "docs/architecture/self-improvement-loop.md"
  - "docs/architecture/modules.md"
  - "poc/poc-24-generation-approaches/README.md"
  - "poc/poc-25-skill-generation/README.md"
  - "poc/poc-26-graaljs-skill-scripts/README.md"
  - "poc/poc-27-recursive-self-improvement/README.md"
  - "poc/poc-28-a2ui-generic-ui/README.md"
  - "poc/poc-29-graalpy-skill-script-spike/README.md"
  - "poc/poc-30-scada-control-room/README.md"
  - "poc/poc-31-hitl-form-step/README.md"
  - "poc/poc-32-output-guardrails/README.md"
  - "poc/poc-33-skill-alignment-probe/README.md"
  - "docs/evidence/backlog.md"
updated_at: "2026-12-30"
---

# What the POCs prove (vs. the theory)

This page is the **conclusion** of the POC run (2026-11-02, re-verified 2026-11-03 ×2 + 2026-11-04)
against the hypothesis in docs 01–03. It answers: what did the POCs actually prove, what did they
not, and what is still missing. The raw run evidence (green loop, offline baseline, defects fixed)
lives in `docs/research/04-poc-run-results.md` §Run evidence evidence, with its per-area numbers under §Shared
results by hypothesis area; the commands that reproduce them were in `docs/guides/rerun-a-poc.md`, retired
with the iteration-10 wave — the re-run mechanics, the `-Ppoc` reactor rules, are in
`docs/architecture/modules.md`. This page distills the verdict. The POC suite is now
**frozen evidence** for the [[product-phase]] (the `modules/` modules that extract this proven logic).

## The hypothesis, in one line

> A single Embabel agent can load a YAML spec (an exported goal) on demand, run it via a
> deterministic (non-LLM) GOAP plan, and produce the spec from a natural-language description —
> no compilation, no multi-agent fleet.

Doc 01: *"Embabel already ships ~70% of the pieces; the missing piece is the builder UI."* Doc 03
adds that making it **GOAP-based at scale** needs three more components: a Spec **Registry**, a
**Composer**, and a **Runtime Adapter**.

## Verdict

The POCs **prove the feasibility core** (the "70% already there") and confirm doc 03's claim that
*Embabel is a specs runtime*, now extended well beyond the single-spec case:

- **Proven:** no-compile ingestion · exported-goal-as-spec · portable lossless specification · NL→draft ·
  the end-to-end loop · **spec composition** (POC 6) · **CLI invocation** (POC 7) ·
  **lexical retrieval/disambiguation** (POC 8) · **eval-guided refinement** (POC 9) ·
  **trust tiers + guardrails** (POC 10) · **progressive disclosure under load** (POC 11) ·
  **retrieval at 200+ spec scale + the shadowing failure mode** (POC 12) · **remote / MCP
  invocation** (POC 13) · **the spec Composer** (POC 14) · **the visual builder UI** (POC 15, now
  with retrieval / author / eval-refinement / curate panes) · **the remote-action bridge** (POC 16)
  · **a GLiNER2 transformer breaks the shadowing tie** (POC 17) · **spec lifecycle / drift
  detection** (POC 18) · **small-LLM spec selection + self-contained Docker model serving** (POC
  19) · **the real semantic `EmbeddingService`** (POC 20) · **install-time spec security /
  vulnerability scanning** (POC 21) · eval wiring + **score stability** (POC 5) · any
  OpenAI-compatible endpoint · single-agent, no-orchestration execution. All three Phase 1
  components doc 03 lists (Registry, Composer, Runtime Adapter) are now built — and the builder UI
  doc 01 names as the missing piece now exists. **All three of doc 03 §2.3's runtime bridges are
  proven** (shell → POC 7, MCP → POC 13, remote action → POC 16).
- **Not proven / not built:** a real semantic **`EmbeddingService`** is now **built** (POC 20 — a
  genuine ONNX sentence-encoder behind the `SpecScorer` seam); what it does *not* do is cure the
  near-duplicate shadowing collapse on its own (33% vs lexical 17% / dense 0% at full scale) — the
  real fix is library curation (dedup / lifecycle, POC 18), which the POC 15 canvas now **applies**
  (its retrieval pane drops retired specs and de-ranks degraded ones; a curate re-eval moves a
  spec through the lifecycle). The drag-and-drop UI (POC 15) now also carries a **retrieval
  pane** (curation-aware), an **NL-authoring pane** (POC 2/3), an **eval/refinement pane** (POC 5/9),
  and a **curate re-eval** (POC 18) — a spec can be described, routed, checked/refined, and curated
  on the same canvas.
- **Confirmed negative, now measured, with a proven fix:** LLM-authored spec **quality** is weak
  at the source (doc 02 caveat #2) — the `DraftQuality` classifier now reports a draft's degenerate
  goal shape (POC 2 raw, POC 3 before/after the builder's normalization, e.g. `NO_OP_GOAL →
  HEALTHY`) — **and** eval-guided refinement demonstrably repairs the action quality (POC 9: 0% →
  100%).

## What each extension POC adds

| POC | Proves | Caveat |
| --- | --- | --- |
| [[spec-composition]] (6) | GOAP chains `extractTopic → writeExplainer` across two specifications through a shared `TopicBrief` | two-spec chain; no orchestration code |
| [[runtime-adapter]] (7) | a `shell` tool group ran a real command (`uname -s` → `Linux`) | `ToolGroupMetadata` needed a reflection workaround; the `remote`/MCP half is POC 13 |
| [[retrieval-shadowing]] (8) | lexical (TF-IDF/cosine) retriever, P@1 100% over 14 same-typed specs | small scale; the 200+ scale is covered by POC 12 |
| [[eval-guided-refinement]] (9) | the SkillAxe loop lifts a weak spec 0% → 100% | a repair loop, not a compiler fix; the raw draft is still weak |
| [[trust-tiers]] (10) | per-tier allowlist refused `shell` under T1; a guardrail blocked an injection | the guardrail is a normalized multi-pattern matcher, not a semantic detector |
| [[progressive-disclosure]] (11) | plan context constant while a reference grows 3 KB → 313 KB (×100) | a measurement POC, not a runtime feature |
| POC 12 (semantic retrieval at scale) | P@1 100% at 191 distinct specs; near-duplicate shadowing collapses P@1 for **both** lexical and dense retrievers (281 specs) | a measurement POC; the fix is library curation / a higher-level router, not just a better embedding |
| [[runtime-adapter]] (13) | an exported goal is auto-published as an MCP tool over Streamable HTTP and invoked by a separate client over the network | the goal method needs both `@Action` + `@AchievesGoal`; the call must supply all `UserInput` fields (`content` + `timestamp`) |
| [[spec-composer]] (14) | specs chain on a type-checked canvas; the exported composite specification re-validates and runs end-to-end via GOAP | the headless graph model POC 15's UI sits on |
| [[spec-composer]] (15) | a browser drag-and-drop canvas loads the palette, snaps only type-compatible connections, live-validates the chain, and exports the composite over REST — plus a curation-aware **retrieval pane** (POC 18: retired dropped, degraded de-ranked), an **author pane** (POC 2), an **eval/refinement pane** (POC 9), and a **curate re-eval** (POC 18) | the "builder UI" doc 01 names as the missing piece; the author / eval / curate panes are endpoint-gated |
| [[runtime-adapter]] (16) | a GOAP plan plans over, and executes over HTTP, an action running in a separate sidecar process — exactly like a local action | fully deterministic / LLM-free (endpoint only for platform boot); the third of doc 03 §2.3's runtime bridges |
| POC 17 (GLiNER2 spec classification) | a real zero-shot transformer (GLiNER2 over ONNX) scores the query by *meaning* and **breaks the shadowing tie** lexical/dense cannot (strict 100% / matching 83% vs 33%/17% and 0%) | **local-model-gated** (one-time ONNX bundle download; offline tests mock the classifier) |
| POC 18 (spec lifecycle / drift) | a spec's contract is its eval pass-rate; a SpecOps-style proactive re-eval compares content hash + pass-rate against the baseline and moves it through `incubating → active → degraded → retired` (live: 100% → 0% → retired) | content-hash / drift / state-machine half is pure + offline; the live re-eval is endpoint-gated; **applied in the POC 15 canvas** |
| POC 19 (small-LLM spec selection) | a 0.6B model fine-tuned for single-label decisions, served in a Docker container whose lifecycle Spring Boot Dev Services manages, **beats text similarity** (67%/50%) but trails the GLiNER2 transformer (100%/83%) | **docker-gated** (one-time GGUF download; offline tests stub the endpoint) |
| POC 20 (real semantic `EmbeddingService`) | a genuine ONNX sentence-encoder (`all-MiniLM-L6-v2`) behind the `SpecScorer` seam retrieves cleanly at the distinct scale (100% at 191) and beats the lexical/dense stand-ins under shadowing (33%) | **local-model-gated** (one-time ONNX download); does not fully cure the near-duplicate collapse — curation (POC 18) is the real fix |
| [[spec-security-scanning]] (21) | a static scanner vets a specification's declared prompts + tool groups for injection / exfiltration / over-privilege; verdicts `SAFE`/`REVIEW`/`BLOCK` and maps each specification to the minimum POC 10 trust tier | a normalized pattern matcher over declared content, not a semantic detector; does not audit bundled `scripts/` files |
| POC 22 (unified builder UI) | the POC 15 builder UI re-built as a Vue 3 + Quasar SPA over the same REST surface — one app hosting the run, author, compose, retrieve, scale, trust, security, lifecycle, and remote panes | a frontend consolidation; the panes' backend behaviour is the POC 15/18/20 REST controllers it calls |
| [[shadowing-remedies]] (23) | a **remote** `nomic-embed-text-v2` `EmbeddingService` (OpenAI-compatible endpoint) behind the `SpecScorer` seam: 100% P@1 to 191 distinct and to **1000** generated specs, with steady-state per-query retrieval 0.48 → 1.27 ms (cosine over cached vectors, **zero per-query model calls**) | **endpoint-gated** (offline tests use a stub transport / local `HttpServer`); under shadowing it ties lexical (17%) — the specific embedding model matters, and curation (POC 18) remains the real fix |
| [[generation-approaches]] (24) | two ways to generate a multi-agent flow, measured on 3 blueprints: **single-shot 3/3 valid flat** vs the Embabel NL compiler's degenerate 1–5-step disconnected output; multi-agent single-shot reaches Aurora 8 agents / 7 shared types while the compiler is disconnected on **every** run | the compiler compiles each agent against only its own `StepSpecContext`, so cross-agent hand-off types never line up; single-shot can introduce cycles where parallel branches merge; **endpoint-gated**, and one README's "3/3 multi" claim has no committed artifact |
| [[skill-generation]] (25) | a blueprint decomposes into a coherent **Agent Skill** set (Aurora 9, Sentinel 8, TradingAgents 16 roles), each a valid `SKILL.md` with its own eval suite; mean **+16.4%** with-skill lift over 27 measured skills, positive on 19, peaking at +75% on non-obvious domain rules — every one of them a prompt-substitution lift, so a number taken with `embabel-smith.builder.skill-scripts.enabled` on is not comparable with these | the portable unit here is a *description*, not an executable spec; decomposition is non-deterministic and the evals are model-drafted, so lifts are not comparable across runs until pinned; 6 of 33 skills were unscoreable (grader fragility); LLM-as-judge grading |
| [[skill-scripts-graaljs]] (26) | Embabel's `SkillScriptExecutionEngine` SPI had no in-JVM JavaScript runner (default logs *"script execution is not yet supported"*, the shipped one spawns `node`) — one ~525-line GraalJS-on-a-plain-JDK engine makes a skill's `scripts/*.js` a callable agent tool, **14/14** ES2026 probes, script answering in 18 ms | interpreter-only is ~10× slower than Node on CPU-bound work (396 ms vs 38 ms); the 25 M-statement budget is a real ceiling; **hardened, not a security boundary** — untrusted scripts belong in the Docker/Podman engines |
| POC 27 (recursive self-improvement) | a mutable/fixed boundary a self-referential loop can live inside — a checked-in artifact later classes cite and a launcher enforces, refusing a paid run on the artifact's *contents*, with the three scorer prompts held outside the editable specifications by a boundary test; a frozen benchmark whose human-label arm caught the gate arm disagreeing with a human on **2 of 6** tasks; an inner loop that recurses for zero model calls; a spend ceiling declared from arithmetic before the first call; a distinctness guard that stops a candidate answering two different tasks with the same string; and an exclusion that drops a task the two arms disagree about from the deciding score, named by id so the smaller denominator stays visible | **verdict: not proven.** The inner loop's best variant was its own seed (every mutation scored worse; it converged by exhausting patience, so "recursive" decorates one round of hill-climbing), and the outer loop — the only half with measured headroom — never produced a single scored candidate. Its two named causes are now answered inside the tree rather than measured: the candidate is the builder's own shipped specification with exactly one step prompt mutated (`outerloop/PolicyImprover` targets `scopeCoreProcess`, the only step that interpolates `{{userInput.content}}`, and `BuilderPackCandidateTest` pins that nothing else differs), and four **headroom** tasks a general prior answers wrongly sit in `benchmark/tasks-headroom/` — deliberately *beside* the frozen six, because the frozen file count is an input to the spend ceiling (ten tasks declare 110 calls ≈ 6600 s against a 5400 s wall clock, so folding them in makes the launcher refuse with `OuterLoopRefused` before it spends). Unmeasured, not blocked. Nothing promoted into `modules/`. The normative form of these rules is not this row but the two rule sets promoted from the change
that closed it, now carried as prose by `docs/architecture/self-improvement-loop.md` — one on the candidate
(`builder-spec-improvement`: the builder's own spec with a step prompt rewritten, never a specification assembled for the purpose; deterministic gates stay outside the writable surface) and one on evaluation validity (`improvement-evaluation-validity`: headroom proven before a paid run, the disagreement-excluding human arm, the distinctness guard, the declared ceiling, and the **measured noise floor** this row omits). Those two capability names are lineage from the archived change — nothing under `docs/` keeps the identifiers, only the rules. |
| [[a2ui-surface]] (28) | **verdict: proven — and the live leg runs a real agent.** The unmodified official renderer (`@a2ui/lit` 0.17.0) presents specifications it has never seen, through fixed patterns alone: a deterministic emitter turns a `TraceRecord` plus the specification's presentation declaration into A2UI v1.0 wire messages with no model call and no per-spec interface code, and the follow-up it renders is a real run — a submitted topic executes the `topic-brief` spec through the product's `AgentSpecRunService` against a live endpoint, and that run's real trace renders back into the page | the live leg records durations, not token cost (`TraceRecord` captures no token-level spend); the declaration was hand-written at POC time beside each trace fixture — folding it into the format (the `a2ui.yml` file, the validator group, the writer) was group 2 of the change, gated on this verdict, and has since landed (all five flows now have emitter templates and goldens); three of the design's five patterns were proven sufficient, with `compare` and `timeline` neither proven nor dropped at the time |
| [[skill-scripts-graalpy]] (29) | GraalPy can back the second in-JVM skill-script engine — verdict **build the engine, JVM-only**: all three pre-registered gates green, and probe 4 scopes the follow-up as EMULATE (catalog scripts run unmodified). Measured on Zulu OpenJDK 25 + GraalPy 25.6.5.1, 6/6 tests green: a hardened bare builder `Context.newBuilder("python")` works (222 ms warm), median per-run cold cost 286 ms against the 5 000 ms watchdog budget, a cold-JVM first context medians 2 397 ms, a statement limit trips ~3.0 s flagged `isResourceExhausted` **and** `isCancelled`, and a watchdog `close(true)` at 800 ms ends a hung run at 803 ms with no GIL deadlock | JVM-only until upstream `oracle/graalpython` #720/#898 land; the `GraalPyResources` entry points fail (missing `org.graalvm.python.vfs/fileslist.txt`), so the engine builds on the bare builder; interpreter-only ≈4× slower than CPython per the GraalPy docs (unmeasured here); restricted `pip`; **hardened, not a security boundary** — untrusted scripts belong in the Docker/Podman engines; the native binary refuses `graalpy` |
| [[scada-control-room]] (30) | an observation-only control room assembles from what admin-server already serves — verdict **proven**, offline against the served contract and live against a real ten-runtime fleet (undegraded snapshot, 51 alarms including a derived `LOOP_DWELL`, all 72 runtime-goal pairs rendered): tiles, an alarm queue mixing served failures with four derived suspicions, the reachability strip and a Kiali-style topology, every stage degrading on its own | aggregation held outside the product by construction (GET-only, no reactor dependency); the derived suspicions are thresholds, not judgement; no approval or state-changing leg |
| [[hitl-form-step]] (31) | a form step over a declared dynamic output type parks a run, survives a restart through the platform's own checkpoint, and is resumed by a submission — verdict **binds**, eight tests green on GOAP alone, no `Class` anywhere in the leg; the serialization wall proves the `BlackboardEntrySerializer` seam required even for class-typed forms | the round-trip is proven at the data level, not over HTTP; no admin approval queue; the file store stands in for JDBC; the inbound surface leg is a wire-shape contract, not shipped code |
| [[output-guardrails]] (32) | specification-declared output guardrails sit at the platform's three output seams — verdict **settled**: eleven probes settled the open decisions (A–L) against the pinned 1.5.6 jars by interface inspection and decompile, and the shipped implementation (three run-level checkers, the two-scope union, the format's guardrail keys) settled what the probes could not; no live runtime experiment | only the `secrets` concern carries a built-in detection — the other five rails pass rather than guess, and the `model-based` (judge) rails are not enforced at all (the runtime logs the skip at each seam); the 23.7% inference-overhead figure is Constitutional Classifiers literature estimate, not a platform measurement; a resumed run fails closed when its guardrail specification cannot be resolved |
| [[skill-knowledge-alignment]] (33) | delivered output can be validated against the specification's own skill prescriptions at the same delivered-output site as the guardrail reply check — verdict **settled**: the two open points resolved against the real `agent-specs/skill-first-agent` specification (P1 the prescription source — snapshotted at ingest, because `skills/` is outside the specification content hash; P2 the CRITICAL/WARNING split against real prescription text — the live run's hard claims were evidence-backed, so the check stayed silent); seven detectors, four CRITICAL fail-before-delivery, three WARNING log-only | not action gating and no bounded re-run — a skipped planned script is a soft signal, a CRITICAL fails the run and the operator holds the remedy; alignment is not a declared `guardrails` concern (the vocabulary is closed; exposing it is a follow-up format change); thresholds are deliberately conservative — a miss is preferred to a false block |

## Still open

POCs 1–23 are built, and **every hypothesis gap doc 03 §2 lists is closed**: the runtime bridges
(POC 7/13/16), the visual editor (POC 15), spec lifecycle / drift (POC 18), the real semantic
`EmbeddingService` (POC 20), and install-time security scanning (POC 21). The 2026-11-04 re-run
confirms that suite **converged**: all 21 POCs green, every claim C1–C18 mapped, no new gap or
fixable caveat. The former follow-ups are now done:

- **Wiring the other POCs into the POC 15 canvas** — done: a curation-aware **retrieval pane** (the
  POC 8/12/20 `SpecScorer` seam), an **NL-authoring pane** (POC 2/3), an **eval/refinement pane**
  (POC 5/9), and a **curate re-eval** (POC 18). A spec can now be described, routed, checked/
  refined, and curated on the same surface.
- **Library curation as the shadowing remedy** — done (2026-11-03): the POC 15 retrieval pane applies
  POC 18's lifecycle state (retired specs dropped, degraded ones de-ranked), and the curate
  re-eval re-scores a spec and moves it through the lifecycle. The pure content-hash / drift /
  state-machine half is offline-testable; the measured score is endpoint-gated.

**The product phase consumed them.** With every hypothesis gap closed, POCs 1–23 became frozen
evidence and the `modules/` modules ([[product-phase]]) extracted the proven logic into a working
product: `spec-sources`, the runtime, the `embabel-smith build` builder, and the self-improving
`studio` — all four shipped and archived, with the studio now a full web product
([[embabel-smith-studio-web]]) including Postgres storage ([[embabel-smith-studio-storage]]).

**POCs 24–33 are the next wave, and they are open-ended by design.** They sit outside the C1–C18
claim set and probe what comes after the single-spec product: which generation mechanism actually
produces a usable multi-agent flow ([[generation-approaches]]), whether the portable unit can be an
Anthropic `SKILL.md` rather than a YAML spec ([[skill-generation]]), whether a skill can carry
executable JavaScript that runs inside the agent ([[skill-scripts-graaljs]]), whether the builder
can improve the process it builds with (POC 27's verdict: *not proven*), whether a generic A2UI
renderer can present arbitrary specifications through the unmodified official renderer (POC 28,
[[a2ui-surface]]), whether GraalPy can be the second script engine (POC 29's verdict: *build the
engine, JVM-only*, [[skill-scripts-graalpy]]), whether an observation-only control room assembles
from what admin-server already serves (POC 30's verdict: *proven*, [[scada-control-room]]), whether a HITL form step wires onto upstream primitives at all (POC 31's verdict: *binds*,
[[hitl-form-step]]), whether specification-declared output guardrails sit at the platform's three output
seams (POC 32's verdict: *settled*, [[output-guardrails]]), and whether delivered output can be
validated against a skill's prescriptions (POC 33's verdict: *settled*,
[[skill-knowledge-alignment]]). The
changes that carried POCs 24 and 25 (`builder-process-target`, `builder-skill-target`) were archived
and consolidated into `docs/`. `builder-owns-improvement-loop` joined them on 2026-11-22: it was
verified against the code, archived, and its two rules promoted into `docs/` as
`improvement-loop-location` (the engine lives in the builder, and no class of it may depend on the
studio) and `agent-spec-validation`. The rest of the wave has since followed it into the archive —
`poc27-improves-builder-agentspecs` on 2026-11-23, then `builder-executes-its-own-packs`,
`builder-agentic-tool-surface` and `builder-as-agent-harness` on 2026-11-24, and
`builder-skill-script-host` on 2026-11-25 — so no change grown out of this wave is still open, and no
change is open repo-wide. The archive folders themselves were folded into `docs/` and deleted on
2026-11-25 (`docs/evidence/backlog.md` §Re-creating a planning change a planning change), so these change names are lineage:
what they promoted survives as `docs/` prose, not as spec files. What that
leaves is the routes themselves, and on the endpoint this machine has they are **not measured** rather
than measured and found wanting. `embabel-smith build --flow` now offers `java` (the shipped default), `specification`,
`agentic` and `harness`; six specifications sit under `modules/builder/builder-common/src/main/resources/specs/` as
classpath resources, addressed by
`core/BuilderAgentSpecPaths`, three of
them wired to a flow. `docs/architecture/builder.md` records the agentic arm as `built 0 of 3` against the java
arm's 2-of-3 bar with no verdict line printed on any of its six attempts, and the harness arm as one
input run into the same silence. None of that says the route builds worse specs — only that its drafting
call never landed here — which is why `java` stays the default and why these remain directions under
evaluation rather than settled conclusions ([[product-phase]]).
