---
title: "Model endpoint and endpoint-gating"
type: "concept"
status: "active"
language: "default"
source_paths:
  - "modules/model-endpoints/src/main/java/org/iromu/embabel/smith/modelendpoints/ModelEndpointConfig.java"
  - "docs/architecture/modules.md"
  - "docs/architecture/model-layer.md"
  - "modules/studio/README.md"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/status/StatusController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/models/ModelsController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/run/RunController.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/config/StudioConfiguration.java"
  - "modules/studio/frontend/src/App.vue"
  - "modules/studio/frontend/src/workspace/model.ts"
  - "docs/architecture/builder.md"
  - "poc/poc-1-no-code-runtime/src/main/resources/application.yml"
  - "poc/poc-1-no-code-runtime/src/main/java/org/iromu/embabel/smith/runtime/NoCodeRuntime.java"
updated_at: "2026-12-30"
---

# Model endpoint and endpoint-gating

No model endpoint is hardcoded anywhere. A run is pointed at a model at run time through environment
variables, and which backend it talks to is **detected** from the environment rather than configured.
The settled wording of the detection order, the gate, and what enforces the model layer lives in
`docs/architecture/model-layer.md`; this page records what that means for code edited here.

## Detection order

`ModelEndpointConfig.detect(...)` (in `model-endpoints`) decides the provider once, from the six values a
run resolves: the three `OPENAI_CUSTOM_*` variables, `OPENAI_API_KEY`, `ANTHROPIC_API_KEY` and the default
LLM. First match wins — any one of the three `OPENAI_CUSTOM_*` set selects the OpenAI-compatible endpoint,
else `OPENAI_API_KEY` selects the bundled OpenAI catalog, else `ANTHROPIC_API_KEY` selects Anthropic's,
else the provider is `NONE` and a model-backed call is refused before it reaches a client. `provider()`
reports which won, so a machine holding more than one key uses the first of them.
`EMBABEL_MODELS_DEFAULT_LLM` names the model whichever way the provider was chosen: it is the configured
default the platform's `default-llm` role resolves to, so a role — never a position in a list — decides
which model answers.

```bash
export OPENAI_CUSTOM_BASE_URL=http://localhost:4000
export OPENAI_CUSTOM_API_KEY=sk-...
export OPENAI_CUSTOM_MODELS=my-model
export EMBABEL_MODELS_DEFAULT_LLM=my-model
```

The custom form feeds Embabel's `openai.custom` config, declared in each POC's `application.yml` as
`${OPENAI_CUSTOM_BASE_URL:}` etc. (the `:` means "empty default" — see
`poc/poc-1-no-code-runtime/src/main/resources/application.yml`). The two catalog providers need no model
list, since Embabel registers its own bundled catalog; their base URL comes from Embabel's defaults and
is overridable by `OPENAI_BASE_URL` / `ANTHROPIC_BASE_URL` (the full env-and-property table is
`modules/studio/README.md`). The POC launchers read the same bridge but are OpenAI-compatible
only.

## The "clear configuration error" contract

`isConfigured()` is `configError() == null`, and what it demands is **provider-relative**: each
`Provider` carries its own `requiredEnvVars()`, so `openai-custom` needs `baseUrl` + `apiKey` + `models`
while `openai` and `anthropic` need their single key plus `EMBABEL_MODELS_DEFAULT_LLM`. When nothing at
all is set the message names all three routes rather than guessing one; otherwise it names only the
variables the winning provider still lacks — a **clear message**, not an opaque model error.

Every POC launcher checks it in `run()` before doing anything else, so starting an endpoint-gated POC
without the variables fails fast (`poc/poc-1-no-code-runtime/.../NoCodeRuntime.java`, covered by
`ModelEndpointConfigTest`).

## In `modules/`: the gate only, never the model name

`modules/` classes hold `ModelEndpointConfig` for exactly two reasons: asking **whether** a model-backed
call can run (`isConfigured()` / `configError()`, which is how the REST endpoints produce the structured
`MODEL_NOT_CONFIGURED` response) and, in `status/StatusController.java`, reporting the configured default
LLM for the UI's readiness chip. Nothing in `modules/` picks a model to call — the platform's configuration
selects it, which is what makes per-role model choices possible at all. The deleted raw callers used to
do `models.split(",")[0]` themselves. See [[model-calls-go-through-ai]].

The studio's Settings rail carries that per-role choice into the UI: a **Model layer** group where the
operator picks the LLM role in use — the eight-name work-kind vocabulary of the [[llm-role-ontology]]
(`fast`, `reasoning`, `critic`, `planner`, `router`, `ranker`, `extractor`, `guard`; `MODEL_ROLES`,
`workspace/model.ts:198`) — and each run request carries the chosen role, which the platform resolves.
The role is configuration, never a model name picked in `modules/`; the run pane pins a role or a
model, both empty by default with free text, and the step inspector edits each step's own
role/model/temperature ([[embabel-smith-studio-web]]).

Two places do look at *which* provider won: `config/StudioConfiguration.java`, which builds the bean
with `detect(...)` (`StudioConfiguration.java:97`), and `models/ModelsController.java`, which offers
the endpoint's own model list for `OPENAI_CUSTOM` but Embabel's resolved list for the catalog
providers. Each `modules/` module's
`application.yml` binds the key variables to a placeholder default (`sk-embabel-smith-no-endpoint`; the studio's
is `sk-studio-no-endpoint`) — Embabel's provider starters refuse to boot without a key at all, so the
placeholder lets a module start and fail at the gate rather than at context startup.

The POC launchers differ: several build their own OpenAI-compatible HTTP caller, because that raw arm is
what POC 24 and POC 25 are measuring. Deliberate — the guard tests are `modules/`-only.

## The measured ceiling

Whether an endpoint exists is configuration; what it can service is measured, and the numbers are on the
record in `docs/architecture/builder.md`. Builder live runs die on Embabel's 60-second interaction ceiling, not on
a builder setting: the recorded runs end on `LLM call for interaction action:surveyBlueprint timed out
after 60,000ms`, and the two runs given a ninety-minute budget each stopped itself at about 53 minutes —
inside its own cap, so `docs/architecture/builder.md` states that **no value of `EMBABEL_SMITH_PARITY_TIMEOUT` is the
binding constraint** (that variable is the parity script's own wall-clock cap, 2700 s by default in
`examples/parity-agentic.sh`). Throughput behind it is measured, not assumed: roughly **2.96 tokens/s**
on a contended probe, against 8.5–30.7 tokens/s at quieter hours — so a spec-sized answer needs several
times the 60 s the platform allows, and ten retries do not change the arithmetic. Throughput moves; the
60 s does not. The clock belongs to the interaction, not to its last call, so a step that spends part of
it on tool round-trips has less left for its own drafting call.

## Offline vs. endpoint-gated

This is the project's central split:

- **Offline** (always runs in CI, through `make build` and `make test` — see [[build-tooling]]):
  format round-trip, validation, the builder's validate/write steps, the eval scoring/composite, the
  spec-format surface, planner resolution, type mapping, step-spec assembly. Pure Java, testable
  without a model.
- **Endpoint-gated** (requires a live endpoint): anything that actually calls the LLM — the builder's
  `compileFromDescription`, the runtime's goal run, the NL-compile, the eval invocation, the full
  build→run loop.

In `modules/` the marker is the JUnit `live` tag — excluded by the build's default `test.excludedGroups`,
selected only by `make test-live` — and in the POCs it is the launcher's endpoint check. Which of them were
actually run is recorded in `docs/research/04-poc-run-results.md` (kept here as history; `docs/research/`
is not a wiki source), and the commands that reproduce them were carried by
`docs/guides/rerun-a-poc.md`, deleted at HEAD — the per-POC commands are orphaned rather than re-homed,
with the POC reactor mechanics (`-Ppoc`, the freeze) in `docs/architecture/modules.md` and each POC
module's README the surviving per-module guide. See [[what-is-embabel-smith]] and
[[getting-started]].
