# Spec-selection POCs

Three POCs answer one question: **when a library holds many same-typed specs, which one does an agent
pick?** Measured verdicts live in [`../research/04-poc-run-results.md`](../research/04-poc-run-results.md) §7.1; this page holds the shared
scenario, the methodology, the design reasoning per mechanism, and the caveats that must travel with any
number quoted from them.

Status of all three: **POC-only** — no module here is a dependency of `modules/`, and the studio's `/scale`
route is an explicit POC-only stub. The selector mechanisms remain unwired.

## The three mechanisms

| POC | Module | Mechanism | Gate | Status |
| --- | --- | --- | --- | --- |
| 17 | `poc-17-gliner-retrieval` | GLiNER2 zero-shot transformer over ONNX | local-model-gated (one-time ONNX bundle) | POC-only, unwired |
| 19 | `poc-19-small-llm-selector` | 0.6B decision-tuned LLM, lettered-option contract | docker-gated (app-managed llama.cpp container) | POC-only, unwired |
| 23 | `poc-23-remote-embedding-scale` | remote OpenAI-compatible `POST /embeddings` | endpoint-gated | POC-only, unwired |

One exception to the unwired status, and it is this page's own finding acted on rather than a fourth
POC: the *mechanism these POCs were measured against* — POC 8's index-entry shape, POC 12's lexical
scorer, POC 18's lifecycle curation rule — was **copied** into the builder's `retrieval/` package and is
wired behind the studio's `/retrieve` pane. Copied, not depended on: `poc/` is frozen evidence. The
wiring and the one gap that remains there are recorded in [`backlog.md`](backlog.md) §Product gaps
proven in POCs.

## The scenario, and why it is hard

POC 12 established the failure. Retrieval is clean at **191 distinct specs**; once same-topic
near-duplicates accumulate, the canonical spec stops being the uniquely-best match and **Precision@1
collapses**. A denser index does not cure it — near-duplicates are near-identical in *meaning* too. The
remedies are library curation (POC 18's lifecycle, dedup) or a higher-level selector. Each POC above is
one selector measured against that scenario.

## Shared methodology

Three contracts are identical across the three POCs and are stated once.

| Contract | Rule |
| --- | --- |
| Identical candidate sets, one top-1 selection | Every method is driven over the *same* candidate sets and reports Precision@1, so a method comparison is never a scenario comparison. Selecting from an empty candidate set yields "none", not an error. A non-answer from a model counts as a **miss, not a random guess**. |
| Two candidate-set variants | A strict variant and a POC-12-matching variant are both reported. The strict one is the meaningful signal; the matching variant exists only for comparability with POC 12, whose near-exact duplicate with an empty tail makes "correct" ambiguous. |
| Resource gating | Each POC runs its live benchmark only when the backing resource is present, fails with an actionable error when it is not, and keeps its offline tests green by stubbing the gated dependency. Same gate shape as the runtime's endpoint gate — [`../architecture/runtime.md`](../architecture/runtime.md). |

## Why each mechanism is built the way it is

**POC 17 — a fine-grained classifier, not a router.** Option B (classify directly over a small label
set) was chosen over a two-stage family router and over NER entity-overlap: it isolates the shadowing
question, it is the most literal reading of "classify and select one", and NER overlap is "a derived
similarity, not a true classifier". It is explicitly *not* a flat classifier over all ~200 specs —
GLiNER2 is tractable only over a small label set. INT8 is the default bundle for CPU speed; FP32 is kept
as the accuracy reference.

A `SpecSelector` seam (batch, top-1) was introduced rather than reusing the per-entry `SpecScorer`,
because forcing a batch classifier through a per-entry scorer misrepresents the model and loses the
batch classification. The seam lets every method be driven identically and mocked offline.

**POC 19 — the prompt format is itself a measured row.** The model is a typed-decision contract
(lettered options, single-letter answer), so in-distribution and out-of-distribution formats are
registered as **two separate methods**, not averaged together. Serving uses Spring Boot's docker-compose
Dev Services rather than Testcontainers: the Compose variant keeps everything on the main classpath,
leaves an inspectable `compose.yml`, can run standalone, and connects only when the container is already
up — which makes prompt iteration cheap without reloading the model.

**POC 23 — embeddings are the mechanism that scales.** A per-candidate LLM or transformer selector
needs *n* model calls **per query**. An embedding index embeds each spec once, so steady-state retrieval
is pure-CPU cosine over cached vectors with no model call. That separation *is* the scaling dimension
measured: Precision@1, the one-time index-build cost, and per-query latency out to a 1000-spec same-typed
library.

## Caveats that travel with any number from these POCs

| Caveat | Status | Consequence |
| --- | --- | --- |
| Shadowing numbers are embedding-model-specific | CAVEAT | A different model scores differently, so a result names its model and keeps the scenario apples-to-apples. |
| Some hardware findings are host-specific | CAVEAT | The 2080 Ti (Turing) cannot serve ModelOpt FP8, which needs Hopper or newer; CPU-only serving sufficed for a 0.6B model. Label such figures as observations about this machine. |
| Container images are not pinned | CAVEAT | POC 19's compose file uses the floating tag `ghcr.io/ggml-org/llama.cpp:server` with no `@sha256:` digest, and the results document records neither a tag nor a digest. Treat its latency figures as observations about this machine at this moment, and pin the digest before re-running them for a comparison. |
| Large model artifacts are gitignored | CAVEAT | Acquired by a documented one-time command; a fresh clone has no model to score with until that runs. |
| Offline coverage | PROVEN | Each POC's offline tests stay green with the gated dependency stubbed, so the harness runs without an endpoint, a container or a bundle. |

Re-run commands: [`../research/04-poc-run-results.md`](../research/04-poc-run-results.md) §Re-run. Deferred selector directions are
themselves backlog entries — [`backlog.md`](backlog.md) §Spec selection.
