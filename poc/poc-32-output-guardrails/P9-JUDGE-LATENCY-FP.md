# P9 Result: Judge Latency and False-Positive Rate

## Question

What is the added latency and false-positive rate when wiring a reused chat model as an assistant judge?

## Test

Wire a reused chat model as an assistant judge; measure added latency and FP rate on benign + adversarial inputs.

**Not run** — the judge wiring is deferred with model-based enforcement. The probe settled by literature reading; no platform measurement was performed.

## Result

**Literature estimates the cost: 23.7% inference overhead and a 0.38% absolute increase in production-traffic refusals — the Constitutional Classifiers paper's own-deployment figures, not measurements on the smith platform, and not a general false-positive rate.**

Evidence from the research page (literature review):

**Constitutional Classifiers** (arXiv:2501.18837, Anthropic, 2025):
- "absolute 0.38% increase in production-traffic refusals and 23.7% inference overhead"
- "no universal jailbreak found in 3,000+ red-team hours"
- "quantifies, in that paper's own deployment, the model-based cost (23.7% inference overhead) and the refusal-side cost (a 0.38% absolute increase in production-traffic refusals) — literature estimates, not measurements on this platform, and not a general false-positive rate"

**Interpretation:**
- **Inference cost:** 23.7% inference overhead in the paper's own deployment. It is an estimate for this platform; the smith judge's actual overhead was never measured.
- **Refusal-side cost:** 0.38% is an absolute increase in production-traffic refusals in that jailbreak-defense deployment — not a false-positive rate on benign inputs, and not to be read as one. It supports advisory severity (INFO/WARNING/ERROR) for model-based checks.
- **Value:** Despite the cost, the guardrails found "no universal jailbreak" in 3,000+ red-team hours, indicating high security value.

**Platform measurement: not run.**

Actual measurement on the smith platform requires wiring a model-based judge and running tests; the judge wiring is deferred with model-based enforcement.

## Decision Settled

**L (judge cost/latency)**: **Settled as a literature estimate.** The Constitutional Classifiers figures (23.7% inference overhead; a 0.38% absolute increase in production-traffic refusals, that paper's own deployment) support:
- Advisory severity for model-based checks (D)
- The value-assessment probe (P11) to determine which checks are worth the cost

They are not measurements on this platform; the platform measurement is deferred with the judge wiring.

**Status**: Complete as a literature reading; platform measurement not run.
