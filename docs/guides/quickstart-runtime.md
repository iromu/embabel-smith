# Runtime quickstart

Boot the no-code runtime over an agent-spec source and run its exported goals — every served
surface, from the checkout or in the container images.

Mechanism: [`../architecture/runtime.md`](../architecture/runtime.md) (ingest, plan, the served
surfaces) and [`../architecture/trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md)
(what a tier gates); the images: [`../architecture/containers.md`](../architecture/containers.md).

The runtime compiles nothing: it ingests specs from a source, deploys their step definitions, plans
with GOAP and executes. A success has two stages, and this page reaches both:

1. **Served** — the source ingests and the deployment shows the spec's goals. No model call, no
   endpoint needed.
2. **Run** — an exported goal completes and carries its output. The first model call lands here.

## Prerequisites

| Need | Where it comes from |
| --- | --- |
| JDK 25 | root `pom.xml` sets `<java.version>25</java.version>` |
| Maven | `./mvnw` at the root; the `Makefile` prefers it and falls back to a system `mvn` |
| Docker with BuildKit | only Track B — the images compile the reactor inside the image |
| A model endpoint | the four env vars below. Nothing is baked into any artifact |

Point the run at any OpenAI-compatible backend — four variables, each doing one job:

| Variable | Purpose |
| --- | --- |
| `OPENAI_CUSTOM_BASE_URL` | OpenAI-compatible endpoint (LiteLLM, OpenAI, Ollama, …) |
| `OPENAI_CUSTOM_API_KEY` | API key |
| `OPENAI_CUSTOM_MODELS` | comma-separated model list exposed to the platform |
| `EMBABEL_MODELS_DEFAULT_LLM` | the model used for action bodies; must be one of the listed models |

```bash
export OPENAI_CUSTOM_BASE_URL=http://localhost:4000 OPENAI_CUSTOM_API_KEY=sk-... \
       OPENAI_CUSTOM_MODELS=my-model EMBABEL_MODELS_DEFAULT_LLM=my-model
```

The `make run-*` targets pass the environment through and do **not** read
`~/.config/env/llm.env` — only the `make test*` targets source that file. With nothing set, every
surface boots and the *run* fails at the first model call; that asymmetry is deliberate —
`application.yml` fills each variable with an inert placeholder (`http://127.0.0.1:9/v1`), so an
unconfigured endpoint surfaces as a failed run, not a startup error.

Track B adds a hardware ask: the native group compiles six GraalVM images on the workstation — the
heaviest peaks near 28 GiB of compiler RAM, past what a hosted runner carries — so CI builds only the
two JVM groups. The pom caps the compiler's heap at 14 GB via `-J-Xmx` (the Dockerfile overrides it
through `ARG NATIVE_IMAGE_HEAP`), and `docker/build-images.sh native` raises the cap to fit the machine.

## Track A — from the checkout

### Stage one spec as the source

`folder:` resolves the **children** of the directory it names, so point it at a directory that
*contains* specs, never at one spec. The checkout's own `agent-specs/` cannot serve a default-tier
run — the tier gate is source-wide and the catalog holds three specs that need the high tier (§Walk
the two tier paths) — so the first loop stages a single spec:

```bash
rm -rf /tmp/smith-src && mkdir -p /tmp/smith-src && cp -r agent-specs/explainer /tmp/smith-src/
```

No output on success. A builder's output works the same way: `folder:$PWD/built-specs` from the
[quickstart](quickstart.md)'s build loop is a valid source, and one spec in it means no tier
decision at all.

### Boot the A2A surface

```bash
EMBABEL_SMITH_SOURCE=folder:/tmp/smith-src make run-a2a
```

`make run-a2a` installs `modules/runtime/runtime-a2a` and its dependencies, then boots it with
`SERVER_PORT` defaulting to 18090 and `EMBABEL_SMITH_TRUST_TIER` to `standard`. There is no
executable jar to boot instead: the surface module is an application only as a compiled image, so
this — and the same `mvn -pl modules/runtime/runtime-a2a spring-boot:run` it runs underneath — is
the host boot. The terminal waits in the foreground; every check below runs from a second one.

### Check the source serves

```bash
curl -s http://127.0.0.1:18090/a2a/.well-known/agent.json
```

The agent card lists one skill per goal the source exports that the boot's tier can run. For the
staged `explainer` spec:

```json
{"skills": [{"id": "explainerComplete", "name": "explainerComplete",
             "description": "A complete explainer has been produced for the user"}]}
```

`curl -s http://127.0.0.1:18090/api/v1/platform-info` answers the platform's own introspection —
the models it can reach, the agents deployed so far. Both answer with no model endpoint configured;
a served source costs nothing to check.

### Run the exported goal

The goal and the planner travel in the request; everything else a run executes under is the boot's
environment.

```bash
curl -s -X POST http://127.0.0.1:18090/a2a -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"message/send","params":{"message":{"role":"user","kind":"message","messageId":"m-1","parts":[{"kind":"text","text":"Explain how a coffee machine works"}]},"metadata":{"goal":"explainerComplete"}}}'
```

A success is a `completed` task carrying the goal output as its artifact — the two-step explainer
run answers with prose of its own:

```json
{"result": {"kind": "task", "status": {"state": "completed"},
            "artifacts": [{"parts": [{"kind": "text",
              "text": "Ever wonder how your coffee machine brews a perfect cup? ..."}]}]}}
```

A failure is a `failed` task carrying the run's error in its status message. Omit `metadata.goal`
only when the source exports exactly one goal — which the staged source does.

### Open the browser surface

```bash
./mvnw -q install -DskipTests -DskipITs -pl modules/runtime/runtime-a2ui -am
EMBABEL_SMITH_SOURCE=folder:/tmp/smith-src ./mvnw -q -pl modules/runtime/runtime-a2ui spring-boot:run
```

The install line is what makes the module's dependencies resolvable to a single-module
`spring-boot:run` (which cannot be given `-am`), and the explicit source matters: the default
resolves against the forked JVM's working directory, which under `spring-boot:run` is the module's
own. The page is at `http://localhost:18029` — goal choice, run rendering, action dispatch — and
readiness answers without raising:

```bash
curl -s http://127.0.0.1:18029/api/status
```

```json
{"status": "UP", "source": "folder:/tmp/smith-src", "sourceReadable": true}
```

It is a local development surface: no authentication, no TLS. Anyone who can reach the port can
start a real run and pay for its model calls. The same warning covers the CopilotKit chat below.

### Open the terminal REPL

```bash
make run-cli
```

Builds the module's exec jar and opens a Spring Shell REPL in a real terminal — no web layer, no
port. Bare text routes itself to the goal that fits; `goals` lists only the goals this deployment
would accept — the shell cannot offer a goal whose run it would refuse — and
`run --goal <goal> --input <text>` executes one explicitly. The module's
[README](../../modules/runtime/runtime-cli/README.md) carries the full command surface.

### Open the full-screen TUI

```bash
make run-tui
```

The same goals in a Tamboui full-screen TUI: one chat view over a pinned composer, the source's
runnable goals offered through `/`, and the composer gating a goal that needs input until it is
filled. Both terminal surfaces drive JLine and carry `--enable-native-access=ALL-UNNAMED` on their
make lines; a real terminal is part of the prerequisite.

### Open the CopilotKit chat

```bash
./mvnw -q install -DskipTests -DskipITs -pl modules/runtime/runtime-copilotkit -am
EMBABEL_SMITH_SOURCE=folder:/tmp/smith-src ./mvnw -q -pl modules/runtime/runtime-copilotkit spring-boot:run
```

The chat is at `http://localhost:18030`. The install line is slower than the other surfaces':
`frontend-maven-plugin` downloads Node, runs `npm install` and bundles the Vue chat into the
process's static resources on the first pass. A run answers through the spec's presentation
declaration — a declaring spec answers with its widget beside the chat bubbles, a silent one with
the engine's text reply. [`quickstart-copilotkit.md`](quickstart-copilotkit.md) is this surface's
own page, with the chat's full first run.

### Serve the MS Teams surface

```bash
make run-msteams
```

Boots on 18031 with the same source and tier knobs. The local loop needs no tenant, no app
registration and no tunnel: with the surface up, the module's Playground script serves the
Microsoft 365 Agents Playground against the running endpoint, and a typed message becomes a run
answered as an Adaptive Card:

```bash
modules/runtime/runtime-msteams/scripts/dev-loop.sh
```

The greeting card fires on the conversation update that adds the bot, and echo mode waits out the
whole engine run — silence during a slow run is expected.

## Track B — in Docker

### Build the three images

```bash
make docker-build
```

The build context is the repository root, and `.dockerignore` there is what trims it. One
Dockerfile, one build stage, three targets — the second and third builds are mostly cache hits on
the first, because all targets share the stage. The reactor compiles *inside* the image, which is
the point: a clean checkout with no host `~/.m2` and no host Node produces a working artifact.
Expect tens of minutes cold and the 16 GB peak from the prerequisites; nothing the build does calls
a model.

### Check the images the way CI does

```bash
make docker-smoke
```

The same script `.github/workflows/docker.yml` runs, so a local pass and a CI pass mean one thing.
The studio answers `/api/status`, serves its SPA bundle at `/`, answers `/api/sources` with JSON
and 404s rather than SPA-fallbacks an unknown `/api` route; the runtime binary, booted as its own
container with the repository's specs mounted, answers `/api/v1/platform-info` and serves an agent
card that lists skills; the a2ui surface answers `/api/status` reporting the mounted source
readable. `STUDIO_PORT=`, `RUNTIME_PORT=` and `A2UI_PORT=` move the three off busy ports;
`RUNTIME_PORT=18092 docker/smoke.sh` is the same check with one port moved.

### Run the compose stack

```bash
docker compose -f docker/docker-compose.yml up -d
```

| Service | Image | Host port | Role |
| --- | --- | --- | --- |
| `studio` | studio | `EMBABEL_SMITH_STUDIO_PORT`, 8080 | the UI and its REST surface |
| `runtime` | runtime-a2a | `EMBABEL_SMITH_RUNTIME_PORT`, 18090 → container 8080 | the A2A surface and the platform's introspection |
| `a2ui` | runtime-a2ui | `EMBABEL_SMITH_A2UI_PORT`, 18029 → container 8080 | the browser surface over the runtime engine, in-process |
| `postgres` | `postgres:16` | — | optional, under the `storage` profile |

All three long-lived services take 90 seconds of start period before their healthchecks pass, and
the runtime service gets a 35 s stop grace so an accepted run finishes instead of being SIGKILLed.
Bringing the `storage` profile up does not point the studio at it — wiring the studio to that
service means naming `embabel-smith.studio.storage.url` yourself on the studio service.

The stack mounts the whole `agent-specs/` catalog into every surface, and the runtime service
defaults to `standard` tier — the gate is source-wide, so its runs are refused before any model
call while browsing and the cards are unaffected. Raise the tier when you mean runs
(`EMBABEL_SMITH_TRUST_TIER=high docker compose -f docker/docker-compose.yml up -d runtime`), or
mount a curated source instead — a curated source beats a broad tier.

The endpoint variables pass through valueless on purpose (Compose's pass-through form): export the
four vars in the shell before `up -d` and they reach the services. Do not "tidy" the compose file's
pass-through keys into `${VAR:-}` — an empty value binds over the image's inert placeholder and
the service crash-loops on `OpenAI Custom API key required` on a host that configured nothing.

### Check the containerized runtime serves

```bash
curl -s http://127.0.0.1:18090/a2a/.well-known/agent.json
```

The same card shape as Track A — one skill per goal the mounted source and the service's tier
allow. Note the split the whole-catalog mount produces at the default tier: the card filters per
spec and lists the standard-safe goals, while every run of the source is still refused (§If …
then …, first branch).

### Run a goal through the containerized runtime

With the endpoint exported before `up -d` and the service's tier raised, the Track A request is the
same request — the port is the only difference:

```bash
curl -s -X POST http://127.0.0.1:18090/a2a -H 'Content-Type: application/json' \
  -d '{"jsonrpc":"2.0","id":1,"method":"message/send","params":{"message":{"role":"user","kind":"message","messageId":"m-1","parts":[{"kind":"text","text":"Explain how a coffee machine works"}]},"metadata":{"goal":"explainerComplete"}}}'
```

A `.local` (mDNS) endpoint name does not resolve inside the container, and `--network host` does
not fix it — give the endpoint an IP address, or add an `extra_hosts` entry on the service.

### Run a surface image alone

```bash
docker run -d -p 18090:8080 -v /tmp/smith-src:/opt/smith/specs:ro \
  -e OPENAI_CUSTOM_BASE_URL -e OPENAI_CUSTOM_API_KEY -e OPENAI_CUSTOM_MODELS \
  -e EMBABEL_MODELS_DEFAULT_LLM \
  embabel-smith-runtime-a2a
```

The same valueless `-e` pass-through as Compose, and the Track A source staged at the image's
default mount point — `folder:` names a directory that CONTAINS specs, and the image's own
`EMBABEL_SMITH_SOURCE` already points at `/opt/smith/specs`. The a2ui image takes the same shape on
port 18029.

### What the container leg does not gate

- **No model call from the checks.** No endpoint and no key on a runner, and none of the paths
  these checks take consults one. A leg that does reach the model sends the placeholder as its
  credential and comes back `401: Incorrect API key provided`.
- **No publish from a pull request** — a `git:` publish always pushes, a shared-state action.
- **The Trivy scan reports and does not gate.**
- **`linux/amd64` only.** No SBOM, no attestation, no multi-architecture manifest.
- **Not the studio's Postgres path** — storage-unbound is the state tested.

The leg compiles the binaries itself, so it is also the container's native gate: reachability
metadata or AOT hints that go missing fail the build rather than the smoke.

## Deeper controls

### Walk the two tier paths

`agent-specs/arithmetic` declares `toolGroups: [math]` and nothing else. `math` registers from
upstream with no switch to set, so it is the cheapest look at the tier — and it needs the higher
tier, because the tier gates *permission*, not registration.

Stage a source holding that spec alone, so nothing else in the folder takes part in the gate:

```bash
rm -rf /tmp/arith-src && mkdir -p /tmp/arith-src && cp -r agent-specs/arithmetic /tmp/arith-src/
```

Boot at the default tier and send the same request shape with `"goal":"arithmeticAnswered"` and a
text part of `"17 plus 25"`:

```text
Run blocked by trust tier: agent specification 'arithmetic' declares tool group(s) [math] that require a higher
trust tier (granted: standard). Re-run with the higher tier to allow these steps.
```

Stop it and boot the same source with the tier raised, no tool property anywhere:

```bash
EMBABEL_SMITH_SOURCE=folder:/tmp/arith-src EMBABEL_SMITH_TRUST_TIER=HIGH \
  ./mvnw -q -pl modules/runtime/runtime-a2a spring-boot:run
```

That run achieves `arithmeticAnswered`, showing `calling tool math` then `multiply` alongside the
boot's `2 tool groups: file, math`.

The gate is scope-wide, not plan-wide: every ingested spec is checked, so a source containing one
`shell`-declaring definition refuses the run even when the requested goal never routes through it.
Over the whole catalog at the default tier the refusal names every violating spec at once:

```text
Run blocked by trust tier: agent specification 'arithmetic' declares tool group(s) [math] that require a higher
trust tier (granted: standard); agent specification 'auto-ontology' declares tool group(s) [auto-ontology] that
require a higher trust tier (granted: standard); agent specification 'shell-runner' declares tool group(s) [shell]
that require a higher trust tier (granted: standard). Re-run with the higher tier to allow these steps.
```

### Switch tool groups

Registration and permission are separate gates. These are properties of the boot, not of the
request:

| Property | Effect |
| --- | --- |
| `embabel-smith.tools.shell.enabled=true` | registers the `shell` group, which carries `runCommand` and nothing else |
| `embabel-smith.tools.coding.writes=true` | lets the coding group write |
| `embabel-smith.tools.file.enabled=false` | switches the `file` group off |
| `spring.ai.mcp.client.stdio.connections.<name>.command` | adds `browser_automation`, `github`, `maps`, `web` |

Pass them on the boot line — with `spring-boot:run`, as
`-Dspring-boot.run.jvmArguments="-Dembabel-smith.tools.shell.enabled=true"` — and raise the tier to
`high` as well when the spec declares `shell`: both gates have to agree.

A switch-off is not a refusal: with `file` disabled at the high tier a coding run still achieves
its goal, answering through the skill, and the only trace of the degradation is the boot line
`ours disabled by configuration [file]` and the answer's own payload.

## If … then …

- **A run ends `failed` with "Run blocked by trust tier … (granted: standard)"** — the gate checks
  every ingested spec, not the requested goal's, and the card filters per spec, so the card can
  list a goal whose run the source refuses. Stage a curated source or raise
  `EMBABEL_SMITH_TRUST_TIER` (§Walk the two tier paths).
- **`spec source '…' contains no agent specs`** — three causes: `folder:` named a spec rather than
  a directory of specs; a definition's `references:` name has no matching folder in the source
  root's `skills/`; or a spec has no `types/` directory. The message carries the source's own
  refusal, naming the spec and the rule that turned it away.
- **The run is slow and ends `failed` with a connection error** — no endpoint is configured. There
  is no configuration check to fail; the platform's retries are what makes it slow.
- **A service crash-loops on `OpenAI Custom API key required`** (Docker) — an endpoint variable was
  passed as *empty* rather than left unset. An empty value binds over the image's inert
  placeholder; the compose file's pass-through keys deliberately carry no value at all.
- **A model-backed leg dies on a DNS lookup** (Docker) — a `.local` endpoint name does not resolve
  inside the container. Give it an IP address, or add `extra_hosts` on the service.
- **A port is already taken** — the documented ports are 18090 (A2A), 18029 (browser surface),
  18030 (CopilotKit chat) and 18031 (MS Teams); 8080 is the studio's and is contested on developer
  machines. Everything else takes `SERVER_PORT`, and the compose services take their
  `EMBABEL_SMITH_*_PORT` knobs.
- **`tasks/list` answers `-32601 Method not found`** — protocol 0.3 has no such method. The A2A
  surface serves five operations: `message/send`, `message/stream`, `tasks/get`, `tasks/cancel`, plus
  the card.
- **`tasks/cancel` did not stop the run** — it never stops one. Runs are synchronous and the trace
  record is written after the run returns.
- **A step was offered nothing** — a `toolGroups` role the platform cannot resolve validates and
  deploys anyway. The boot prints `declares [x], registered nothing from [x: no tool group answers
  the role]` and the roles it does resolve.
- **`goal … not achieved (status=STUCK): unmet precondition(s)`** at zero model calls under
  `UTILITY` or `HYBRID` — that planner's one-step horizon cannot see a goal several typed hand-offs
  away. `GOAP` is the default for a reason.
- **`npm install` fails with exit 127 and `libatomic.so.1`** (image build) — the build stage needs
  the `libatomic1` package the downloaded Node binary is linked against.
- **The studio container exits with a `BuilderAgentSpecSurface` refusal** — `improveSource` refuses to
  run the loop without a checkout to rewrite. Set `EMBABEL_SMITH_SOURCE` (or
  `EMBABEL_SMITH_STUDIO_IMPROVE_SOURCE`) to a source URI.
- **A file write fails under a read-only root filesystem** (Docker) — all three images run as uid
  10001 and write under `/home/smith/.embabel-smith`; mount that path writable.

## Where to look next

| Task | Page |
| --- | --- |
| Turn a sentence into a spec | [`build-a-spec.md`](build-a-spec.md) |
| The repository's build and test loop | [`quickstart.md`](quickstart.md) |
| The first build in the browser UI | [`quickstart-studio.md`](quickstart-studio.md) |
| Drive the studio and its improvement loop | [`operate-the-studio.md`](operate-the-studio.md) |
| The CopilotKit chat's own first run | [`quickstart-copilotkit.md`](quickstart-copilotkit.md) |
| What the spec you run actually contains | [`../reference/spec-format.md`](../reference/spec-format.md) |
| How ingest, planning and the trace work | [`../architecture/runtime.md`](../architecture/runtime.md) |
| What a tier grants and what blocks a retired spec | [`../architecture/trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md) |
| Every surface's own detail | [`../../modules/runtime/README.md`](../../modules/runtime/README.md) |
