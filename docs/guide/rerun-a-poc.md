# Re-run a POC

Reproduce a POC's numbers with its launcher.

Mechanism: [`../architecture/modules.md`](../architecture/modules.md) — why the POC reactor is behind a
profile and what the freeze means. Results and verdicts:
[`../research/04-poc-run-results.md`](../research/04-poc-run-results.md).

## Prerequisites

Build the modules once, with the POC reactor:

```bash
mvn -Ppoc install -DskipTests
```

**Every `mvn -pl poc/…` command below needs `-Ppoc`.** The POC reactor sits behind the `poc` profile and
is off by default, and Maven can only select a module that is in the reactor. On a `make` target the
equivalent is `POC=1`.

The endpoint-gated launchers need the model env:

```bash
export OPENAI_CUSTOM_BASE_URL=<base-url>
export OPENAI_CUSTOM_API_KEY=<key>
export OPENAI_CUSTOM_MODELS=<model>
export EMBABEL_MODELS_DEFAULT_LLM=<model>
```

Per-run inputs go in as **environment variables, not `-D` properties**: `spring-boot:run` forks the app
with the module directory as its working directory and does not forward Maven's `-D` properties, so
`-Dbuilder.*` would silently fall back to defaults. Spring's relaxed binding maps `builder.x` to
`BUILDER_X`.

## The full loop

```bash
./run-loop.sh "A spec that explains a topic in plain language and posts it as a background message" \
              "Explain how a coffee machine works"

PLANNER=UTILITY BUILDER_OUTPUT_DIR=./built-specs ./run-loop.sh
```

Both arguments have defaults. `PLANNER` defaults to `GOAP`; `BUILDER_OUTPUT_DIR` to `$PWD/built-specs`,
absolute by default so the built pack is found regardless of the forked app's working directory.

## Offline launchers (no endpoint)

```bash
mvn -Ppoc -pl poc/poc-8-retrieval exec:java                 # retrieval / shadowing
mvn -Ppoc -pl poc/poc-11-progressive-disclosure exec:java   # progressive-disclosure stress test
mvn -Ppoc -pl poc/poc-12-semantic-retrieval exec:java       # semantic retrieval at scale
mvn -Ppoc -pl poc/poc-14-composer exec:java                 # spec Composer (canvas + composite export)
mvn -Ppoc -pl poc/poc-21-agent-spec-security exec:java      # install-time spec security scanning
mvn -Ppoc -pl poc/poc-26-graaljs-skill-scripts spring-boot:run
mvn -Ppoc -pl poc/poc-27-recursive-self-improvement spring-boot:run \
  -Dspring-boot.run.main-class=org.iromu.embabel.smith.selfimprove.innerloop.InnerLoopMain
```

POC 26's sections 1–5 print before Spring starts, so they need no endpoint; section 6 — the model calling
the script through the tool loop — uses the env vars above.

POC 27 has five `main` classes, so `-Dspring-boot.run.main-class` is mandatory there. The inner loop above
is free and deterministic, and its sections 1–4 print before Spring starts. The other two legs —
`baseline.BaselineProcess`, which declares 18 paid calls before making them, and
`outerloop.OuterLoopProcess` — use the env vars above, and the outer one refuses to start until both
recorded baseline artifacts say there is headroom.

## Local-model and Docker gated

```bash
hf download gravitee-io/gliner4j-gliner2-base-v1 \
  --include "*.json" "onnx_quantized/classifier_full.onnx" \
  --local-dir poc/poc-17-gliner-retrieval/models/gliner2-base-v1     # one-time, ~253 MB
mvn -Ppoc -pl poc/poc-17-gliner-retrieval exec:java

hf download iromu/Qwen3-0.6B-openjev --include "*.gguf" \
  --local-dir poc/poc-19-small-llm-selector/models                   # one-time, ~380 MB
mvn -Ppoc -pl poc/poc-19-small-llm-selector spring-boot:run

hf download Xenova/all-MiniLM-L6-v2 \
  --include "tokenizer.json" "config.json" "onnx/model_quantized.onnx" \
  --local-dir poc/poc-20-semantic-embedding/models/all-MiniLM-L6-v2  # one-time, ~23 MB
mvn -Ppoc -pl poc/poc-20-semantic-embedding exec:java
```

POC 17 and 20 print a clear missing-model error and exit non-zero without their download. POC 19's 0.6B
decision model is served in a llama.cpp container that Spring Boot Dev Services starts and stops with
the app from the module's `compose.yml`, on port 18081; without the download or without Docker the
launcher errors.

## Endpoint-gated launchers

```bash
# no-code runtime over an input
BUILDER_PACK_DIR="$PWD/agent-specs/explainer" \
BUILDER_INPUT="Explain how a coffee machine works" BUILDER_PLANNER=GOAP \
    mvn -Ppoc -pl poc/poc-1-no-code-runtime spring-boot:run

# NL-compile a description into a draft
BUILDER_DESCRIPTION="An agent spec that explains a topic in plain language and posts it as a background message" \
    mvn -Ppoc -pl poc/poc-2-nl-compile spring-boot:run

# build a validated spec from a description (absolute output dir makes the pack findable)
BUILDER_DESCRIPTION="An agent spec that explains a topic in plain language and posts it as a background message" \
BUILDER_OUTPUT_DIR="$PWD/built-specs" \
    mvn -Ppoc -pl poc/poc-3-builder-agent spring-boot:run

# resolve and run the exported goal on demand
BUILDER_PACK_DIR="$PWD/agent-specs/explainer" BUILDER_INPUT="Explain how a coffee machine works" \
    mvn -Ppoc -pl poc/poc-4-agent-spec-format spring-boot:run

# score a spec over its tasks (5 runs by default; BUILDER_EVAL_RUNS=1 scores once)
BUILDER_PACK_DIR="$PWD/agent-specs/explainer" \
    mvn -Ppoc -pl poc/poc-5-eval spring-boot:run

# chain two independent specs via GOAP
BUILDER_PACK_DIRS="$PWD/agent-specs/compose-extract,$PWD/agent-specs/compose-explain" \
BUILDER_TARGET_GOAL=explainerDone BUILDER_INPUT="Explain how a coffee machine works" \
    mvn -Ppoc -pl poc/poc-6-agent-spec-composition spring-boot:run

# CLI invocation over a pack
BUILDER_PACK_DIR="$PWD/agent-specs/shell-runner" \
BUILDER_INPUT="Run the command: uname -s, and report the result" \
    mvn -Ppoc -pl poc/poc-7-runtime-adapter spring-boot:run

mvn -Ppoc -pl poc/poc-9-quality-refinement spring-boot:run       # eval-guided refinement
mvn -Ppoc -pl poc/poc-10-trust-tiers spring-boot:run             # trust tiers + guardrail demo
mvn -Ppoc -pl poc/poc-18-agent-spec-lifecycle spring-boot:run    # lifecycle / drift detection

# remote / MCP invocation over Streamable HTTP — pick a free port
SERVER_PORT=18080 BUILDER_MCP_URL="http://localhost:18080" \
BUILDER_TOPIC="how a coffee machine works" \
    mvn -Ppoc -pl poc/poc-13-remote-mcp spring-boot:run
```

## Web-launcher POCs

```bash
SERVER_PORT=18080 mvn -Ppoc -pl poc/poc-15-composer-ui spring-boot:run
# → open http://localhost:18080/  (drag specs onto the canvas, connect ports, Export)
# the author / eval-refine / curate panes also need the OPENAI_CUSTOM_* endpoint env vars
```

POC 16's launcher boots the platform, starts a deterministic sidecar on port 18090 and runs a GOAP plan
that executes the sidecar's action over HTTP — the plan is deterministic, so the endpoint is only needed
for platform boot. It shares 18090 with the A2A surface, so running both at once needs one moved.

```bash
BUILDER_INPUT="Explain how a remote worker pool runs a task" \
    mvn -Ppoc -pl poc/poc-16-remote-action spring-boot:run
# → "formulated plan: remoteDigest" → "RestAction - Sending request to remote action … /api/v1/actions/execute"
#   → the sidecar returns the digest → "goal … achieved in PT0.127S"
```

## Run the POC 14 exported composite

`exec:java` writes the composite to `target/composed/compose-composite`; point the no-code runtime at it
(endpoint-gated):

```bash
BUILDER_PACK_DIR="$PWD/poc/poc-14-composer/target/composed/compose-composite" \
BUILDER_INPUT="Explain how a coffee machine works" \
    mvn -Ppoc -pl poc/poc-1-no-code-runtime spring-boot:run
```

## Env and port overrides

| Variable | Where |
| --- | --- |
| `PLANNER` | `run-loop.sh` — `GOAP` (default) or `UTILITY` |
| `BUILDER_OUTPUT_DIR` | `run-loop.sh` and POC 3 — default `$PWD/built-specs` |
| `BUILDER_PACK_DIR` / `BUILDER_PACK_DIRS` | the packs a run ingests; plural for composition |
| `BUILDER_INPUT` / `BUILDER_DESCRIPTION` / `BUILDER_PLANNER` | the run's input, description, planner |
| `BUILDER_TARGET_GOAL` | which goal to plan to, when several are exported |
| `BUILDER_EVAL_RUNS` | POC 5 — scoring repetitions, default 5 |
| `BUILDER_MCP_URL` / `BUILDER_TOPIC` | POC 13's client |
| `SERVER_PORT` | the web launchers — 8080 is taken on this machine, so 18080 is the documented choice |
| `EMBABEL_SMITH_AGENT_SOURCE` | the A2A surface's source, not a POC launcher's — see [`run-a-pack.md`](run-a-pack.md) |

## If … then …

- **`Could not locate the built agent spec (expected under …)`** — `BUILDER_OUTPUT_DIR` was relative and
  the forked app's working directory differs from the repository root. Use an absolute path.
- **Maven says the module is not in the reactor** — `-Ppoc` is missing from that command.
- **POC 17, 19 or 20 exits with a missing-model error** — the one-time download for that module has not
  been run. POC 19 also needs Docker.
- **A launcher starts and then fails at the model** — the four endpoint variables are unset or the
  endpoint is unreachable. POC 4's format surface is offline; its goal run is not.
