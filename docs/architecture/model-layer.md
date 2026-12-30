# Model layer

Every model call under `modules/` goes through Embabel's `Ai` layer. No production class opens its own HTTP
connection to a model endpoint. The runtime's own endpoint posture — inert defaults, a failed run rather
than a named configuration error — is in [`runtime.md`](runtime.md) §Model endpoint.

## Why the rule holds

A hand-rolled caller bypasses everything `Ai` provides: role-based model selection, provider portability,
guardrails, interaction accounting. It also spreads — a class that needs its own base URL, key and model name
tends to read them out of `ModelEndpointConfig` and pick `models.split(",")[0]`, which ignores the configured
default LLM and pins the call to whatever happens to be first in the list.

## Provider detection

Which provider a run uses is decided once, by `ModelEndpointConfig.detect`, in a fixed first-match order.

| Order | Condition | Provider |
| --- | --- | --- |
| 1 | any one of `OPENAI_CUSTOM_BASE_URL` / `OPENAI_CUSTOM_API_KEY` / `OPENAI_CUSTOM_MODELS` present | the OpenAI-compatible endpoint |
| 2 | `OPENAI_API_KEY` set | the bundled OpenAI catalog |
| 3 | `ANTHROPIC_API_KEY` set | the bundled Anthropic catalog |
| 4 | otherwise | `NONE` — every model-backed call is refused before it reaches a client |

- The two catalog providers take their endpoint from Embabel's own defaults; the base URL is overridable by
  `OPENAI_BASE_URL` / `ANTHROPIC_BASE_URL`. The full env-and-property table is
  [`modules/studio/README.md`](../../modules/studio/README.md).
- `EMBABEL_MODELS_DEFAULT_LLM` names the model whichever way the provider was chosen. It is the configured
  default the role resolves to; nothing in `modules/` picks a model by list position instead. The role
  vocabulary itself, what each name stands for and where the names are consumed, is
  [`llm-role-ontology.md`](../reference/llm-role-ontology.md).
- `configError()` lists only the variables that provider still lacks.

## The gate and the bridge

`ModelEndpointConfig` (in `model-endpoints`) survives as two things, and neither is the product's source of
model names:

- the **endpoint gate** controllers consult — `configError()` → `MODEL_NOT_CONFIGURED`;
- the **env bridge** the POC launchers read. Those launchers are OpenAI-compatible only.

## What enforces it

- Two offline tests walk the source tree and fail on a forbidden import (`import java.net.http.`):
  `builder/NoDirectModelRequestTest` and `studio/NoDirectModelRequestTest` — the two modules that talk to a
  model. Checkstyle and tests run in the normal build, so a violation fails `make test` with no endpoint
  needed.
- `runtime`, `spec-sources` and `skill-evaluator` carry no guard because they hold no model call. The runtime
  reaches the model only by executing actions on the platform; the A2A surface, whose classes now live in that
  same module, reaches it by calling `AgentSpecRunService`.
- The guard is **prod-only**. The POCs keep raw callers on purpose: they are the legitimate comparison arms
  POC 24 and POC 25 measured against — [`modules.md`](modules.md) §POCs are frozen evidence.

## Deliberate changes from the migration

Both came with moving onto `Ai`, and both are intended:

- **The system prompt is a system prompt.** Callers previously concatenated `system + "\n\n---\n\n" + user`
  into a single user message to imitate the raw comparison arm — a measurement-fidelity artifact with no
  purpose in the product. The seam now uses `PromptRunner.withSystemPrompt` and skips it when blank.
- **Raw transport strings are gone.** Messages like `"Rewrite LLM call failed: HTTP 429 …"` no longer exist.
  Tests assert the caller-visible outcome, not the wire text.

## Evidence

- No `modules/` production source imports `java.net.http.` — `builder/NoDirectModelRequestTest`,
  `studio/NoDirectModelRequestTest`; the import walk is offline.
- Provider detection order, the `NONE` refusal, and `configError()` naming only the missing variables —
  `model-endpoints`'s `ModelEndpointConfig` tests.
- The absence of a guard in `runtime`, `spec-sources` and `skill-evaluator` rests on those modules holding no
  model call — an **absence asserted by module, not by test**; no check fails if one of them later imports a
  client.
- The two behaviour changes are asserted by the callers' own tests (outcome assertions, not wire text);
  the model-backed behaviour behind them is exercised by the `@Tag("live")` tests —
  [`modules.md`](modules.md) §Evidence.
