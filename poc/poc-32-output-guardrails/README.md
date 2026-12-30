# POC 32: Output Guardrails

## Purpose

Settle the open decisions (A-L) for output guardrails on the agent spec before production implementation. Eleven probes (P1-P11) settle against the pinned 1.5.6 jars by interface inspection and decompile, and against the research page's analysis and the literature — no probe ran as a live runtime experiment, so the runtime verification several probes call for was deferred to the implementation.

## Probes

| Probe | Question | Decision settled | Status |
|-------|----------|------------------|--------|
| P1 | Does `beforeToolCall` block or merely log? | C (preventive vs detective) | Partially settled (interface supports preventive, runtime verification pending — the implementation settled it as detective) |
| P2 | Can smith attach a per-interaction rail? | B, I (model-based feasibility) | Partially settled (data model supports it, no construction seam found in the API jar — enforcement deferred) |
| P3 | What is on the blackboard at validation time? | H (fact-grounding feasibility) | Settled at the API level only (decompile: the blackboard exposes fact-grounding methods; the runtime shape of spec-generated types is unverified) |
| P4 | What happens after a CRITICAL assistant violation? | D, F (failure semantics) | Partially settled (exception type confirmed by API inspection; severity-ladder effects unverified at runtime — the implementation settled the ladder as built) |
| P5 | Can the jakarta path reach a spec-generated `DynamicType`? | G (typed-calculation seam) | **Settled** (API inspection: the jakarta path is not observable; typed-object checks observe the blackboard post-conversion) |
| P6 | Is the tool-loop ceiling property live on 1.5.6? | J (hard transaction limit) | **Settled** (decompile: the property is live via `@ConfigurationProperties`) |
| P7 | Do rails fire once per run or once per step? | E (firing scope) | Settled by platform API analysis, not a run (the research page's `doTransform` reading: post-tool-loop, on the final result only) |
| P8 | Can the declaration shape be exercised against centrally-owned keys? | A (declaration shape) | Incomplete (the shape is drafted in `p8-guardrails-declaration-test.yml`; verification against the validator was deferred to the format phase, which settled it) |
| P9 | What is the judge latency and false-positive rate? | L (judge cost/latency) | Not measured on the platform — the figures are Constitutional Classifiers literature estimates (23.7% inference overhead; an absolute 0.38% increase in production-traffic refusals), and the judge wiring is deferred with model-based enforcement |
| P10 | Can guardrails be declared per agent, per step, or both? | Granularity | Design settled (both scopes are carried and compose as a union); runtime composition unverified — the implementation settled it as one run-level union, per-step scope not observable at the seams |
| P11 | For each real pack, do guardrails fire meaningfully? | "When does this make sense" | Incomplete (the test-bed mapping is a research-page assessment, not observed firing; runtime verification was not run) |

## Test Bed

The probe plan mapped guardrail kinds against the real `agent-specs/` catalog packs (research page). No pack was run by this module — the mapping below is the plan and the assessment, not a measurement:

- `arithmetic` — typed-object calculation checks (P5, P11)
- `explainer` — reply policy and secret checks (P1, P4, P7, P11)
- `compose-extract` + `compose-explain` — multi-step firing scope (P7, P11)
- `coding-agent` — fact-grounding against blackboard (P3, P11)
- `skill-first-agent` — per-step granularity (P10, P11)

## Verification

Each probe is settled by:

1. Inspecting and decompiling the pinned 1.5.6 jars — interfaces, annotations, exception types.
2. The analysis in `docs/research/08-output-guardrails.md` — the seams and the execution-model reading.
3. Abstract-level literature readings for cost and latency estimates (P9).

No live run was performed; the runtime verification each probe calls for was deferred to the production implementation.

## Results

No probe ran as a live runtime experiment. Decisions settled by inspection, analysis and literature: A (shape drafted, settled by the format phase), E, G, H (API level only), J, L (literature estimates only — never measured on this platform). The implementation itself settled the remainder:

- C (P1): landed detective — side-effect enforcement wraps the skill-script engine and discloses without refusing.
- B/I (P2): model-based declarations are carried by the format; enforcement deferred; the runtime logs the skip.
- D/F (P4): the severity ladder landed as built — INFO/WARNING/ERROR log-only, CRITICAL fails the run at the reply and typed-object seams.
- Granularity (P10): both scopes are carried and compose as one run-level union; per-step scope is not observable at the run-level seams.

**Next phase:** Production implementation (tasks 2.1+). See SUMMARY.md for details.
