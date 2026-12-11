# Run a pack

Boot the no-code runtime over a spec source and run one of its exported goals.

Mechanism: [`../architecture/runtime.md`](../architecture/runtime.md) (ingest, plan, served surface,
A2A deviations) and [`../architecture/trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md)
(what a tier gates).

## Prerequisites

- A model endpoint for anything that reaches the model: `OPENAI_CUSTOM_BASE_URL`,
  `OPENAI_CUSTOM_API_KEY`, `OPENAI_CUSTOM_MODELS`, `EMBABEL_MODELS_DEFAULT_LLM`. The runtime applies no
  endpoint gate — with nothing set it boots and the *run* fails.
- A spec source: `folder:<path>` or `git:<url>[@ref]`. `folder:` resolves the **children** of the
  directory it names, so point it at a directory that *contains* packs, never at one pack.
- Each pack needs a `types/` directory, even an empty one.

## Boot

From the checkout, in the foreground:

```bash
make run-a2a                     # SERVER_PORT= EMBABEL_SMITH_AGENT_SOURCE= EMBABEL_SMITH_TRUST_TIER= are overridable
```

`make run-a2a` installs `modules/runtime/embabel-smith-runtime-a2a` and its dependencies, then boots it with
`EMBABEL_SMITH_AGENT_SOURCE` defaulting to this checkout's `agent-specs/`, `EMBABEL_SMITH_TRUST_TIER`
to `standard` and `SERVER_PORT` to 18090. There is no executable jar to boot instead: the surface
module is an application only as a compiled image, so `make run-a2a` — and the same
`mvn -pl modules/runtime/embabel-smith-runtime-a2a spring-boot:run` it runs underneath — is the host boot.

## Check it serves

```bash
curl -s http://127.0.0.1:18090/api/v1/platform-info
curl -s http://127.0.0.1:18090/a2a/.well-known/agent.json
```

The agent card lists one skill per goal the configured source exports, minus the goals whose pack the
configured tier cannot run. Both answer with no model endpoint configured.

## Run an exported goal

The goal and the planner travel in the request; everything else a run executes under is the boot's
environment.

```bash
curl -s -X POST http://127.0.0.1:18090/a2a -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"message/send","params":{"message":{"role":"user","kind":"message","messageId":"m-1","parts":[{"kind":"text","text":"Explain how a coffee machine works"}]},"metadata":{"goal":"explainerComplete"}}}'
```

Omit `goal` only when the source exports exactly one goal. A success is a `COMPLETED` task carrying the
goal output as an artifact; a failure is a `FAILED` task carrying the run's error in its status message.

## The two tier paths

`agent-specs/arithmetic` declares `toolGroups: [math]` and nothing else. `math` registers from upstream
with no switch to set, so it is the cheapest look at the tier — and it needs the higher tier, because
the tier gates *permission*, not registration.

Stage a source holding that pack alone, so nothing else in the folder takes part in the gate:

```bash
rm -rf /tmp/arith-src && mkdir -p /tmp/arith-src && cp -r agent-specs/arithmetic /tmp/arith-src/
```

Boot at the default tier and send the same request:

```bash
EMBABEL_SMITH_AGENT_SOURCE=folder:/tmp/arith-src \
  mvn -q -pl modules/runtime/embabel-smith-runtime-a2a spring-boot:run &
```

```
Run blocked by trust tier: pack 'arithmetic' declares tool group(s) [math] that require a higher
trust tier (granted: standard). Re-run with the higher tier to allow these steps.
```

Stop it and boot the same source with the tier raised, no tool property anywhere:

```bash
EMBABEL_SMITH_AGENT_SOURCE=folder:/tmp/arith-src EMBABEL_SMITH_TRUST_TIER=HIGH \
  mvn -q -pl modules/runtime/embabel-smith-runtime-a2a spring-boot:run &
```

That run achieves `arithmeticAnswered`, showing `calling tool math` then `multiply` alongside the boot's
`2 tool groups: file, math`.

The gate is scope-wide, not plan-wide: every ingested pack is checked, so a source containing one
`shell`-declaring definition refuses the run even when the requested goal never routes through it.
Pointing `EMBABEL_SMITH_AGENT_SOURCE` at this repository's whole `agent-specs/` is therefore a refusal at the
default tier, because it contains `shell-runner`.

## Tool switches

Registration and permission are separate gates. These are properties of the boot, not of the request:

| Property | Effect |
| --- | --- |
| `embabel-smith.tools.shell.enabled=true` | registers the `shell` group, which carries `runCommand` and nothing else |
| `embabel-smith.tools.coding.writes=true` | lets the coding group write |
| `embabel-smith.tools.file.enabled=false` | switches the `file` group off |
| `spring.ai.mcp.client.stdio.connections.<name>.command` | adds `browser_automation`, `github`, `maps`, `web` |

Pass them on the boot line — with `spring-boot:run`, as
`-Dspring-boot.run.jvmArguments="-Dembabel-smith.tools.shell.enabled=true"` — and raise
the tier to `high` as well when the pack declares `shell` — both gates have to agree.

A switch-off is not a refusal: with `file` disabled at the high tier the run still achieved
`codebaseMapped`, answering through the skill, and the only trace of the degradation is the boot line
`ours disabled by configuration [file]` and the answer's own payload.

## Model endpoint

| Variable | Purpose |
| --- | --- |
| `OPENAI_CUSTOM_BASE_URL` | OpenAI-compatible endpoint (LiteLLM, OpenAI, Ollama, …) |
| `OPENAI_CUSTOM_API_KEY` | API key |
| `OPENAI_CUSTOM_MODELS` | comma-separated model list exposed to the platform |
| `EMBABEL_MODELS_DEFAULT_LLM` | the model used for action bodies; must be one of the listed models |

`application.yml` fills each with an inert placeholder when the variable is unset
(`http://127.0.0.1:9/v1`, key `sk-embabel-smith-no-endpoint`), so an unconfigured endpoint surfaces as a failed
run, not as a startup error.

## If … then …

- **`spec source '…' contains no agent specs`** — three causes: `folder:` named a pack rather than a
  directory of packs; a definition's `references:` name has no matching folder in the source root's
  `skills/`; or a pack has no `types/` directory. The message now carries the source's own refusal,
  naming the pack and the rule that turned it away.
- **The run is slow and ends `FAILED` with a connection error** — no endpoint is configured. There is
  no configuration check to fail; the platform's retries are what makes it slow.
- **`Method tasks/list is not supported`** — protocol 0.3 has no such method. The surface serves five
  operations: `message/send`, `message/stream`, `tasks/get`, `tasks/cancel`, plus the card.
- **`tasks/cancel` did not stop the run** — it never stops one. Runs are synchronous and the trace
  record is written after the run returns.
- **A step was offered nothing** — a `toolGroups` role the platform cannot resolve validates and deploys
  anyway. The run prints `declares [x], registered nothing from [x: no tool group answers the role]` and
  the roles it does resolve.
- **`goal … not achieved (status=STUCK): unmet precondition(s)`** at zero model calls under `UTILITY`
  or `HYBRID` — that planner's one-step horizon cannot see a goal several typed hand-offs away. `GOAP`
  is the default for a reason.
