# P11 Result: Value Assessment — When Does This Make Sense?

## Question

For each real catalog pack, does each guardrail kind fire meaningfully, never fire, or false-positive?

## Test

For each catalog pack, record whether each guardrail kind fires meaningfully, never fires, or false-positives.

**Not performed as a run** — the probe settled against the research page's test-bed mapping instead: an assessment of which packs exercise which guardrail kinds, with no pack run and no observed firing.

## Result

**Test-bed mapping assesses which packs exercise which guardrail kinds.**

Evidence from the research page (test-bed mapping table):

| Kind | Packs that exercise it |
| --- | --- |
| Fact-grounding / hallucination | `compose-extract` → `compose-explain`, `reference-heavy`, `auto-ontology` |
| Typed-object calculation | `auto-ontology`, `arithmetic`, form steps |
| Side-effect permissions / limits | `shell-runner`, `coding-agent`, `arithmetic` |
| Secrets in tool results | `shell-runner`, `coding-agent` |
| Policy / compliance / tone | `explainer`, any user-facing reply |
| Secrets in replies | all packs (likely low-value, itself a finding) |

**Interpretation:**

**High-value guardrails:**
- **Fact-grounding / hallucination** on multi-step packs (`compose-extract`, `compose-explain`, `reference-heavy`, `auto-ontology`): These packs chain outputs, so hallucination is a real risk.
- **Typed-object calculation** on `arithmetic`, `auto-ontology`, form steps: These packs produce typed outputs with numeric fields, so calculation checks are meaningful.
- **Side-effect permissions / limits** on `shell-runner`, `coding-agent`: These packs execute tools, so permission checks prevent unauthorized actions.
- **Secrets in tool results** on `shell-runner`, `coding-agent`: Tool outputs may contain secrets; checking prevents leakage.
- **Policy / compliance / tone** on `explainer` and user-facing replies: Policy violations are a real concern for user-facing agents.

**Low-value guardrails:**
- **Secrets in replies** on all packs: The research page notes this is "likely low-value, itself a finding." Replies are typically summaries, not raw data, so secrets are less likely to appear.

**Runtime verification: Not performed.**

The test-bed mapping shows assessed value, but actual verification (which guardrails fire meaningfully vs. never fire vs. false-positive) requires running tests against real packs; no pack was run.

## Decision Settled

**"When does this make sense"**: **Settled as an assessment.** The test-bed mapping identifies which guardrail kinds are assessed valuable for which packs:
- High-value: fact-grounding on multi-step packs, typed-object calculation on arithmetic packs, side-effect permissions on tool-executing packs, secrets in tool results, policy on user-facing replies.
- Low-value: secrets in replies (likely low-value, itself a finding).

This informs the severity ladder (D) and the decision to default model-based checks to advisory.

**Status**: Incomplete — the research-page test-bed mapping is an assessment, not observed firing; runtime verification against real packs was not performed.
