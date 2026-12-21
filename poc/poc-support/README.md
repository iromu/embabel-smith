# poc-support

Copies of the product sources the frozen POCs compile against, repackaged to the layout the POCs
import — the product has moved beneath them (the spec format lives under `smith.specformat` in the
product, under `smith.common` here). The POC tree is frozen
evidence and depends on no product module: the enforcer rule `ban-product-dependencies` in
[`../pom.xml`](../pom.xml) bans smith product artifacts inside the POC tree, and its mirror
`ban-poc-dependencies` in [`../../modules/pom.xml`](../../modules/pom.xml) keeps `poc-*`
artifacts out of the product. Everything the POCs compile against from the reactor — the spec
format, the trace SPI, the model endpoint, the builder packages POC 27's gate reuses, the
runtime packages POC 28 serves — therefore lives here as a copy, packages and prompt resources
included, so the evidence keeps building even as the product modules move beneath it.

## What it provides

The package groups abbreviate `org.iromu.embabel.smith.*`.

| Package group | What it carries |
|---|---|
| `smith/common/*` | The spec format: `AgentSpec` / `AgentsPack` models, YAML and pack-file IO, validators, sample specs |
| `smith/builder/*` | Builder core (spec and pack generators, prompt callers), eval (invoker factories, scorer), improve (gate chain, candidate store, lifecycle transitions), lifecycle stamping, publish, security scanning, skill generation |
| `smith/runtime/*` | `AgentSpecRunService` and its core (planner resolver, step-spec assembly, run reporting), plus the JSONL trace store and recorder |
| `smith/trace`, `smith/modelendpoints`, `smith/specsource`, `smith/skill/script` | The trace SPI (`TraceRecord` / `TraceStore`), model endpoint config, folder/git spec sources, the GraalJS skill-script engine |
| `src/main/resources/prompts/*.jinja` | The builder's prompt templates, rendered through Jinjava |

The dependency closure pulls in the Embabel agent starters (base, openai, openai-custom,
anthropic), the `spec` and `skills` vendor modules, GraalVM polyglot and `js`, Jackson (databind, YAML,
JSR-310) and Jinjava. Some POCs assemble their platform entirely through these copies — POC 27, for instance, declares
no starter of its own.

## Who depends on it

POCs 1 through 11, 13 through 16, 18, 21, 22, 24, 25, 27 and 28 — every POC that compiles
against smith product code. POC 27's gate judges candidates built from the copied builder
packages; POC 28 serves the copied `AgentSpecRunService` and trace types.

Full run evidence: [`../../docs/research/04-poc-run-results.md`](../../docs/research/04-poc-run-results.md).
