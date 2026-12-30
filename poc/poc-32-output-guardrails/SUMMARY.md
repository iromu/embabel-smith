# POC 32: Output Guardrails — Final Summary

## Status: probes settled by inspection — no live runs

The POC phase settled decisions A, E, G, J and granularity by jar inspection, research-page analysis and design decision, and settled B/I, C, D/F by interface inspection with runtime verification deferred to the implementation. Two carry reservations: H (P3) is settled at the API level only, and L (P9) is a literature estimate that was never measured on the platform. The production implementation settled the remainder (recorded under Runtime Verification Notes below).

## Completed Probes

| Probe | Question | Decision | Status |
|-------|----------|----------|--------|
| P1 | Does `beforeToolCall` block? | C (preventive vs detective) | Partially settled (interface supports preventive, runtime verification pending — the implementation settled it as detective) |
| P2 | Can smith attach a per-interaction rail? | B, I (model-based feasibility) | Partially settled (data model supports it, no construction seam found in the API jar — enforcement deferred) |
| P3 | What is on the blackboard at validation time? | H (fact-grounding feasibility) | Settled at the API level only (decompile: the blackboard API supports fact-grounding; the runtime shape of spec-generated types is unverified) |
| P4 | What happens after a CRITICAL violation? | D, F (failure semantics) | Partially settled (exception type confirmed by API inspection; severity-ladder effects unverified at runtime — the implementation settled the ladder as built) |
| P5 | Can the jakarta path reach a DynamicType? | G (typed-calculation seam) | **Settled** (API inspection: the jakarta path is not observable; typed-object checks observe the blackboard post-conversion) |
| P6 | Is the tool-loop ceiling property live on 1.5.6? | J (hard transaction limit) | **Settled** (decompile: the property is live via `@ConfigurationProperties`) |
| P7 | Do rails fire once per run or once per step? | E (firing scope) | Settled by platform API analysis, not a run (the research page's `doTransform` reading: post-tool-loop, on the final result only) |
| P8 | Can the declaration shape be exercised? | A (declaration shape) | Incomplete (the shape is drafted; verification against the validator was deferred to the format phase, which settled it) |
| P9 | What is the judge latency and FP rate? | L (judge cost/latency) | Not measured on the platform — Constitutional Classifiers literature estimates (23.7% inference overhead; an absolute 0.38% increase in production-traffic refusals); the judge wiring is deferred with model-based enforcement |
| P10 | Can guardrails be declared per agent, per step, or both? | Granularity | Design settled (both scopes carried, composing as a union); runtime composition unverified — the implementation settled it as one run-level union |
| P11 | For each real pack, do guardrails fire meaningfully? | "When does this make sense" | Incomplete (the test-bed mapping is a research-page assessment, not observed firing; runtime verification was not run) |

## Settled Decisions

**Settled (by inspection, analysis or literature):**
- **A**: Declaration shape — unified `guardrails` list with `kind`/`target`/`concern` fields (drafted in P8; verified by the format phase, which landed `GuardrailSpec`)
- **E**: Firing scope — rails fire once per run, on the final result only (platform API analysis, not a run)
- **G**: Typed-calculation seam — post-conversion on the blackboard (not via the jakarta path)
- **H**: Fact-grounding feasibility — the blackboard API supports it via `last(Class)`, `objectsOfType(Class)`, `getObjects()` (API level only; the runtime shape of spec-generated facts is unverified)
- **J**: Tool-loop ceiling — property is live on 1.5.6 via `@ConfigurationProperties` (decompile)
- **L**: Judge cost/latency — literature estimates only: Constitutional Classifiers reports 23.7% inference overhead and an absolute 0.38% increase in production-traffic refusals in its own deployment. Neither figure is a platform measurement and neither was measured on smith; the judge wiring is deferred with model-based enforcement. They support advisory severity for model-based checks
- **Granularity**: Both agent-level and per-step guardrails supported, composing as a union (design; the implementation settled the composition as one run-level union)

**Partially settled:**
- **B/I**: Per-interaction rails — `LlmInteraction` has a `guardRails` field, but no construction seam found in the API jar
- **C**: Preventive vs detective — interface supports preventive checks (void return, exception-based blocking), but runtime verification pending
- **D/F**: Failure semantics — `GuardRailViolationException` extends RuntimeException, the severity ladder exists (INFO/WARNING/ERROR/CRITICAL), but runtime verification of exact behavior pending

## Runtime Verification Notes

Some probes (P1, P2, P4) are partially settled based on interface inspection and design decisions; full runtime verification at probe time would have required running Embabel instances with custom rails registered. The production implementation settled the remainder:

- **C** (P1): landed detective — hosts cannot reach `ToolCallInspector`s (built internally per step), so side-effect enforcement wraps the skill-script engine and discloses without refusing.
- **B/I** (P2): model-based declarations are carried, validated and round-tripped by the format; enforcement is deferred (no per-interaction construction seam on 1.5.6), and the runtime logs the skip.
- **D/F** (P4): the severity ladder landed as designed — INFO/WARNING/ERROR log-only, CRITICAL converts the run to a guardrail failure at the reply and typed-object seams.
- **Granularity** (P10): both scopes are carried and compose as a union at all three seams; per-step scoping is not observable at the run-level seams (P7), so step-level declarations join the run's union beside the agent-level ones.

The judge latency figure (L, P9) is literature-derived (Constitutional Classifiers: 23.7% inference overhead, 0.38% absolute increase in production-traffic refusals), not a platform measurement; it was never measured on smith because the judge wiring is deferred with model-based enforcement.

## Next Steps

The POC phase is complete. The next phase is production implementation (tasks 2.1+):

1. **Format phase** (tasks 2.1-2.4): Add `GuardrailSpec` model class, update `AgentSpec` and `ActionStepSpec`, update validator, update writer
2. **Runtime phase** (tasks 3.1-3.6): Implement rail construction, wire the post-run reply check, wire the side-effect seam at the skill-script engine wrapper (hosts cannot reach `ToolCallInspector`s), wire post-conversion seam, implement severity ladder, implement composition
3. **Documentation phase** (tasks 4.1-4.2): Update `docs/reference/spec-format.md`, add concept page
4. **Integration check** (task 5.1): Run end-to-end test

## Commits

- `b8aada9f`: POC 32 scaffolding
- `ba63b6d3`: P8 declaration shape settled
- `5a1e76d8`: P6 tool-loop ceiling settled
- `a28012e1`: P5 jakarta path settled
- `fdee5e6e`: P4 CRITICAL violation partially settled
- `0898fd3c`: P7 firing scope and P10 granularity settled
- `246bca78`: P9 judge cost and P11 value assessment settled
