# P2 Result: Per-Interaction Rail Attachment

## Question

Can smith attach a per-interaction rail (one that holds a model reference) to a step's `LlmInteraction`?

## Test

1. Decompile `LlmInteraction` from `embabel-agent-api-1.5.6.jar`
2. Check constructor signature for `guardRails` parameter
3. Search for factory, provider, or customization seams

## Result

**LlmInteraction carries its own guardRails list.**

Evidence:
- `LlmInteraction` is a Kotlin data class (compiled from `LlmInteraction.kt`)
- Constructor signature includes `List<GuardRail> guardRails` as the 11th parameter
- Public getter: `getGuardRails()` returns `List<GuardRail>`
- The class implements `LlmCall`

**Construction seam: Pending investigation.**

The `LlmInteraction` constructor accepts a `guardRails` list, but the question is whether smith can intercept the construction point. The research page (§3) states: "rails declared on an interaction apply only to that step's interaction" and "enforcement merges interaction-level with global registry rails, deduped by class."

This suggests per-interaction rails are a supported concept. However, no factory, provider, or customizer seam was found in the API jar search. The construction may happen inside Embabel's operation execution layer without a public customization point.

## Decision Settled

**B (model-based wiring)**: **Partially settled.** `LlmInteraction` has a `guardRails` field, so per-interaction rails are a supported concept. However, the construction seam is not yet identified. Model-based rails (which need a model reference) may require:
1. A factory/provider seam in Embabel (not found in API jar)
2. Smith-wired construction (smith builds the interaction with a custom rail)
3. Defer model-based checks until a construction seam is identified

**I (cost constraint)**: **Confirmed.** Model-based rails can reuse the configured chat model without introducing a new provider dependency, as long as a construction seam exists.

**Status**: Partially complete. The data model supports per-interaction rails, but the construction seam requires further investigation (runtime-common trace or Embabel source inspection).
