# model-endpoints

The model-endpoint contract: `ModelEndpointConfig`, which detects the provider from the
environment rather than being configured, and the two Gemini Spring profile resources that
ride with it. Pure Java — the pom's only dependencies are JUnit and AssertJ, both test
scope.

The builder and the runtime are siblings that never depend on each other, and the studio
depends on both. This module sits below all three, so every consumer reads one endpoint
shape: which provider the environment selected, what that provider still needs, and what
to say when nothing is configured.

## What the gate decides

`ModelEndpointConfig.detect(...)` takes the environment's values and selects a provider in
a fixed first-match order:

| Order | Condition | Provider |
|---|---|---|
| 1 | any one of `OPENAI_CUSTOM_BASE_URL` / `OPENAI_CUSTOM_API_KEY` / `OPENAI_CUSTOM_MODELS` present | `OPENAI_CUSTOM` — an OpenAI-compatible endpoint of any kind (LiteLLM, OpenRouter, Ollama, ...) |
| 2 | `OPENAI_API_KEY` set | `OPENAI` — Embabel's bundled OpenAI catalog |
| 3 | `ANTHROPIC_API_KEY` set | `ANTHROPIC` — Embabel's bundled Anthropic catalog |
| 4 | otherwise | `NONE` |

The module reads no environment variable itself — callers pass the values in (the studio
binds them with `@Value`, the POC launchers read the same names). Each provider declares
what it still needs to run: `OPENAI_CUSTOM` all three `OPENAI_CUSTOM_*` variables;
`OPENAI` and `ANTHROPIC` their key plus `EMBABEL_MODELS_DEFAULT_LLM`. `configError()`
lists only the variables the selected provider still lacks; `isConfigured()` is the
no-error test.

## With no endpoint configured

With nothing set, `detect` returns `Provider.NONE`, `isConfigured()` is false, and
`configError()` names all three options — the OpenAI-custom trio, `OPENAI_API_KEY`, or
`ANTHROPIC_API_KEY`, plus `EMBABEL_MODELS_DEFAULT_LLM`. The studio's controllers turn
that error into a `MODEL_NOT_CONFIGURED` response code instead of a failed run. The
runtime does not consult this gate: its endpoint posture — inert placeholders, a failed
model call during the run rather than a startup error — is owned by the
[runtime-common README](../runtime/runtime-common/README.md) §Model endpoint (env-driven).

## The Gemini profiles

Two Spring profile resources ride on this module's classpath, so any app depending on it
can activate them:

| Profile | Wire | Per-role thinking |
|---|---|---|
| `gemini` | the native `embabel-agent-starter-google-genai` provider | yes — the only profile where thinking reaches the model |
| `gemini-openai` | the existing OpenAI-custom provider, no new starter | no — the OpenAI-compatible wire has no thinking bridge |

Both require `GEMINI_API_KEY`, and `EMBABEL_MODELS_DEFAULT_LLM` must name one of the
profile's roles.

## Who depends on it

- `studio` (compile scope): `StudioConfiguration` builds the bean through `detect`, and
  the controllers report the gate's error.
- The POCs: never through this artifact — the POC tree is frozen evidence and depends on
  no product module, so `poc-support` carries verbatim copies of these sources. The POC
  launchers are OpenAI-compatible only; they build the record through the four-argument
  constructor that keeps `OPENAI_CUSTOM`, so their call sites and the env-var names their
  errors name are unchanged.

## What this is not

- It is not where model calls happen — every model call under `modules/` goes through
  Embabel's `Ai` layer
  ([docs/architecture/model-layer.md](../../docs/architecture/model-layer.md)).
- It is not the runtime's endpoint configuration — the runtime holds no model call and
  carries its own posture, described above.
- It holds no endpoint URL, key or model name: nothing is hardcoded, so a boot elsewhere
  configures the same variables.

## Detail

- [docs/architecture/model-layer.md](../../docs/architecture/model-layer.md) §Provider
  detection — the detection order, and the rule that no production class opens its own
  connection to a model endpoint.
- [modules/studio/README.md](../studio/README.md) §Model endpoint (env-driven) — the full
  env-and-property table.
- [docs/architecture/modules.md](../../docs/architecture/modules.md) — where the module
  sits between builder, runtime and studio.
