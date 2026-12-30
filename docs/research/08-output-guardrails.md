# Output guardrails on the agent spec: seams, taxonomy, POC plan, and the literature

*Explored 2026-12-26 on `poc/iteration-13`. Inquiry at exploration time; nothing here is built. Every
platform claim anchors to a jar inspection against the version the build pins (`embabel-agent.version`
= 1.5.6); every smith claim anchors to a line in `modules/`. The literature section reads paper
abstracts from arXiv; full-text verification is not claimed. §Status records what is open.*

---

## The question

Can the agent spec declare guardrails that inspect an agent's **output** before delivery, and what
would that declaration look like? The inquiry began as "declare guardrails on the agent-spec" generally
and narrowed, by the user's framing, to **output guardrails**: checking replies *and* side-effect
summaries for policy violations, hallucinations, secrets, and compliance issues before delivery,
implemented either as **deterministic code** (rules, regex, schemas, permission checks, hard
transaction limits) or as **model-based classifiers** (small/secondary models or judges that catch
semantic attacks and tone/policy drift, at the cost of extra latency and false positives).

Three sub-questions shaped the exploration: where in the platform these checks can land (the seams),
what taxonomy fits (target x mechanism x concern), and whether the existing `pre`/`post` condition
machinery already covers any of it. The answer to the last is "no, but it frames one kind." The
question this page answers: what seams exist, what taxonomy fits, which decisions are open, what a
POC to settle them would probe, and what the guardrail literature already establishes.

## What the platform carries (verified against 1.5.6)

The guardrail API is class-based and lives in `embabel-agent-api`, package
`com.embabel.agent.api.validation.guardrails`:

| Type | Shape |
| --- | --- |
| `GuardRail` | interface: `getName()`, `getDescription()`, `validate(String, Blackboard) -> ValidationResult` |
| `UserInputGuardRail` | extends `GuardRail` (input side) |
| `AssistantMessageGuardRail` | extends `GuardRail` (output side) |
| `GuardRailViolationException` | `(guard, violation, ValidationSeverity)` |
| `GuardRailConfiguration` | marker |

Registration and enforcement, in `com.embabel.agent.spi.support.guardrails`:

- `GlobalGuardRailsRegistry` is built from **class-name lists** (`getUserInputGuardRails()`,
  `getAssistantMessageGuardRails()`, `registerGuardRail(...)`, `clear()`). Smith feeds it from the
  Spring properties `embabel.agent.guardrails.user-input` / `.assistant-message` / `.fail-on-error`
  (read in `RunPosture`, `modules/runtime/runtime-common/.../core/RunPosture.java`).
- `LlmOperationGuardRailsKt.validateUserInput` / `validateAssistantResponse` are the enforcement
  points, called by `ToolLoopLlmOperations`.
- `handleValidationResult` branches on the **max** severity across the result's errors:
  `INFO` / `WARNING` / `ERROR` are **log only** (`GuardRail '{}' info/warning/error: {}`); only
  `CRITICAL` throws `GuardRailViolationException`. So an advisory tier is real, not a format fiction.
- `LlmInteraction` carries its own `guardRails: List<GuardRail>`; enforcement merges interaction-level
  rails with the global registry, deduped by class. Per-interaction attachment therefore exists at the
  platform level (open question: whether smith can reach the construction point).

Two facts decide the output-side design:

1. **The assistant rail fires after the tool loop, on the final result only.** In
   `ToolLoopLlmOperations.doTransform`, `validateUserInput` runs before `ToolLoop.execute`, and
   `validateAssistantResponse` runs after `ToolLoopResult.getResult()`. Intermediate tool-calling
   iterations are not validated. This is the "before delivery" seam for reply text.
2. **For a typed step, the rail receives `result.rawResponseText`, not the converted object.** The
   `when (finalResult)` dispatch sends `String` and `AssistantMessage` cases their value, but the
   typed case (`else`) gets `result.rawResponseText`. The converted typed object exists only after
   `doTransform` returns, and becomes observable when bound to the blackboard under the decapitalized
   type name (how `TraceRecorder` reads it: `blackboard.get(decapitalize(shortName(outputTypeName)))`,
   `modules/runtime/runtime-common/.../trace/TraceRecorder.java`). **A calculation on the typed object
   therefore cannot be a rail**; it needs a post-conversion seam.

The side-effect seam is separate: `ToolCallInspector` (`com.embabel.agent.api.tool.callback`) exposes
`beforeToolCall(BeforeToolCallContext)` and `afterToolCall(AfterToolCallContext)`.
`BeforeToolCallContext` carries the `ToolCall` (identity + arguments) **before execution**;
`AfterToolCallContext` carries `ToolCall`, `Tool.Result`, `resultAsString`, `durationMs`. So
permission checks and transaction limits are *placeable* preventively at this seam. One thing is
**not yet verified**: `beforeToolCall` returns `void`, so blocking would be via a thrown exception, and
whether the tool loop propagates it (truly preventive) or swallows it (detective only) decides whether
"hard transaction limits" stop a call or merely flag it.

The blackboard, reachable from `validate(String, Blackboard)`, exposes `get(String)`, `last(Class)`,
`objectsOfType(Class)`, `lastResult()`, `getObjects()`. A fact-grounding rail can therefore read the
run's produced facts and compare them against the reply (open question: what shape spec-generated
`DynamicType` facts take at validation time).

## Where `pre`/`post` fit (and do not)

`ActionStepSpec` already carries `pre` and `post` as `List<String>`
(`modules/spec/spec-format/.../model/ActionStepSpec.java`), staged onto the platform's
`SimpleConditionAction(preconditions, effects)`, both `Map<String, ConditionDetermination>`.
`ConditionDetermination` is a three-valued enum (`TRUE` / `FALSE` / `UNKNOWN`); the condition AST is
boolean (`NotCondition`, `OrCondition`, `UnknownCondition`). The planner uses them asymmetrically:
`pre` is evaluated against the actual world state (`satisfiesPreconditions`) to gate **applicability**;
`post` (effects) is **applied as a simulation** (`plus(action)`). No runtime path verifies that a
produced object satisfies its effects.

So `pre`/`post` are **GOAP planning promises, not runtime validation**. They do not fit text-shape or
fact-grounding guardrails (text policy vs. typed boolean facts). They are the closest existing concept
to typed-object calculation, with two gaps: **expressiveness** (a condition is `TRUE/FALSE/UNKNOWN`
over a fact name; a calculation is a field-level arithmetic invariant) and **verification** (GOAP
assumes effects, never checks them). The useful reframe: a typed-object output check can be framed as
the *runtime-verification layer for a post condition* (the step promises `QuoteIsValid`; smith checks
the arithmetic behind it), but the format should keep `pre`/`post` as pure planning metadata and add
the check beside them, not grow the condition model.

## The taxonomy

Output guardrails split by **target** (which seam) and **mechanism** (deterministic vs. model-based),
and the seam largely forces the **granularity** (agent-level vs. step-level):

```
target            seam                                   timing        natural granularity
----------------  -------------------------------------  ------------  ---------------------
replies           assistant-message rail                 reactive      agent OR step
                  (post tool-loop, pre return)                        (per-interaction)
side effects      ToolCallInspector                      before =      step (calls belong
                  beforeToolCall / afterToolCall         PREVENTIVE    to steps); agent
                                                         after =       policy possible
                                                         DETECTIVE
typed object      post-conversion (sibling of           post-hoc      step (tied to
                  outputTypeName)                       or retry      outputTypeName)
```

*(Corrected at landing: the seams never exposed per-step firing. The platform exposes only the
final result after the tool loop, so agent-level and step-level declarations compose into one
run-level union at every enforcement seam; the "natural granularity" column above is an
inquiry-time reading, not what the seams observe.)*

Concerns split by mechanism nature: **deterministic** owns the syntactic, numeric, structural checks
(secrets by regex, permissions, transaction limits, schemas, fact-grounding against blackboard facts);
**model-based** owns the semantic ones (tone/policy drift, hallucination as claim support, semantic
attacks). Some concerns carry both lines (secrets: regex first, judge second).

What is platform-native vs. new (deterministic):

| Check | Status |
| --- | --- |
| Schemas | native: jakarta `Validator` + `ValidationPromptGenerator`, wired in smith's streaming ops (`ReplyStreamingAutoConfiguration`) |
| Hard iteration limit | native analog: `maxToolIterations` on `LlmInteraction`, `embabel.agent.platform.toolloop.max-iterations`; **but** `RunPosture` records the ceiling property "has no reader on 1.5.4", so treat as possibly inert |
| Tool-group permission | native but tier-level: `TrustTierPolicy` gates tool *groups* by trust tier, not per-call business permissions |
| Rules / regex | new but precedented: smith builds pattern-matcher rails (`PromptInjectionGuardRail`, POC 10's sanitizer) |
| Per-call permissions / business transaction limits | new, via `beforeToolCall` |

The model-based mechanism has a hard feasibility constraint: global-registry rails are **built
reflectively, "no-arg constructor, nothing injectable"** (the `PromptInjectionGuardRail` header comment
states this). A rail hosting a judge model cannot come through the global registry; it needs a
per-interaction rail or smith-wired construction. The user's cost constraint binds here: reuse an
already-configured chat model as the judge, do not add a provider.

## The decisions left open

| # | Decision | What settles it |
| --- | --- | --- |
| A | Declaration shape: split by target and mechanism kind, or one unified list | P8 |
| B | Model-based wiring: per-interaction vs. smith-wired; which model | P2, P9 |
| C | Preventive vs. detective side-effect checks | P1 |
| D | Severity defaults: model-based advisory, deterministic may block | P4 |
| E | "Before delivery" scope: every reply vs. final deliverable | P7 |
| F | Failure semantics: fail the run vs. regenerate with feedback | P4 |
| G | Typed-calculation seam: sibling declaration vs. verified post condition | P5 |
| H | Fact-grounding feasibility: blackboard shape at validation time | P3 |
| I | Per-step scoping: can smith attach a rail to one step's interaction | P2 |
| J | Hard-limit knob liveness on 1.5.6 | P6 |
| K | Scripted (JS/Python) guardrails | **deferred** by the user's focus move |
| L | Judge cost/latency under the cost constraint | P9 |

## The POC plan

One throwaway module (`poc-NN-output-guardrail-probes`), four waves, probes run against the real
`agent-specs/` catalog rather than invented specs. No production code; the only live-model call is P9.

**Wave 1 (reshapes the design)**

- **P1** Does `beforeToolCall` block? Register an inspector whose `beforeToolCall` throws; run a
  canned spec with a tool call. Aborted = preventive; proceeds = detective. *(C)*
- **P2** Can smith attach a per-interaction rail? Trace where `LlmInteraction` is built; inject a rail
  holding a model reference into one step's interaction. Fires only for that step = scoping works and
  model-based classifiers are wireable. *(B, I)*

**Wave 2 (shapes the check kinds)**

- **P3** What is on the blackboard at assistant-validation time? Probe rail logs `getObjects()` /
  `lastResult` during a run where a tool produced a fact the reply quotes. *(H)*
- **P4** What happens after a CRITICAL assistant violation? Always-CRITICAL rail; log retries, feedback
  prompt, final state. *(F, D)*

**Wave 3 (confirmatory)**

- **P5** Can the jakarta path reach a spec-generated `DynamicType`? *(G)*
- **P6** Is the tool-loop ceiling live on 1.5.6? *(J)*
- **P7** What is the firing scope of "before delivery"? Multi-step pack; log every validation against
  the delivered output. *(E)*

**Wave 4 (synthetic)**

- **P8** Declaration-shape dry run: draft a `guardrails.yml`, exercise it against the format's
  centrally-owned-keys convention. *(A)*
- **P9** Judge latency and false positives: wire a reused chat model as an assistant judge; measure
  added latency and FP rate on benign + adversarial inputs. *(L)*
- **P10** Granularity: can guardrails be declared per agent, per step, or both, and how do they
  compose? *(format + runtime half of P2)*
- **P11** Value assessment per real pack: for each catalog pack, record whether each guardrail kind
  fires meaningfully, never fires, or false-positives. *(answers "when does this make sense")*

Test-bed mapping (which real packs exercise which kind):

| Kind | Packs that exercise it |
| --- | --- |
| Fact-grounding / hallucination | `compose-extract` -> `compose-explain`, `reference-heavy`, `auto-ontology` |
| Typed-object calculation | `auto-ontology`, `arithmetic`, form steps |
| Side-effect permissions / limits | `shell-runner`, `coding-agent`, `arithmetic` |
| Secrets in tool results | `shell-runner`, `coding-agent` |
| Policy / compliance / tone | `explainer`, any user-facing reply |
| Secrets in replies | all packs (likely low-value, itself a finding) |

## The literature

Abstract-level readings from arXiv, grouped by what they settle. "Bearing" ties each to the decisions
above. These are not endorsements; several are critical (the tradeoff papers especially).

### Frameworks that declare rails

- **NeMo Guardrails: A Toolkit for Controllable and Safe LLM Applications with Programmable Rails**
  (arXiv:2310.10501, Rebedea et al., EMNLP 2023). *Hypothesis:* user-defined, LLM-independent,
  **interpretable** rails added at runtime via a dialogue-management runtime can control output
  (topics, dialogue path, language style). *Result:* works across several LLM providers for
  controllable/safe apps. *Bearing:* rails as declarative, interpretable policy is exactly the
  declaration framing (A); supports a YAML-declared guardrail list over code-embedded checks.
- **LlamaFirewall: An open source guardrail system for building secure AI agents**
  (arXiv:2505.03574, Chennabasappa et al., Meta, 2025). *Hypothesis:* autonomous agents (editing
  production code, taking higher-stakes actions on untrusted input) need a real-time **final-layer**
  guardrail monitor with system-level, use-case-specific policy enforcement, because deterministic
  solutions alone are absent. *Result:* three guardrails: PromptGuard 2 (jailbreak detector, SOTA),
  Agent Alignment Checks (chain-of-thought auditor for injection and goal misalignment, experimental),
  CodeShield (online static analysis for insecure code); plus customizable scanners writable by
  "any developer who can write a regular expression or an LLM prompt." *Bearing:* the closest analog to
  this design. It validates the deterministic (CodeShield, regex) + model-based (Alignment Checks)
  split, the agent/side-effect focus, and declarative "customizable scanners." Its Alignment Checks
  being "experimental" is a caution for the model-based line.
- **Constitutional Classifiers: Defending against Universal Jailbreaks** (arXiv:2501.18837, Sharma et
  al., Anthropic, 2025). *Hypothesis:* classifiers trained on synthetic data generated by prompting
  LLMs with natural-language rules (a "constitution") can defend against universal jailbreaks while
  staying deployable. *Result:* no universal jailbreak found in 3,000+ red-team hours; absolute 0.38%
  increase in production-traffic refusals and 23.7% inference overhead. *Bearing:* quantifies, in
  that paper's own deployment, the model-based cost (23.7% inference overhead) and the refusal-side
  cost (a 0.38% absolute increase in production-traffic refusals) — literature estimates, not
  measurements on this platform, and not a general false-positive rate; supports advisory severity
  (D) and the value-assessment probe (P11). The "constitution" is declarative rules generating
  training data, a bridge between deterministic policy and model-based enforcement.

### Tradeoffs and evaluation

- **No Free Lunch with Guardrails** (arXiv:2504.00441, Kumar et al., 2025). *Hypothesis:* guardrails
  have no free lunch; stronger security reduces usability, more flexibility leaves attack gaps.
  *Result:* confirmed across Azure Content Safety, Bedrock Guardrails, OpenAI Moderation, Guardrails
  AI, NeMo Guardrails, Enkrypt AI; proposes a blueprint balancing risk and usability. *Bearing:* the
  security-usability tradeoff is real and measured; justifies severity tiers and "when does this make
  sense" (P11).
- **SoK: Evaluating Jailbreak Guardrails for Large Language Models** (arXiv:2506.10597, Wang et al.,
  2025). *Hypothesis:* the guardrail landscape is fragmented; a unified taxonomy and evaluation
  framework are needed. *Result:* a six-dimension taxonomy plus a Security-Efficiency-Utility (SEU)
  evaluation framework; maps strengths and limitations across attack types. *Bearing:* supplies the
  evaluation vocabulary for the POC (SEU maps to severity, latency, FP).
- **Benchmarking Jailbreak Guardrails for Embodied Agents** (arXiv:2610.06122, Wang et al., 2026).
  *Hypothesis:* agent guardrails must be evaluated at the system level, not just the model. *Result:*
  a clear three-way tradeoff among defense effectiveness, usability (false-positive rate, task
  completion), and efficiency (latency); **no single guardrail dominates**; the intervention stage
  (perception / planning / control) and decision mechanism shape outcomes. *Bearing:* the
  intervention-stage axis maps directly to preventive (`beforeToolCall`) vs. detective
  (`afterToolCall`) side-effect checks (C); validates evaluating per stage.

### Specialized and granular guardrails

- **Fence: Specialized SLM Guardrails for LLM Applications** (arXiv:2607.18268, Lakara et al., 2026).
  *Hypothesis:* application-specific guardrails (hallucination, topic drift, behaviour deviation) are
  better served by small language models trained on GAN-inspired synthetic data than by prompt-based
  LLM guardrails, given data scarcity. *Result:* SLM guardrails on synthetic data outperform prompt
  based LLM guardrails. *Bearing:* specialized (per-use-case) guardrails win; supports per-step /
  per-agent specialized declarations over one monolithic policy (granularity, P10), and small models
  over big judges (L).
- **Triaging Threats to Specialized Guardrails / RouteGuard** (arXiv:2605.30693, Mo et al., 2026).
  *Hypothesis:* monolithic guardrails suffer task interference (different threat domains need distinct
  decision boundaries); a router-expert framework that triages each conversation to specialized expert
  guardrails generalizes better. *Result:* on GuardZoo (32,460 samples, 15 unsafe categories),
  RouteGuard improves fine-grained detection, generalizes better out-of-domain, and supports modular
  expansion. *Bearing:* direct evidence **against** a single monolithic guardrail list; supports
  per-agent / per-step specialized guardrails with routing (P10).

### Hallucination and fact-grounding

- **InterrogateLLM: Zero-Resource Hallucination Detection** (arXiv:2403.02889, Yehuda et al., ACL
  2024). *Hypothesis:* hallucinations can be detected without external knowledge (zero-resource).
  *Result:* 81% balanced accuracy across datasets and LLMs (Llama-2 observed up to 87% hallucination
  rate). *Bearing:* detection without ground truth is possible but not certain; supports a
  model-based judge for hallucination with a false-positive caveat (D).
- **Can LLMs Detect Their Own Hallucinations?** (arXiv:2511.11087, Kadotani et al., 2025).
  *Hypothesis:* an LLM using chain-of-thought can detect its own hallucinations if the knowledge is in
  its parameters. *Result:* GPT-3.5 Turbo with CoT detected 58.2% of its own hallucinations. *Bearing:*
  self-checking is weak (~58%); a dedicated judge or fact-grounding against the blackboard is more
  reliable; do not rely on the generating model to self-police (H).
- **Enhancing Hallucination Detection via Future Context** (arXiv:2507.20546, Lee et al., ACL 2026
  Findings). *Hypothesis:* hallucinations persist once introduced, so sampling future contexts gives
  detection clues. *Result:* improves sampling-based detection across methods. *Bearing:* grounding
  against produced facts (the run's "future context" = the blackboard) helps; supports the
  fact-grounding seam (H).

### Secrets and PII leakage

- **A Causal Perspective on the Role of Training Dynamics for Interpreting Privacy Risks in Code
  Models** (arXiv:2512.07814, Yang et al., 2025). *Hypothesis:* PII leakage is type-dependent and tied
  to learnability. *Result:* first causal evidence that leakage risk varies by PII type; easy-to-learn
  types (IP addresses) leak more, hard types (keys, passwords) leak less. *Bearing:* secret detection
  should be **type-aware** (distinct patterns per secret type), supporting deterministic per-type
  regex over one generic secret matcher.
- **Do LLMs Really Memorize Personally Identifiable Information?** (arXiv:2601.03791, Luo et al.,
  2026). *Hypothesis:* much reported PII "leakage" is cue-driven pattern completion, not genuine
  memorization. *Result:* under cue-controlled evaluation, reconstruction success diminishes
  substantially; cue-free generation and membership inference show extremely low true-positive rates.
  *Bearing:* the false-positive risk for secret detection; a regex may fire on pattern-completion
  artifacts, supporting advisory severity and careful thresholds (D).

## What the literature suggests for our decisions

- **A (declaration shape):** NeMo Guardrails and LlamaFirewall's "customizable scanners" both treat
  rails as declarative, interpretable policy. A YAML `guardrails:` list with centrally-owned kinds
  fits the established pattern.
- **C (preventive vs. detective):** the embodied-agent benchmark's intervention-stage axis and
  LlamaFirewall's CodeShield (static analysis, preventive for code) both support preventing at
  `beforeToolCall` where possible, pending P1.
- **D (severity defaults):** No Free Lunch, Constitutional Classifiers (0.38% absolute increase in
  production-traffic refusals), and the embodied-agent usability axis all argue model-based checks
  default to advisory; deterministic checks may block.
- **Granularity (P10):** RouteGuard (monolithic guardrails suffer task interference) and Fence
  (specialized SLMs win) are direct evidence for per-agent / per-step specialized guardrails over one
  global list.
- **H (fact-grounding):** InterrogateLLM (detection possible, not certain), self-detection (weak at
  58%), and future-context (grounding helps) together say: ground against the blackboard where facts
  exist, use a judge only as a second line, never trust the generator to self-police.
- **Secrets:** type-aware detection (causal PII paper) and the false-positive caution (cue-controlled
  PII paper) argue for per-type deterministic patterns with advisory escalation.

## §Status

- This page is **inquiry, not implementation**: it records the exploration as it stood. Since then
  the work landed — the format carries the `guardrails` declaration
  ([`spec-format.md`](../reference/spec-format.md#guardrails)), the POC module
  ([`poc-32-output-guardrails`](../../poc/poc-32-output-guardrails/SUMMARY.md)) settled the probes
  by jar inspection, analysis and literature reading rather than live runs, and the runtime
  enforces the deterministic rails at three seams
  ([`output-guardrails.md`](../concepts/output-guardrails.md)).
- **Corrections the landing forced:** per-step firing scope is not observable at the enforcement
  seams — the platform exposes only the final result after the tool loop, so the agent-level and
  step-level lists compose into one run-level union (the taxonomy's "natural granularity" column
  was an inquiry-time reading). C landed detective, not preventive: hosts cannot reach the
  platform's `ToolCallInspector`s, so the side-effect seam wraps the skill-script execution engine
  and discloses without refusing. J is confirmed live on 1.5.6 (P6, decompile). H is settled at the
  API level only (P3) — the runtime shape of spec-generated types at validation time remains
  unverified. B/I: no per-interaction construction seam exists on 1.5.6, so model-based
  declarations are carried and enforcement deferred.
- **Still open:** model-based enforcement and the judge wiring (P9's cost figures are literature
  estimates — Constitutional Classifiers' 23.7% inference overhead and 0.38% absolute increase in
  production-traffic refusals — never measured on this platform); the pack-declared
  `pattern`/`expression`/`prompt`/`severity` wiring; and the checks behind the non-secrets
  concerns, whose rails pass rather than guess.
- **Deferred:** K (scripted JS/Python guardrails), by the user's focus move to deterministic +
  model-based output guardrails. Reopen only if asked.
