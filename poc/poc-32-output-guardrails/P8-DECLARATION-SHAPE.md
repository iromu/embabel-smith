# P8 Result: Declaration Shape

## Question

Can the declaration shape (unified `guardrails` list with `kind`, `target`, `concern` fields) be exercised against the format's centrally-owned-keys convention?

## Test

Draft a guardrails declaration in the test file `p8-guardrails-declaration-test.yml` and verify the structure is compatible with:
1. Agent-level `guardrails` list in `manifest.yml`
2. Step-level `guardrails` list in step files
3. Each guardrail carries `kind`, `target`, `concern`, and optional fields (`pattern`, `prompt`, `expression`, `severity`)

## Result

**Pending** — The declaration shape is drafted. Verification against the validator is task 2.3 (format phase).

## Decision Settled

**A (declaration shape)**: The unified list shape is feasible. Each guardrail is a map with:
- `kind`: `deterministic` or `model-based`
- `target`: `reply`, `side-effect`, or `typed-object`
- `concern`: `secrets`, `policy`, `hallucination`, `permissions`, `calculation`, or `other`
- Optional fields depending on kind/target/concern:
  - `pattern` (for deterministic regex checks)
  - `prompt` (for model-based judge checks)
  - `expression` (for typed-object calculation checks)
  - `severity`: `INFO`, `WARNING`, `ERROR`, or `CRITICAL`

The shape is compatible with the centrally-owned-keys convention: the validator will declare `guardrails` as a known key in both `manifest.yml` and step files, and the model classes will serialize/deserialize the list.

**Status**: Pending validator implementation (task 2.3).
