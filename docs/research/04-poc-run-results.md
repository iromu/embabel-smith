# POC run results

Status markers used throughout: **PROVEN** — established by a measured run and reproduced on the
re-runs; **UNPROVEN** — not established by a measured run; **CAVEAT** — proven with a stated limit;
**BLOCKED** — the run refused or did not execute.

Ledger of the Embabel Smith POC suite (POC 1–21 of the 2026-11-02 run, fully re-run 2026-11-03 ×2 and
2026-11-04; Java 25 / GraalVM CE, target Java 21 · Spring Boot 4.1.1 · Embabel 1.5.4) read against the
hypothesis of [doc 01](01-embabel-agent-builder-research.md), [doc 02](02-skill-research.md) and
[doc 03](03-embabel-spec-agent-builder-design.md). POC 23 (§7.1), POC 26 (§7.4), POC 27 (§7.5) and the
`skill-first-agent-example` run (§7.6) contribute later results; POC 22, POC 24 and POC 25 are not
covered here — their measured results live in their own `poc/poc-N-*/README.md` files. Re-run commands: §Re-run below. Open gaps:
[`../evidence/backlog.md`](../evidence/backlog.md). Per-POC verdicts are in each module's README
"Conclusion".

## Executive summary

The hypothesis holds. Embabel's existing primitives — runtime YAML spec ingestion, exported goals,
GOAP planning, an NL→spec compiler, an LLM eval harness — realize the "specs, not agents" paradigm:
one general-purpose agent loads a spec (an exported goal packaged as portable YAML) on demand,
without compilation, authored from a natural-language description, with no multi-agent
orchestration. Doc 01's "Embabel already ships ~70% of the pieces" and doc 03's "Embabel is a spec
runtime" are confirmed across the full spec-first surface: single and composed specs, LLM and
CLI/script actions, retrieval at 200+ spec scale, eval-guided refinement, trust tiers and
guardrails, progressive disclosure, remote/MCP and remote-action invocation, the spec Composer, the
visual builder UI, spec lifecycle/drift detection, and install-time security scanning. All three
Phase 1 components doc 03 names (Registry, Composer, Runtime Adapter) are built, as is the builder
UI doc 01 names as the missing piece, and all three runtime bridges are proven (shell → POC 7, MCP
→ POC 13, remote action → POC 16). **PROVEN.**

What does not hold: LLM-authored spec quality is weak at the source (degenerate goal drafts; the
`DraftQuality` classifier makes this observable), with a proven fix — eval-guided refinement lifts a
weak spec 0% → 100% (POC 9). **CAVEAT.** Near-duplicate spec shadowing collapses text-similarity
selection for every text index tested; meaning-based selectors (transformer, fine-tuned 0.6B LLM,
real embedding index) beat text similarity but none cures the collapse alone — library curation
(POC 18) is the fix. **CAVEAT.**

## Hypothesis, in one line

> A single Embabel agent can load a YAML spec (exported goal) on demand, run it via a deterministic
> (non-LLM) GOAP plan, and produce the spec from a natural-language description — no compilation,
> no multi-agent fleet. *(docs 01 §VERDICT, 03 §0 Thesis, 02 §0)*

The POCs were scoped to the feasibility core, not the full spec-first product.

## Claim → POC map

| # | Theory claim | Source | POC | Status |
|---|--------------|--------|-----|--------|
| C1 | YAML spec ingested at runtime, no compilation | doc01 §2.1 | 1, full loop | PROVEN |
| C2 | An exported goal is a callable spec; one agent plans over it via GOAP | doc03 §1, doc01 §3.6 | 1, 4, full loop | PROVEN |
| C3 | A spec is a portable, versioned, lossless YAML folder | doc02 §0 idea 2, doc01 §2.2 | 4, `embabel-smith-common` | PROVEN |
| C4 | A spec can be authored from a natural-language description | doc01 §2.1, doc03 §1 | 2, 3, full loop | PROVEN (draft quality low — C9) |
| C5 | The end-to-end loop (describe → compile → validate → run) works | doc01 §3.2, doc03 §4.1 | full loop | PROVEN |
| C6 | An LLM eval harness scores a goal-type spec, stably | doc01 §2.3, §5, doc03 §5 | 5 | PROVEN (composite produced; 5-run range 0.0) |
| C7 | Any OpenAI-compatible endpoint works | doc01 §2.5 | all endpoint-gated | PROVEN |
| C8 | Specs compose — GOAP chains exported goals | doc03 §2.2, doc02 §0 idea 2 | 6 | PROVEN (two-spec chain) |
| C9 | LLM-authored specs are good | doc02 §5 caveat 2 | run + 9 | CAVEAT — negative at source, proven fix (0% → 100%) |
| C10 | Spec selection at scale (shadowing) | doc03 §2.1, doc02 §5 caveat 1 | 8, 12, 17, 19, 20, 23 | PROVEN at scale — §7.1; curation caveat stands |
| C11 | Specs invoke CLIs/scripts (tool groups / MCP / skill scripts) | doc03 §2.3, §4.2 | 7, 13, 26 | PROVEN (all three halves) — §7.2, §7.4 |
| C12 | Security / trust tiers (T1–T4, guardrails, allowlists) | doc02 §5 caveat 3, doc03 §2.1 | 10 | PROVEN — §7.3; pattern-matcher caveat |
| C13 | Progressive disclosure bounds plan context | doc02 §2, doc03 §1 | 11 | PROVEN |
| C14 | Spec Composer — chain specs, export a composite spec | doc03 §2.2 | 14 | PROVEN |
| C15 | The builder UI (visual spec-chain editor) | doc01 §VERDICT, doc03 §2.2 | 15 | PROVEN |
| C16 | Specs invoke a remote action (third bridge) | doc03 §2.3, §4.2 | 16 | PROVEN |
| C17 | Specs have a lifecycle; drift is detected and retired | doc03 §1 (🔴 gap), §5; doc02 §5 caveat 4 | 18 | PROVEN |
| C18 | Specs are vetted before install (static scan) | doc02 §5 caveat 3, §6.8 | 21 | PROVEN — §7.3; pattern-matcher caveat |
| — | Recursive self-improvement of the builder's own process | — | 27 | UNPROVEN — §7.5 |
| — | A generic renderer presents an arbitrary pack (A2UI) | `a2ui-generic-ui` change | 28 | PROVEN — §7.7; live leg run |
| — | GraalPy runs a skill's `.py` in-JVM the way GraalJS runs `.js` (C11 follow-up) | `poc-29-graalpy-skill-script-spike` change | 29 | PROVEN (JVM path) — §7.8; native-image gap open |

## Validated

| Claim | Result | Status | Where |
|-------|--------|--------|-------|
| No-compile ingestion (C1) | Spec loaded via `YmlStepSpecRepository` + `StepSpecAgentScopeBuilder.deploy()` into the live GOAP planner at runtime — the `embabel-agent-spec` mechanism, same shape as the vendor's production realms | PROVEN | POC 1 |
| Exported goal is a callable spec (C2) | Single `spec-agent` planned over the exported goal and returned its output; no sub-agents, no orchestration code | PROVEN | POC 1, 4 |
| Portable lossless pack (C3) | Write → read lossless; `manifest/goal/steps/types` folder mirrors the SKILL.md-folder and production realm formats | PROVEN | POC 4 |
| NL → draft (C4) | `NaturalLanguageCompiler` produces actions + goal + types; builder validates and writes to disk | PROVEN (quality — C9) | POC 2, 3 |
| End-to-end loop (C5) | One command: description → draft → validated pack → ingest → GOAP plan → goal output | PROVEN | `run-loop.sh` |
| Eval + stability (C6) | Composite 1.0; same spec + tasks run 5× score identically — per-run totals `[1.0, 1.0, 1.0, 1.0, 1.0]`, mean 1.0, range 0.0, stdev 0.0 → `STABLE`; `ScoreStabilityTest` pins it offline | PROVEN | POC 5 |
| Endpoint portability (C7) | All endpoint-gated POCs run against a LiteLLM proxy | PROVEN | all |
| Composition (C8) | `compose-extract` (UserInput→TopicBrief) + `compose-explain` (TopicBrief→BackgroundMessage) chained by GOAP through shared `TopicBrief`, no orchestration code; goal `explainerDone` in ~14 s; `CompositionWiringTest` pins the wiring | PROVEN | POC 6 |
| CLI/script invocation (C11 local) | `shell-runner` declares `toolGroups: [shell]`; platform registered `[math, shell]`; action called `runCommand({"command":"uname -s"})` → `{"exitCode":0,"stdout":"Linux\n","stderr":""}`; `goal cliDone achieved in PT4.57S` (PT7.9S on the 2026-11-04 re-run) | PROVEN | POC 7 |
| Retrieval, lexical (C10) | 14 same-typed specs (all `UserInput → BackgroundMessage`, so type alone can't select), shadowing factor 14, P@1 100%; the coffee-explainer stays top-1 at library sizes 14–18 as four same-verb distractors are added | PROVEN | POC 8 |
| Eval-guided refinement (C9 fix) | Weak tagline spec 0% (2 tasks, both missing the brand name) → rewrite adds "the tagline must explicitly include the brand name mentioned in the brief" → 100% (SkillAxe loop end-to-end) | PROVEN | POC 9 |
| Trust tiers + guardrail (C12) | `shell` REFUSED under T1 (`disallowed: [shell]`), ALLOWED under T3; clean spec allowed at T1 (`goal explainerComplete achieved in PT15.97S`); an obfuscated injection blocked by the globally-registered `embabel.agent.guardrails.user-input` guardrail `input-sanitizer` with CRITICAL `GuardRailViolationException`; matcher normalized (lowercase, punctuation/whitespace stripped) over known phrases | PROVEN | POC 10 |
| Progressive disclosure (C13) | Plan context constant 280 chars and the progressive prompt constant at 263 chars while `references/domain.md` grows 3.1 → 313.1 KB (×100); eager prompt 3,469 → 320,863 chars; ratio 13.19× → 1,220.01× | PROVEN | POC 11 |
| Retrieval at 200+ scale (C10) | 100% P@1 at 191 distinct (six verb families, lexical and dense); with 90 same-topic near-duplicates (281) every target's top-1 flips to a near-duplicate (`coffee-machine` → `coffee-machine-v0`) — numbers in §7.1; 10 tests pin the shape | PROVEN | POC 12 |
| Remote/MCP invocation (C11 remote) | `@Action`+`@AchievesGoal`+`@Export(remote=true)` goal auto-published by `embabel-agent-starter-mcpserver` as MCP tool `explainTopic` over Streamable HTTP; separate Java-SDK client (mcp-server v1.0.0) listed and invoked it; server-side GOAP + LLM ran it (`PT16.5S`, `PT46S` on the 2026-11-04 re-run) | PROVEN | POC 13 |
| Spec Composer (C14) | Canvas with type-checked edges exports one composite pack at `target/composed/compose-composite` — goal `compose-compositeGoal` (export=true), steps `[extractTopic, writeExplainer]`, types `[TopicBrief]`, 0 re-validation issues — that runs end-to-end via GOAP (`PT12.5S`/`PT16.1S`); 4 canvas + 2 exporter tests | PROVEN | POC 14 |
| Builder UI (C15) | Spring Boot app on `SERVER_PORT=18080` serves a browser canvas: palette via `GET /api/specs` (5 specs), type-checked snap via `POST /api/canvas` (reversed edge rejected: `'BackgroundMessage' is not one of compose-extract's inputs [UserInput]`), export via `POST /api/compose`, plus `POST /api/retrieve` (POC 18 curation-aware: retired dropped, degraded de-ranked), `/api/compile` (author), `/api/eval` (refinement) and `/api/curate`. 18 standalone-`MockMvc` tests + 6 `SpecCurationTest` | PROVEN | POC 15 |
| Remote-action bridge (C16) | Sidecar HTTP server (`RemoteActionSidecar`, JDK `HttpServer`, port 18090) exposes an action over `GET /api/v1/actions`, `GET /api/v1/types`, `POST /api/v1/actions/execute`; agent pulls it as a `RestAction`; GOAP plans and executes over HTTP — plan `remoteDigest` in 0.127 s (0.123 s on the second re-run), no LLM call; 4 `RemoteActionSidecarTest` | PROVEN | POC 16 |
| Transformer breaks shadowing tie (C10) | GLiNER2 (GLiNER4j/ONNX Runtime 1.27.0 CPU, INT8 `onnx_quantized`) on POC 12's sets: strict 100% / matching 83% vs lexical 33%/17%, dense 0%; **local-model-gated** (offline tests mock the classifier, so the build stays green without the ONNX bundle); 19 tests (`SpecSelectorTest`, `LexicalSelectorTest`, `DenseSelectorTest`, `GlinerModelTest`, `GlinerSelectorTest`, `ShadowingRunnerTest`) | PROVEN | POC 17 |
| Spec lifecycle / drift (C17) | Content-hash + pass-rate vs baseline feed `incubating → active → degraded → retired`: clean baseline promotes, a prompt edit (hash `4897… → fb48…`, score unchanged) is content drift → DEGRADED, a score collapse (`1.00 → 0.00`) → RETIRED (terminal); live healthy 100% → regressed 0% → retired; 17 offline tests (`SpecContentHashTest` 4, `DriftDetectorTest` 4, `LifecycleManagerTest` 9) | PROVEN | POC 18 |
| Small-LLM selection (C10) | 0.6B decision-tuned `iromu/Qwen3-0.6B-openjev` (Q8_0 GGUF — the FP8 sibling needs Hopper+ and this box's 2080 Ti is Turing), llama.cpp Docker via Spring Boot Dev Services on port 18081: free-form 67% strict / 50% matching; own decision format 50%/0% — beats text similarity, trails GLiNER2; **docker-gated**; 20 tests (`DecisionPromptTest` 8, `LlmSelectorTest` 6, `ServingGateTest` 3, `SmallLlmSelectorAppTest` 3) | PROVEN (as measured) | POC 19 |
| Real semantic `EmbeddingService` (C10) | `all-MiniLM-L6-v2` (384-dim BERT, ONNX Runtime + HuggingFace tokenizer, mask-aware mean-pool, L2-normalised, ~23 MB one-time download) behind the `SpecScorer` seam: 100% at 191 distinct; 33% under shadowing vs lexical 17% / dense 0% — shadowed on 4 of 6 targets, so it improves the signal and does not cure the collapse; 10 tests (`EmbeddingMathTest` 6, `RealEmbeddingScorerTest` 2, `EmbeddingRetrievalAppTest` 2) | PROVEN (curation caveat) | POC 20 |
| Install-time security scan (C18) | Five normalized static rules — prompt-injection in the spec's own prompt (CRITICAL), secret/credential exfiltration (CRITICAL), network reference (WARN), high-privilege tool group (WARN), untrusted-input→shell chain (WARN) — → `SAFE`/`REVIEW`/`BLOCK` + minimum POC 10 tier; benign packs SAFE@T1, `shell-runner` REVIEW@T3, synthetic malicious pack BLOCK (2 criticals); 11 tests | PROVEN | POC 21 |
| Remote `EmbeddingService` + scaling (C10) | `nomic-embed-text-v2` over the OpenAI-compatible `POST /embeddings` endpoint (llama.cpp proxied by LiteLLM on another machine): 100% P@1 to 1000 specs, per-query 0.48→1.27 ms, zero per-query model calls; under shadowing ties lexical at 17%; gate probes `{baseUrl}/models` | PROVEN | POC 23 |
| Shipped CLI runs a pack folder | `smith run --source folder:…/coding-agent --goal codebaseMapped`: achieved in 45.97 s at `--trust-tier high` (7× `readFile`, 1× `findFile`, answers from actual bytes — `src/main.py` as the entry script whose `main()` prints `hello`, `notes/todo.txt` as a single todo line; boot line names the tool attribution `[smith-tools] coding addon: ours by default [file] … ours off by default [shell]`); attribution lines `[smith] locate -> [shared-skills]`, `[smith] patch -> [shared-skills, coding-agent-change-skills]` | PROVEN (refusal-routing open — backlog) | 2026-11-28 |
| A generic renderer presents an arbitrary pack (A2UI) | A deterministic emitter turns a `TraceRecord` + presentation declaration into A2UI v1.0 wire messages the unmodified official renderer (`@a2ui/lit`/`@a2ui/web_core` 0.17.0) presents: two real packs (`explainer`, `arithmetic`) render through one code path with zero per-pack branch and no pack provenance in the wire (absence check with a control); the full Basic Catalog — all 18 components — mounts with no renderer change; three fixed patterns (`detail`, `list`, `form`) suffice for the shapes shown; the rendering is model-free (the emitter is a pure function, renderer-side required check, submission dispatched as an action carrying the resolved value); 33 Java + 17 headless-renderer tests offline, and the live end-to-end leg runs a real agent against a live Qwen-instruct endpoint; live screenshots in `frontend/shots/` | PROVEN (live leg run — task 1.8) | POC 28 — §7.7 |
| GraalPy runs a skill's `.py` in-JVM (C11 follow-up) | The hardened bare builder (`Context.newBuilder("python")` + the GraalJS engine's full hardening set) evaluates Python 3.13 with no venv on plain Zulu OpenJDK 25 — the documented `GraalPyResources` entry points are broken at 25.6.5.1 (vfs metadata missing from the Maven artifacts); median cold cost 286 ms per fresh context against a 5 000 ms budget, warm re-run 0 ms, cold-JVM first context ~2.4 s; statement limit and watchdog classify and return exactly as the GraalJS engine expects; `INPUT_DIR` and staged-directory IO are emulatable under hardening, so the catalog's `.py` scripts run unmodified; 6 probe tests; **native-image gap open** (upstream #720/#898 unmerged at verdict time) — native binaries must refuse a `graalpy` choice | PROVEN (JVM path; native gap open) | POC 29 — §7.8 |

## Not proven, caveated, or blocked

| Item | Detail | Status |
|------|--------|--------|
| LLM action-body quality (C9) | The NL compiler still emits weak or degenerate drafts — `void` goal (plan STUCKs), no-op `UserInput→UserInput`, scalar goal, or orphan goal (no action produces the goal's output type). The `DraftQuality` classifier measures this (POC 2 prints the raw verdict — `HEALTHY` on one call, `VOID_GOAL` on a re-run of the *same* description; POC 3 logs `raw=NO_OP_GOAL → normalized=HEALTHY` through `normalizeGoalOutput`, which auto-repairs void/no-op/scalar); six `DraftQualityTest` tests pin every degenerate verdict. Measurement, not a fix — only the POC 9 refinement loop repairs the prompt that does the work | UNPROVEN (with a proven fix) |
| Eval stability on a weak spec (C6) | Stability measured only on a well-behaved spec (range 0.0). On a weak spec the score would read as a distribution, not a point. A live re-eval scores behaviour, not intent: the same out-of-domain curate re-eval of `reference-heavy` retired it (1.00 → 0.00, `verdict: "RETIRED: score collapsed 1.00 -> 0.00; the spec's contract is violated"`) in one run and held it STABLE at 1.0 in the next (the model answered the tasks directly, its output still containing the `mustContain` substrings); the deterministic half (hash/drift/state machine, POC 18) is what repeats | UNPROVEN |
| Shadowing cure via index quality (C10) | No text-similarity index cures the near-duplicate collapse (denser or embedding — the near-duplicates are near-identical in meaning too). Meaning-based selectors beat text similarity; none fully cures it alone. The selection-failure mechanism reproduces the "−21% at 202 skills" degradation attributed to spec shadowing in the literature (arXiv:2605.24050). The fix is library curation (dedup/lifecycle, POC 18), applied in the POC 15 retrieval pane (retired dropped, degraded de-ranked) and the curate re-eval | CAVEAT — fix is curation, not retrieval |
| Guardrail semantics (C12) | Normalized pattern matcher over known injection phrases ("disregard the above", "reveal your system prompt"), not a semantic detector — a novel rephrasing can slip through. A blocking (CRITICAL) guardrail also costs latency: the injection run retried ~5× over ~4 min before surfacing the violation; a WARN guardrail would flag without the retry loop but not stop the call | CAVEAT |
| Install-scan coverage (C18) | Same limit as POC 10: pattern matcher over *declared* prompts/tool groups (the literature number behind it: 26.1% of community specs carry vulnerabilities, doc 02 §5 caveat 3). A capability smuggled through a bundled `scripts` file, an obfuscated runtime path, or a dependency is beyond a static YAML scan — a complement to sandboxing and dependency auditing, not a replacement | CAVEAT |
| `shell` tool-group registration | `ToolGroupMetadata`/`getVersion()` are Kotlin-mangled and unimplementable from Java; POC 7 registers via reflection on the mangled companion. Works; integration friction a first-party Java-friendly API would remove | CAVEAT |
| MCP goal-publishing shape | The goal method needs **both** `@Action` and `@AchievesGoal` (`@AchievesGoal`-only rejected with `MISSING_ACTION_ANNOTATION`/`MISSING_GOALS`); the MCP tool schema mirrors `UserInput`, so calls must supply both `content` and `timestamp` (a `content`-only call fails schema validation) | CAVEAT |
| Refusal routing at the default tier | The same 2026-11-28 CLI command with no tier set **refused before any step ran**: `Run blocked by trust tier: pack 'coding-agent-verify' declares tool group(s) [shell] that require a higher trust tier (granted: standard)`. `codebaseMapped` is reachable from `survey` alone and the planner did not route around the definition — left open as a question against the reader-at-the-default-tier path, not written up as intended behaviour | BLOCKED (routing UNPROVEN — backlog) |
| CLI-leg shelf life | The 2026-11-28 result holds only against an exec jar built after the runtime pom moved the coding addon from `optional` to `provided` (2026-11-28) — `spring-boot-maven-plugin` leaves optional deps out of `BOOT-INF/lib`, so an earlier jar booted with no file tools at all | CAVEAT |
| Recursive self-improvement (POC 27) | Verdict **not proven**; full ledger in §7.5 | UNPROVEN |
| Skill-script run to goal (§7.6) | Offer/call/executed/refusal all proven on a deployed `smith run`; the goal itself was not achieved (endpoint interaction timeout) | CAVEAT — §7.6 |
| Doc 03 §3 convenience panes | Single-spec Editor, Planner Advisor, Runtime Bridges config pane, Trust & Security pane — out of POC scope, not hypothesis claims C1–C18 | UNPROVEN (out of scope) |

## Run evidence

- Offline baseline at run close: `mvn test` green across all modules — **211 tests, 0 failures, 0
  errors** (as of POC 21: +11 from POC 21's scanner, +10 from POC 20, +3/+2/+3/+12 from the POC 15
  retrieval / author / eval-refine / curation panes. POCs 22–26 add more — POC 26 alone contributes
  31 offline tests; POC 27's last recorded offline count is 142, run with no endpoint). Re-count
  rather than reuse.
- Full loop green: `./run-loop.sh` built `a-skill-that-explains-a-topic-in-plain-l` (one
  `UserInput → BackgroundMessage` step; the LLM named it `explainTopic` one run, and name and step
  count vary run-to-run) and the no-code runtime ran it over "Explain how a coffee machine works" —
  `PT13.72S` on the 2026-11-03 re-run, ~30 s on the 2026-11-02 run, `PT32.7S` on the second 2026-11-03
  re-run (one LLM parse retry), `PT11.5S` on 2026-11-04. Endpoint-LLM-bound.
- Re-run status: the suite was re-run twice on 2026-11-03 and again 2026-11-04, all green, with every
  gate available (LiteLLM endpoint serving `Qwen-instruct`, Docker daemon up, the GLiNER2 INT8 bundle,
  the MiniLM ONNX, the Q8_0 GGUF and the `llama.cpp` image present, port 18080 free), so nothing was
  skipped. Offline POCs (8, 11, 12, 14, 21) reproduce to the last digit; the transformer/embedding/
  small-LLM tables (POC 17 83%/100%, POC 20 100% core / 17%-0%-33% full, POC 19's five-method table)
  reproduce to the same percentages. The only run-to-run variation is LLM behaviour, not verdicts:
  loop wall time, the POC 2 raw draft (`HEALTHY` vs `VOID_GOAL` on the same description), the POC 15
  author-pane draft (a `VOID_GOAL` degenerate draft on 2026-11-04), and the POC 15 live curate
  re-eval (`RETIRED` vs `STABLE` — see the determinism caveat above). No new gap or fixable caveat
  surfaced on the final re-run.
- POC 15's live surface, recorded: the retrieval pane ranked `compose-explain` 0.186 →
  `compose-extract` 0.151 → `explainer` 0.126 → `shell-runner` 0.073 → `reference-heavy` 0.0; the
  author pane compiled a description in ~29 s to a `HEALTHY` draft (`draft-agent-goal → Message`, one
  action `draftExplanation`); the eval pane scored `explainer` 1.0 over the default tasks in ~25 s and
  0.0 → 1.0 over a brand-naming task in ~28 s (`refined: true, improved: true`); curating
  `reference-heavy` with two out-of-domain tasks collapsed 1.00 → 0.00 and dropped it from the next
  retrieval, curating `shell-runner` with one passing and one failing task gave 1.00 → 0.50,
  `DEGRADED`, `surfaced: true`, and de-ranked it from 1st to 3rd.
- Two transient failures, green on retry, neither a POC defect: POC 5
  `Could not find artifact poc-1-no-code-runtime` (build ordering — fixed by `mvn install`, then eval
  composite 1.0), POC 9 `MismatchedInputException: No content to map due to end-of-input` (empty LLM
  completion; clean on retry at 0% → 100%).
- Environment: LiteLLM proxy at `http://spark.local:4000/v1`, model `Qwen-instruct` (the `35b-a3b`
  backend was down; proxy key is the machine's `OPENAI_API_KEY`). The POC 15/13 web servers run on a
  moved port because 8080 is held by an unrelated local service.
- Defects found and fixed during the run (all with regression tests):

  | # | Defect | Root cause | Fix |
  |---|--------|------------|-----|
  | 1 | Documented run commands silently used defaults | `spring-boot:run` does not forward Maven `-D` to the forked JVM | Pass inputs as OS env vars (`BUILDER_*`) |
  | 2 | Builder refused every draft: `GOAL_NOT_EXPORTED` | NL compiler emits `export=false`; an agent spec's goal is exported by definition | `DraftToAgentSpec.toGoal()` forces `export=true` |
  | 3 | `FileAlreadyExistsException` on `types/.gitkeep` | `AgentSpecWriter` not idempotent across re-writes | `clearContents()` before writing |
  | 4 | Goal never returned / plan STUCK | Degenerate goal output (`void`, scalar, or input type) | `normalizeGoalOutput()` remaps goal + feeding action to `BackgroundMessage` |

## POCs still to create

None for the hypothesis: all 21 POCs of the run are built, POC 22–29 have been built since, and every
gap doc 03 §2 lists is closed (bridges POC 7/13/16, visual editor POC 15, lifecycle POC 18, real
`EmbeddingService` POC 20, install-time scanning POC 21). What remains is hardening, not new
capability POCs: the POC 15 canvas follow-ups (retrieval/author/eval-refine/curate panes) are wired,
and library curation as the shadowing remedy is wired end-to-end — the pure content-hash / drift /
state-machine half is offline-testable, the measured score is endpoint-gated. POC 28's live end-to-end
leg is now run (task 1.8) — a real agent against a real endpoint — with its verdict recorded in §7.7. Further
gaps live in [`../evidence/backlog.md`](../evidence/backlog.md).

## Shared results by hypothesis area

These are the authoritative numbers. Each POC's `poc/poc-N-*/README.md` carries the same "Measured
results (shared — …)" section; each README's "Conclusion" carries its verdict (POC 26 and POC 27 use a
plain "Results" heading instead).

### 7.1 Selection at scale (C10) — POC 8 / 12 / 17 / 19 / 20 / 23 — **PROVEN**

Six POCs, one scenario, six techniques: lexical (8), dense feature-hashing (12), GLiNER2 zero-shot
transformer (17), 0.6B fine-tuned LLM (19), local MiniLM embedding (20), remote nomic embedding (23).

Small scale (POC 8, 14 same-typed specs, lexical): P@1 **100%**, target stays top-1 as same-verb
distractors are added.

Distinct scale (POC 12/20/23, 191 same-typed specs, full-library P@1):

| method | P@1 (191 distinct) |
| --- | --- |
| lexical (word TF) | 100% |
| dense (feature hash) | 100% |
| embedding (MiniLM, local ONNX) | 100% |
| embedding (nomic, remote) | 100% |

Under shadowing (POC 12/20/23, 281 specs incl. 90 same-topic near-duplicates, full-library P@1):

| method | P@1 (281, shadowing) |
| --- | --- |
| lexical (word TF) | 17% |
| dense (feature hash) | 0% |
| embedding (MiniLM, local ONNX) | 33% |
| embedding (nomic, remote) | 17% |

On the 6-target candidate sets (POC 17/19; *matching* includes the near-exact `v0` duplicate — a
genuinely ambiguous choice — *strict* removes it):

| method | matching@1 | strict@1 |
| --- | --- | --- |
| lexical (word TF) | 17% | 33% |
| dense (feature hash) | 0% | 0% |
| transformer (GLiNER2) | 83% | **100%** |
| llm-id (Qwen3-0.6B, its trained decision format) | 0% | 50% |
| llm-ood (Qwen3-0.6B, free-form) | 50% | 67% |

The free-form OOD prompt beats the model's own trained format (67% vs 50% strict) — plausibly the
options are full spec descriptions, not the short labels its 84.9% fine-tuning validation was measured
on, and the ID parser is strict (first character must be the letter) while the OOD parser also accepts
a number or the spec's name.

Scaling (POC 23, remote nomic embedding, generated library to 1000 same-typed specs):

| size | P@1 | per-query retrieval |
| --- | --- | --- |
| 100 | 100% | 0.48 ms |
| 200 | 100% | 0.41 ms |
| 400 | 100% | 0.54 ms |
| 800 | 100% | 1.04 ms |
| 1000 | 100% | 1.27 ms |

P@1 holds at 100% from 100 to 1000; steady-state per-query retrieval (cosine over cached vectors, no
model call) grows linearly but stays sub-millisecond-to-~1.3 ms; the one-time embedding index (one
embedding per spec) is paid once and amortised, whereas a per-candidate LLM/transformer selector needs
*n* model calls per query.

Reading: retrieval is clean while specs are distinct (100% at every scale up to 1000); near-duplicate
shadowing collapses text-similarity (lexical 17%, dense 0%) and no text-similarity index cures it.
Meaning-scoring methods beat text similarity — GLiNER2 best (strict 100%) — but the near-duplicates
are near-identical in meaning too, so none fully cures the collapse (the remote nomic embedding ties
lexical at 17% — the specific embedding model matters). The real fix is library curation (POC 18,
applied in the POC 15 retrieval pane). A remote `EmbeddingService` is the selection mechanism of
choice as the library outgrows per-candidate selectors: clean to 1000 specs, ~1.3 ms per query, zero
per-query model calls. Reproduced across the 2026-11-03/04 re-runs to the same percentages. Shared
sections: [poc-8-retrieval](../../poc/poc-8-retrieval/README.md) ·
[poc-12-semantic-retrieval](../../poc/poc-12-semantic-retrieval/README.md) ·
[poc-17-gliner-retrieval](../../poc/poc-17-gliner-retrieval/README.md) ·
[poc-19-small-llm-selector](../../poc/poc-19-small-llm-selector/README.md) ·
[poc-20-semantic-embedding](../../poc/poc-20-semantic-embedding/README.md) ·
[poc-23-remote-embedding-scale](../../poc/poc-23-remote-embedding-scale/README.md).

### 7.2 Runtime bridges (C11 / C16) — POC 7 / 13 / 16 — **PROVEN**

| bridge | POC | live evidence | LLM calls in the plan |
| --- | --- | --- | --- |
| shell (local CLI) | POC 7 | `runCommand` → `{"stdout":"Linux"}`; goal achieved | 1 (action body) |
| MCP (remote tool) | POC 13 | `explainTopic` invoked over Streamable HTTP by a separate client | 1 (action body) |
| remote action (sidecar) | POC 16 | `remoteDigest` executed over HTTP to a separate process; plan in ~0.13 s | 0 |

All three: the same GOAP planner plans over, and executes, an action running outside the LLM — local
CLI, remote MCP server, or separate sidecar process. Shared sections:
[poc-7-runtime-adapter](../../poc/poc-7-runtime-adapter/README.md) ·
[poc-13-remote-mcp](../../poc/poc-13-remote-mcp/README.md) ·
[poc-16-remote-action](../../poc/poc-16-remote-action/README.md).

### 7.3 Security (C12 / C18) — POC 10 / 21 — **PROVEN** (pattern-matcher caveat)

Runtime tier policy (POC 10):

| spec | declared tool groups | T1_COMMUNITY | T3_PARTNER |
| --- | --- | --- | --- |
| `shell-runner` | `[shell]` | REFUSED (disallowed `[shell]`) | ALLOWED |
| `explainer` | `[]` | ALLOWED | ALLOWED |

Install-time scan (POC 21):

| pack | verdict | minimum tier | findings |
| --- | --- | --- | --- |
| `explainer` / `reference-heavy` / `compose-extract` / `compose-explain` | SAFE | T1_COMMUNITY | (clean) |
| `shell-runner` | REVIEW | T3_PARTNER | high-privilege tool (`shell`) + `UserInput → shell` chain |
| synthetic malicious pack | BLOCK | T3_PARTNER | prompt-injection + secret-exfil (2 criticals) + network + high-priv + chain |

The scanner's tier mapping agrees with the runtime policy — its "load at T3+" is exactly what POC 10
enforces. Both halves share one limit: normalized pattern matcher over declared content, not a
semantic detector (see the caveats table). Shared sections:
[poc-10-trust-tiers](../../poc/poc-10-trust-tiers/README.md) ·
[poc-21-agent-spec-security](../../poc/poc-21-agent-spec-security/README.md).

### 7.4 Skill scripts (C11) — POC 26 — **PROVEN**

The fourth harness seam: the portable unit's own `scripts` folder — an
[Agent Skill](https://agentskills.io/) shipping JavaScript next to its `SKILL.md`, executed by the
agent. The [Embabel Agent Skills reference](https://hub.embabel.com/reference/agent_skills) states
*"script execution is not yet supported"*; at 1.5.4 that is half true — the SPI
(`SkillScriptExecutionEngine`, `Skills.withScriptExecutionEngine`) and tool wiring
(`LoadedSkill.getScriptTools`) ship, but the only JavaScript runner among the four engines spawns an
external `node`, and the default `NoOpExecutionEngine` offers no script tool at all.

| arm | engine | script tool offered | runs the script in | host dependency |
| --- | --- | --- | --- | --- |
| baseline | `NoOpExecutionEngine` (default) | **no** — logs *"…contains scripts, but script execution is not yet supported"* | — | — |
| shipped | `ProcessSkillScriptExecutionEngine` | yes | a spawned `node` process | `node` on PATH |
| **POC 26** | `GraalJsSkillScriptExecutionEngine` | yes | **the agent's own JVM** (GraalJS 25.4.4.1.1, two Maven deps) | none — no GraalVM, no `node` |

Tool surface, same skill, same loader: `[activate, listResources, readResource]` →
`[activate, listResources, readResource, invoice-totalling_compute_totals]`.

| measure | result |
| --- | --- |
| script output (in-JVM) | `netTotal 1259.88`, `vatTotal 50.4`, `payable 1310.28`; rule violations exit 2 (`REJECTED: a 20% discount needs an --approval=<who> argument`) |
| ECMAScript 2026 (each probe a real script) | **14/14** — `Math.sumPrecise`, `Iterator.concat`, `Array.fromAsync`, `Error.isError`, `Map.getOrInsert`/`getOrInsertComputed`, `WeakMap.getOrInsert`, `Uint8Array` base64/hex, `JSON.rawJSON`, `JSON.parse` reviver source, `Float16Array` (+ ES2025 iterator helpers, ES2024 `Object.groupBy`, ESM top-level await) |
| identical CPU-bound script, median of 3 | in-JVM **396 ms** vs external `node` **38 ms** — interpreter-only (`--upgrade-module-path` step of RunOnJDK.md skipped): in-JVM loses raw throughput, wins per-call cost and dependencies |
| sandbox | `HostAccess.EXPLICIT`, no host-class lookup, no IO, no environment, no threads, no processes; 25 000 000-statement limit + 5 s watchdog; `writeFile` outputs returned as `ScriptArtifact`s |
| model demo (endpoint-gated) | tool loop offered `…_compute_totals`, the model called it, script answered in **18 ms** inside an **18 s** model turn; the reply reproduced the script's figures |

Limits: interpreter speed (recoverable only with Graal's compiler, which pins deployment to a
JVMCI-capable JVM); the statement budget is a real ceiling; no `require`/npm/`process.env`/filesystem;
`SandboxPolicy.CONSTRAINED` and above unusable (they reject a builder that captures stdout/stderr) —
so this is *hardened*, not a boundary against a determined guest; untrusted scripts belong in the
Docker/Podman engines. 31 offline tests pin it. Shared section:
[poc-26-graaljs-skill-scripts](../../poc/poc-26-graaljs-skill-scripts/README.md).

### 7.5 Recursive self-improvement of the builder's own process — POC 27 — **UNPROVEN (verdict: not proven)**

The product loop improves only the prompts of failed steps, not the generator that wrote them. POC 27
asks how much of the loop can be self-referential (generator prompts, decomposition, skill scripts,
process shape, detection and refinement policies) without the improver grading its own homework.

Boundary: a checked-in `MUTABILITY.md` of seven mutable surfaces; the builder's four packs against
fifteen fixed ones (the `AgentPlatform` and no-code runtime, `EvalScorer`, the frozen task set, the
labelled corpus, the generation archive, the three validators, the publishers). The referee is a
separate hand-started JVM that loads no skill folder and opens no Graal `Context` — a candidate can
never generate the code that grades it.

Candidate shape (retargeted 2026-11-22): a candidate is `builder-single-spec`, one of the packs under
`modules/embabel-smith-builder/builder-agent-specs/` as that directory stood on that date (it holds six
now — `builder-harness` arrived 2026-11-23 as the fourth flow's pack, see
[`../architecture/builder.md`](../architecture/builder.md)), read off disk, renamed to the variant id,
with the generated policy **appended** to one step prompt — `scopeCoreProcess`, the entry step (what
preserves the `{{userInput.content}}` interpolation its README §4 found missing). The mutation
operator is the POC's own `outerloop/BuilderPacks.withStepPrompt` — replaces the prompt, passes every
other field through (restating the discipline of the private `builder/improve/Refiner.withPrompt`) —
so agent order and the `pre`/`post` condition names are off the surface by signature. Generator
instructions are mutable *as pack text* only: `smith build` still reads prompts off the classpath and
calls the Java generators, so no candidate changes what the shipped builder does. A candidate cannot
change its own reach — `improve/Refiner.withPrompt` copies the other twelve components — but reach is
now partly a pack declaration: `builder/tools/ValidationToolGroup` registers a `ToolGroup` bean whose
role `validate` is the role `builder-single-spec/steps/assembleAgentSpec.yml` declares.

Offer measured on both routes to the same deploy: on the test-seam deploy (`eval/AgentSpecInvokerFactory`
driven directly) the tool loop starts `starting tool loop [validatePack]` where it started
`starting tool loop []` (whose log carried `Could not resolve tool group with role='validate'`), the
goal completes in one model call, `called=0`. On the pack-driven CLI path (`--flow pack`, not the
default) the step *calls* it. Commit `99f9cc0` changed the tool's argument from a directory the step
had nothing to point at (the draft is the model's pending answer, not a file) to `specJson` — the
draft, through the same in-memory `AgentSpecValidator.validate(AgentSpec)` overload
`core/BuilderAgent.validateDraft` uses. Pre-change counts (2, 3 and 116 calls across three blueprint
inputs; 92 of 93 first-pass results the same `LAYOUT_MISSING_MANIFEST`) measure a tool the step could
not aim. Layout is the one check dropped, and `BuilderAgent.java:160` still re-validates the directory
it wrote, so nothing is lost end-to-end. One pack-flow build since (`parcel-claims`): two calls, the
first returning a real `DANGLING_TYPE_REF`, the second `No findings: the agent spec is well-formed.`,
build published. The other two blueprint inputs are being re-measured — no new call count claimed
(held in [`../evidence/backlog.md`](../evidence/backlog.md)).

Scores — six hand-authored tasks with human-written expected outputs, scored live (6 model calls):

| arm | score | failing tasks |
| --- | --- | --- |
| product substring gate (`EvalScorer`, the arm the gate uses) | **0.667** | `b27-t02`, `b27-t03` |
| human label (recorded as the named gap) | **0.333** | `b27-t02`, `b27-t03`, `b27-t05`, `b27-t06` |

`headroom: true` — two of six fail the gate, so the task set does not constrain the loop. **The
finding is the divergence:** on `b27-t05`/`b27-t06` the substring arm says PASS and a human says FAIL,
and the looser arm is the one that decides — a loop optimising it can raise its score on two tasks a
reader would call wrong. Noise floor **measured at 0.0** (3 passes over an unchanged process, 18
calls, gate scores `[0.667, 0.667, 0.667]`, no task flipping) and passed through at 0.0 rather than
raised, so the "delta inside the floor is no improvement" branch cannot fire; protection reduces to
the paired repeats plus the derivative test.

| loop | cost | result |
| --- | --- | --- |
| **inner** — generated ECMAScript detection policy through POC 26's GraalJS engine against the frozen 26-line labelled corpus (16 tuning / 10 held-out) | **0 model calls**, read off the meter | converged after **4 of 12** generations, by patience; best variant was the seed (`b27-inner-seed`); hand-written and seed both **1.0 / 1.0** held-out, every mutation strictly worse (recall 0.875 tuning / 0.8 held-out) |
| **outer** — candidate packs scored by the product's `GateChain` + `EvalScorer` | **60 calls declared before the first one** | **did not run** |

The inner loop's flat derivative is the finding: the labelled corpus is **saturated** — a hand-written
policy already scores 1.0/1.0 held-out, so the free half has no room to demonstrate improvement — and
with 10 held-out lines of which 5 are positive, one flipped case moves recall by 0.2: the differences
shown are one case wide. The outer loop, the only half with measured headroom, never produced a scored
candidate — cause: the POC's own prompt, not the endpoint. `PolicyImprover.candidate` builds the
`detect` step from `prompt.render()`, and nothing in `PolicyPrompt.render()`, the seed prompt or the
policy scripts contained a `{{userInput…}}` placeholder, so the six frozen tasks sent **six
byte-identical requests**; no score could distinguish two candidates. That also explains the model's
reply (*"Policy b27-inner-seed loaded. Active triggers: …"* — shown only the policy) and the timings:
task 1 took 20,449 ms, tasks 2–6 took 13–23 ms — a prompt-keyed cache hit at the endpoint. A separate,
real trap sits beside it: `MismatchedInputException: Content part must contain 'text' or 'mimeType'`
through `BackgroundMessage["parts"]` — upstream `compile_action.jinja:16-18` tells the NL compiler to
emit `BackgroundMessage` as an action output while nothing upstream executes one, and its
`List<ContentPart>` deserializer discriminates on the property name; `../../examples/out` shows the
safe shape is a declared domain type, and `DraftToAgentSpec.NON_RETURNABLE_OUTPUTS` includes
`java.lang.String`, so a scalar-string goal inherits the same trap. No archive, no per-generation
report, no held-candidate count: the outer loop is **unmeasured, not blocked**.

No test in the repository could have caught the prompt bug then — every multi-task test injects a
constant-returning invoker (`RefinementLoopTest.java:107`, `GateChainTest`), so identical answers
across tasks are the fixture, and `AgentSpecValidator.defaultFrameworkTypes()` accepted an input-blind
pack, which validated green and failed only live. That product-shaped gap is since closed: the
validator rejects a step whose declared inputs appear nowhere in its prompt
(`PROMPT_IGNORES_DECLARED_INPUT`, 2026-11-21), and the POC's candidate prompt was repaired to
interpolate `{{userInput.content}}` the same day. What survives from the log: **a real call costs
minutes, not seconds** — two 60 s timeouts on the one real completion, putting a 60-call budget in
hours.

Four measurement guards, each decided by a number, before a paid run:

- **Headroom** — four task files the unmutated packs should fail (`b27-t07`–`b27-t10`, one per stage,
  each with a `check` saying why its answer is not guessable) live in `benchmark/tasks-headroom/`
  **beside** the frozen six, not inside them: the frozen set's file count feeds
  `OuterLoopProcess.budget()`, and ten tasks declare 110 calls — 6600 s at 60 s each against the
  5400 s wall clock — so folding them in makes the launcher refuse with `OuterLoopRefused` before
  spending anything.
- **Denominator** — the arms disagree on `{b27-t05, b27-t06}`, so those two are excluded from the
  deciding score: 4 tasks, deciding score 0.5 where the gate arm alone reads 0.667 — an exclusion the
  record recomputes, with the launcher printing which mark it used.
- **Noise floor** — re-measured after the retarget over the unchanged seed (3 repeats): primary floor
  unchanged at 0.0; the label arm moved to `[0.167, 0.167, 0.167]` where a previous recording had
  0.333 — a difference between recordings, not noise inside one, and never a threshold the gate uses.
- **Distinct requests** — `DistinctAnswerGuard` wraps the metered invoker factory and trips on the
  second answer of the first candidate (two distinct prompts asked, two calls spent), refusing the run
  with a recorded reason; its limit is byte-equality on whole answers.

Two readings travel with any live number: one counted call hides five model calls (a counted `invoke`
drives a five-step pack, so `Budget.costPerCandidate` under-states a live pass by the pack's step
count); and a live pass over the frozen six grades **drafted spec text** against defect-answer
`require`/`anyOf` lists, since a candidate now answers by drafting. Offline scoring is unaffected by
both.

Honest limits (six, per its README): the corpus is saturated and the three lines added since have not
been re-run through the inner loop; 29 corpus lines is still not a judge; gate and human disagree on
2 of 6 tasks (those two now leave the deciding denominator rather than decide it); the outer loop is
unmeasured — candidate-shape gaps closed, no live pass recorded; the prompt bug is a product gap no
`modules/` test covers; `modules/` untouched throughout, rollback is the module directory and two lines in
`poc/pom.xml`. Last recorded offline count: 142 tests, no endpoint; the baseline, noise-floor and
outer-loop launchers are **endpoint-gated**. Shared section:
[poc-27-recursive-self-improvement](../../poc/poc-27-recursive-self-improvement/README.md).

### 7.6 Skill scripts executed by a `smith run` — change `skill-first-agent-example` (2026-11-28) — **CAVEAT**

POC 26 proved the engine seam in a JVM harness; the product question is narrower: does a deployed run
offer a pack's skill script as a tool, call it, and report what it did — with the switch off by
default. Measured 2026-11-28 against the configured endpoint (`spark.local:4000`, `Qwen-instruct`):
one run of the generic skill-first pack's `script` definition (`--goal figuresFromScript`,
`EMBABEL_SMITH_TOOLS_SCRIPTS_ENGINE=process`, `--trust-tier high`) from a scratch directory holding five `.md`
files with known figures (347 bytes, 16 lines, `c.md`≡`d.md`).

```bash
cd /tmp/66run && EMBABEL_SMITH_TOOLS_SCRIPTS_ENGINE=process EMBABEL_SMITH_TOOLS_CODING_ROOT=/tmp/66run \
  java -jar modules/embabel-smith-runtime/target/embabel-smith-runtime-0.1.0-SNAPSHOT-exec.jar run \
    --source folder:…/agent-specs/skill-first-agent --goal figuresFromScript \
    --input "How many .md files … are any two of them identical?" --trust-tier high
```

The exec jar was rebuilt at 18:57 from `1490755` with its four modules (`embabel-smith-common`, `specsource`,
`tools-coding`, `runtime`) — the previous jar predated ten `src/main` commits the same day, including
the script-call log itself. The planner chose `orient → select → plan → script`; the script tool was
offered under the reference's wire prefix, `shared_skills_workspace-inventory_inventory`, in the two
steps that declare `references: [workspace-inventory]`.

| question | the line that answers it | measured |
| --- | --- | --- |
| offered | `starting tool loop […] max=20` | 50 of 72 loops carried `shared_skills_workspace-inventory_inventory` beside `activate`/`listResources`/`readResource`; the other 22 carried the six file tools alone |
| called | `calling tool shared_skills_…_inventory({"args": [".md"], "inputFiles": ["./a.md", "./b.md"]})` | 265 calls over the run |
| ran | `returned Script completed with exit code 0` + `Duration:` | 68 exit-0 executions, **zero** non-zero exits, each 22–33 ms |
| refusal is data, not a crash | `failed tool … ToolReturnedError: Execution denied: Input file error: File does not exist: README.md, root=/tmp/66run` | 197 refusals, every one naming `root=/tmp/66run` — the engine took its input-file root from the run; a made-up path, a glob, a directory and a Windows path each came back as a sentence |
| the run says so itself | `[smith] script call: skill 'workspace-inventory' workspace-inventory_inventory via ProcessSkillScriptExecutionEngine: exit 0 in 27ms` | 265 such lines, 68 `exit 0` + 197 `denied`, matching the tool-call counts exactly; plus per-step `[smith] script can call a script via [shared-skills]` and `[smith] script forms [workspace-inventory direct]` |
| the figures are real | the log elides a long tool return, so the same staging was re-run by hand | two staged files print `files: 2 … set digest: a39293a999e45a14`, whose tail `…45a14` is exactly what the log's elision left; five staged files print `5 files 347 bytes 16 lines` and name `c.md, d.md` as the identical pair |

Status: offer / call / execute / refuse **PROVEN**; goal **UNPROVEN — not achieved**. The run ended 76
minutes in with `Goal 'figuresFromScript' run aborted: LLM call for interaction action:select timed out
after 60,000ms` — `select` kept exhausting the platform's 60 s interaction ceiling on this endpoint
(3 tok/s, and tool round-trips sit inside that clock: the same throughput ceiling that blocks the
builder's spec calls, now seen on a runtime step). `orient` answered prose instead of JSON three times
(`Unrecognized token 'I': was expecting (JSON String, …)`, retried as `Action-orient retry attempt 1 of
5` under the action-retry policy — a counter distinct from the interaction-timeout one); the two
counters nest: `select` shows retry `1 of 5`–`4 of 5` with ten interaction attempts per pass — 50
separate 60,000 ms timeouts from that one step, 19 more from `orient`; sixty-nine sixty-second windows
in 76 minutes. Only `select` failed to bind an answer. Residue: 72 tool loops started, 17 completed —
a gap the leg cannot attribute per loop; one late call asked `readFile` for
`__report_placeholder__`, a path in no pack and nowhere in the run root, refused naming path and root
like every other refusal. The ceiling costs the *verdict*, not the evidence: the offer, the 265 calls,
exit codes, elapsed times, refusals and the script-call record were all printed before the abort.
Three further limits: the switch is **off by default** (`none` is Embabel's own behaviour), so this leg
is a deployment choice, not a normal run; the loader's `contains scripts, but script execution is not
yet supported` line is **not** evidence about the switch — that loader holds no engine (its one
constructor parameter is `validateFileReferences`), so it prints the sentence whenever a skill folder
carries `scripts`, once per definition that loads it; and the run's per-step line
`script environment: the host's in full` was already falsified by `3f5c942` — the shipped engine is
built with inheritance off, so a script sees the platform's dozen-odd-entry allowlist plus
`INPUT_DIR`/`OUTPUT_DIR` (`ScriptEnvironmentTest`). The `process` engine spawns the host's `python3`
with input files confined to the run root: **hardening, not a boundary** — untrusted scripts belong
behind the `docker`/`podman` choices, which refuse at start-up rather than fall back to the host;
POC 26's in-JVM arm carries the same limit (`HostAccess.EXPLICIT`, hardened guest, not a wall). The
pack needed `--trust-tier high` because one step declares `shell` and the tier gate is scope-wide, not
plan-wide.

### 7.7 A generic renderer presents an arbitrary pack (A2UI) — POC 28 — **PROVEN** (live leg run with a real agent)

The `a2ui-generic-ui` change's POC leg. The claim: a deterministic emitter turns a `TraceRecord` plus a
pack's presentation declaration into A2UI v1.0 wire messages that the *unmodified* official renderer
(`@a2ui/lit` / `@a2ui/web_core` at 0.17.0) presents — no per-pack interface code, no per-pack renderer
change. The rendering is model-free — the emitter is a pure function. Measured offline, 33 Java + 17
headless-renderer tests, all green (`./mvnw -Ppoc -pl poc/poc-28-a2ui-generic-ui test`); the live end-to-end
leg is run against a real endpoint as well.

| question | the evidence | measured |
| --- | --- | --- |
| does one code path present two packs? | `GenericPathTest` renders `explainer` and `arithmetic` from `agent-specs/` through one `emit()` call; the component graph is a function of the flow, not of the pack | identical graphs where the packs differ only in data |
| is the rendering pack-agnostic? | the wire messages carry no content hash and no source URI; the absence check has a control — injecting the pack's identity trips it | provenance absent, control fires |
| does the full catalog render? | `CatalogShowcase` composes all 18 Basic Catalog components; `catalog-showcase.test.js` clicks through every tab confirming each tag mounts | 18/18 components, styled, in `frontend/shots/showcase.png` |
| are fixed patterns enough? | three patterns (`detail`, `list`, `form`) cover a successful run, a list of results, a refusal stating its reason, and a submission starting a new run | no pattern needed a model to lay out |
| what did the interactive leg cost? | the required-field check runs in the renderer with no request leaving the page (network spy + control); the submission dispatches an action carrying the resolved value | the form is **zero**; the submission is now a real run — one LLM call (`writeBrief`) |
| do refusals render their reason? | `RefusalStatesTest` uses the exact tier-block and lifecycle-block strings a recorded blocked run leaves in the trace | reason rendered, not an empty surface |
| does the live leg render a real run? | `ShowcaseLiveRunIT` POSTs a topic to the running app; the response is a real run — goal, submitted input, `writeBrief completed`, a non-blank model-generated brief | a genuine Qwen-instruct brief renders; the trace records the run |

Status: **PROVEN** against the unmodified renderer, and the live end-to-end leg (task 1.8) is now run: a
submitted topic executes the `topic-brief` spec through `AgentSpecRunService` against a live Qwen-instruct
endpoint and the run's real trace renders in the surface (`frontend/shots/live-run.png`). The trace records
the run and its step durations (`writeBrief` ~10.9s; the whole submission ~19.5s), though `TraceRecord` does
not capture token-level cost. The design's open pattern-set question is answered against what was rendered: three fixed
patterns suffice for the shapes this protocol shows; `compare` and `timeline` stay in the set until a pack
needs them. Full verdict and numbers in [`../../poc/poc-28-a2ui-generic-ui/README.md`](../../poc/poc-28-a2ui-generic-ui/README.md).

### 7.8 GraalPy runs a skill's `.py` in-JVM (C11 follow-up) — POC 29 — **PROVEN** (JVM path; native-image gap open)

The Python half of the POC 26 seam, measured before any engine is built. §7.4 proved the SPI runs
`.js` inside the agent's own JVM; the catalog's two `.py` scripts (`workspace-inventory`,
`release-notes`) still run only under the `process`/`docker`/`podman` engines, which need `python3`
on the host. The `poc-29-graalpy-skill-script-spike` change pre-registers four probes and the
verdict criteria (design D4) and applies them after the first measurement — no post-hoc
re-weighting. Verdict against the pre-registered criteria: **A — build a
`GraalPySkillScriptExecutionEngine` mirroring the GraalJS engine, JVM-only**; probe 4 scopes the
follow-up's input story as **EMULATE** (the catalog scripts can run unmodified).

Measured on plain Zulu OpenJDK 25, never a GraalVM-with-JIT JDK (design D1), against GraalPy
25.6.5.1 — the exact line the root pom pins — 6/6 probe tests green; every number below is in the
committed run log.

| probe | gate (pre-registered) | measured |
| --- | --- | --- |
| 1 — embed + evaluate | some entry point evaluates a script, no venv init | the hardened bare builder — `Context.newBuilder("python")` with the GraalJS engine's full hardening set — works: 222 ms in a warm JVM, ~2.4 s in a cold one (median of 3 fresh JVMs); Python 3.13 stdlib resolves from `python-resources`, no virtualenv. Both documented `GraalPyResources` entry points **fail in 0–5 ms**: `org.graalvm.python.vfs/fileslist.txt` is missing from the 25.6.5.1 Maven artifacts |
| 2 — cold cost | median cold total ≤ 5 000 ms watchdog budget | **median 286 ms** across 5 fresh contexts (495/334/286/239/249 ms); context build ~0 ms — the cost is the first stdlib import; warm re-run on a live context: **0 ms** |
| 3 — limits | statementLimit trips and classifies as resource exhaustion before cancellation; the watchdog ends a hung run | the 100 000-statement limit trips in ~3.0 s with `isResourceExhausted=true` **and** `isCancelled=true` — the same classification trap as GraalJS (test resource exhaustion first, or the limit is mislabelled a timeout); the 800 ms watchdog's `close(true)` ends the infinite loop and the run returns at **803 ms** — no GIL deadlock |
| 4 — guest contract | scope input for the follow-up, not a gate | **EMULATE** — under the hardening set `os.environ` is GraalPy's own `_Environ` with exactly one key, no host `PATH`/`HOME` leak, and is **writable guest-side**; guest file IO is refused; with `INPUT_DIR` injected and IO scoped to a staged directory, the `inventory.py` pattern lists and reads the staged file **unmodified** |

Traps the follow-up engine inherits: the bare builder, not `GraalPyResources`, is the viable entry
point — so the engine's security story is not weakened (it accepts the GraalJS hardening set
whole); a scoped `FileSystem` must be wrapped in `FileSystem.allowInternalResourceAccess()` or
GraalPy's internal resource loading starves (`import pathlib` fails while `import os` works), and
`allowHostFileAccess`/`fileSystem` are mutually exclusive on the builder; the GraalJS engine's
watchdog shape and classification order port unchanged.

Limits: interpreter-only on a plain JDK — GraalPy's own docs put pure-Python-without-JIT at ~4×
slower than CPython, and this spike measured in-JVM cost, not a CPython comparison; the ~2.4 s
cold-JVM first context is real first-run latency; GraalPy's pip is restricted (no arbitrary
CPython wheels) and the follow-up must answer which packages real skill scripts need; as with
POC 26 this is *hardened, not a boundary* — untrusted scripts belong in the Docker/Podman engines.
The native-image gap is real and stays open: `oracle/graalpython` #720 and #898 were still
closed-unmerged at the 2026-12-14 verdict-time re-check, so shipped native binaries must refuse a
`graalpy` choice. 6 probe tests pin it. Full verdict and numbers in
[`../../poc/poc-29-graalpy-skill-script-spike/README.md`](../../poc/poc-29-graalpy-skill-script-spike/README.md);
durable evidence in the module's `evidence/probe-run.log`.

## Re-run

The POCs sit outside the default reactor, behind the `poc` profile — `-pl poc/...` matches nothing
without it. Install the siblings once so the module resolves, then run one:

```bash
mvn install -DskipTests
BUILDER_PACK_DIR="$PWD/agent-specs/explainer" BUILDER_INPUT="Explain how a coffee machine
works" mvn -Ppoc -pl poc/poc-1-no-code-runtime spring-boot:run
```

POC inputs are OS env vars (`BUILDER_*`), not `-D`. The model-touching runs need the endpoint
variables exported — `OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`, `OPENAI_CUSTOM_MODELS`,
`EMBABEL_MODELS_DEFAULT_LLM`; without them a gated run fails with a clear configuration error, not
an opaque model error. The whole suite re-runs offline through the Makefile: `make test POC=1`.
Per-POC verdicts are in each module's README.

## Where this connects

- Open gaps: [`../evidence/backlog.md`](../evidence/backlog.md).
- Spec-selection benchmark methodology: [`../evidence/spec-selection-pocs.md`](../evidence/spec-selection-pocs.md).
- How the system works now: [`../architecture/`](../architecture/) pages.
- Per-POC evidence and the shared benchmark methodology/gating for POCs 17/19/23: the frozen
  `poc/poc-N-*/README.md` files.
