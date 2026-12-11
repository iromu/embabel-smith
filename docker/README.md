# Containers

Three images from one Maven build, and the pipeline that builds, proves and publishes them.

| file | what it is |
| --- | --- |
| `Dockerfile` | one build stage, three product targets: `studio`, `runner` and `a2ui` |
| `embabel-smith-runner.sh` | the runner's entrypoint — the part that accepts agents and skills |
| `docker-compose.yml` | the studio, the runtime and the A2UI surface as services, the runner as a one-shot proof, Postgres optional |
| `docker-compose-infra.yml` | the developer Postgres the studio's `local` profile auto-starts (predates this directory's other files) |
| `smoke.sh` | the check CI runs, runnable by hand: boots the studio and the runtime binary, probes the runner |

The build-context filter is `.dockerignore` at the repository root, not in this directory.

## Quick start

```bash
docker build -f docker/Dockerfile --target studio -t embabel-smith-studio .
docker run -p 8080:8080 embabel-smith-studio        # http://localhost:8080
```

The studio needs nothing to serve. It boots with no model endpoint and no keys — its
`application.yml` feeds inert placeholders — and reports which models it can reach at
`/api/status`. Model-backed panes stay unavailable until you pass an endpoint:

```bash
docker run -p 8080:8080 \
  -e OPENAI_CUSTOM_BASE_URL=http://your-host:4000/v1 \
  -e OPENAI_CUSTOM_API_KEY=sk-... \
  -e OPENAI_CUSTOM_MODELS=my-model \
  -e EMBABEL_MODELS_DEFAULT_LLM=my-model \
  -v "$PWD/agent-specs:/opt/smith/specs:ro" \
  -e EMBABEL_SMITH_STUDIO_SOURCES=folder:/opt/smith/specs \
  embabel-smith-studio
```

Same variables as the host run, same meaning. `make help` lists the non-container entry points.

## The sample runner

The runner image is the proof that the pieces fit: it carries the product's own two programs and a
sample of the repository's own artifacts, and answers a request with both kinds of pack in front
of it. One of the two programs is a service rather than a command — `bin/runtime` boots a servlet
host, serves the A2A surface, and waits — so the image's agents leg asks it over HTTP instead of
invoking it. Under Compose that service is up beside the one-shot job; run standalone with
`docker run`, the agents leg names the URL it asked and fails there, which is the honest shape of a
proof that needs a peer.

```bash
docker build -f docker/Dockerfile --target runner -t embabel-smith-runner .
docker run --rm embabel-smith-runner probe          # what it can see; no model call
docker run --rm -e OPENAI_CUSTOM_BASE_URL=... -e OPENAI_CUSTOM_API_KEY=... \
  -e OPENAI_CUSTOM_MODELS=... -e EMBABEL_MODELS_DEFAULT_LLM=... \
  embabel-smith-runner                              # both legs, then a verdict
```

`probe` prints the agent-spec source and the skill directory it can see, and whether a model
endpoint is configured. It is the only mode that needs neither an endpoint nor a running peer,
which is why it is what CI runs.

Modes: `prove` (default), `agents [INPUT]`, `skill [REQUEST]`, `probe`, `run` — which starts the
runtime binary as a service and forwards nothing, because it takes no run arguments — and
pass-through for `skill-run`, `build` and `blueprint`. `docker run --rm <image> help` prints
the list.

What it runs is not a container-only harness. `agents` is a `message/send` posted to
`$EMBABEL_SMITH_RUNTIME_URL/a2a` — the request a caller on the host makes of
`modules/runtime/embabel-smith-runtime-a2a`, whose deploy-the-specs-in-a-source, plan-a-GOAP-chain-over-their-types,
execute half of the product lives behind that endpoint, over the engine of `modules/runtime/embabel-smith-runtime-common`
— and `skill` is `embabel-smith skill-run` from
`modules/builder/embabel-smith-builder`, which attaches a published skill folder's tools to one request.

The baked sample is one agent pack (`agent-specs/explainer`) and the builder's own shipped skill
(`modules/builder/embabel-smith-builder/src/main/resources/skills/`). One pack in the source means the served run
resolves its single exported goal with no `goal` in the request's metadata, so the default needs no
arguments; `EMBABEL_SMITH_AGENT_GOAL` is what puts one there when the source exports several. The repo's
other packs mount in the same way:

```bash
docker run --rm -v "$PWD/agent-specs:/opt/smith/specs:ro" \
  -e EMBABEL_SMITH_AGENT_SOURCE=folder:/opt/smith/specs \
  -e EMBABEL_SMITH_RUNTIME_URL=http://127.0.0.1:18090 ... embabel-smith-runner agents
```

`EMBABEL_SMITH_RUNTIME_URL` is the runtime service the agents leg asks, and standalone there is none, so it
names one you started yourself — `make run-a2a` serves this checkout's `agent-specs/` on 18090. Under
Compose the default is `http://runtime:8080`, the service on the container network.

One of those packs, `agent-specs/shell-runner`, declares the `shell` tool group. The trust gate
checks every pack in a source rather than only the steps a plan selects, so a source containing it
refuses at the default `standard` tier with

```text
Run blocked by trust tier: pack 'shell-runner' declares tool group(s) [shell]
that require a higher trust tier (granted: standard). Re-run with the higher tier to allow
these steps.
```

That refusal happens before any model call and is the gate doing its job. `EMBABEL_SMITH_TRUST_TIER=high`
is the answer when you mean it — with a caveat measured rather than assumed: granting it over a
source that contains `shell-runner` lets the planner reach for that pack's `runCli` step while
planning an unrelated goal, because the step's output type is one the planner is short of. A source
of the packs you mean to run beats a broad tier.

## Compose

```bash
docker compose -f docker/docker-compose.yml up -d                # studio on :8080, runtime on :18090, surface on :18029
docker compose -f docker/docker-compose.yml up -d studio         # just the UI
docker compose -f docker/docker-compose.yml --profile demo up --abort-on-container-exit
docker compose -f docker/docker-compose.yml --profile storage up -d     # + Postgres
```

The long-lived services are the studio, the runtime — the same `bin/runtime` the runner image carries,
run as itself, with its own published host port and a healthcheck on `GET /api/v1/platform-info` —
and the A2UI surface, the `bin/a2ui` binary serving the browser surface over the same engine it runs
in-process, with a healthcheck on its own `GET /api/status`. `demo` runs the runner as a one-shot job
against the same `agent-specs/` the UI is browsing, and it asks that `runtime` service to run the goal
rather than forking a process, which is why it waits on the service's health check. The studio works
with storage unbound, so Postgres is a profile and not a requirement. `EMBABEL_SMITH_STUDIO_PORT`,
`EMBABEL_SMITH_RUNTIME_PORT` and `EMBABEL_SMITH_A2UI_PORT` move the published ports when any is taken.

## Variables

| variable | image | meaning |
| --- | --- | --- |
| `SERVER_PORT` | studio, runtime, a2ui | the port each binds inside its own container; the published host side is `EMBABEL_SMITH_STUDIO_PORT` (8080), `EMBABEL_SMITH_RUNTIME_PORT` (18090) and `EMBABEL_SMITH_A2UI_PORT` (18029) |
| `EMBABEL_SMITH_A2UI_SOURCE` | a2ui | the spec source the surface runs — a directory that *contains* pack directories, named the way `EMBABEL_SMITH_AGENT_SOURCE` names one |
| `EMBABEL_SMITH_A2UI_TRUST_TIER` | a2ui | `high` (the surface's own default), because the gate is source-wide: a source holding a `shell` pack blocks every run in it at standard |
| `EMBABEL_SMITH_STUDIO_SOURCES` | studio | comma-separated `folder:<path>` / `git:<url>[@ref]` sources the panes offer |
| `EMBABEL_SMITH_STUDIO_IMPROVE_SOURCE` | studio | the source the improvement loop watches (defaults to the first of `sources`) |
| `EMBABEL_SMITH_STUDIO_TRACE_DIR` | studio | where the JSONL trace store lives |
| `EMBABEL_SMITH_TRACE_DIR` | runtime | the same for the runtime service, whose served runs write there |
| `OPENAI_CUSTOM_BASE_URL` `_API_KEY` `_MODELS` | all images | an OpenAI-compatible endpoint |
| `EMBABEL_MODELS_DEFAULT_LLM` | all images | which of those models is the default |
| `ANTHROPIC_API_KEY`, `OPENAI_API_KEY`, `GEMINI_API_KEY` | all images | direct providers; nothing is baked into any image |
| `EMBABEL_SMITH_STUDIO_PORT` `EMBABEL_SMITH_RUNTIME_PORT` `EMBABEL_SMITH_A2UI_PORT` | compose | the host ports the studio, the runtime and the surface publish (8080, 18090 and 18029) |
| `EMBABEL_SMITH_AGENT_SOURCE` | runner, runtime | the spec source a run reads — a directory that *contains* pack directories. Under Compose it belongs to the runtime service's environment, since that is the process that ingests the source |
| `EMBABEL_SMITH_AGENT_GOAL` | runner | which goal to run; empty means the source's single exported goal. It travels as `goal` in the request's metadata rather than as an argument |
| `EMBABEL_SMITH_AGENT_INPUT` | runner | the text bound to `UserInput`; it becomes the `message/send` text |
| `EMBABEL_SMITH_RUNTIME_URL` | runner | where the `agents` leg posts — `http://runtime:8080` under Compose, or a runtime you started yourself |
| `EMBABEL_SMITH_SKILL_DIR` | runner | a published skill directory: one folder per skill |
| `EMBABEL_SMITH_SKILL_REQUEST` | runner | the request `skill` answers |
| `EMBABEL_SMITH_TRUST_TIER` | runner, runtime | `standard` (default) or `high`. On the runtime service it is the deployment's answer rather than a field of the request, so a source containing a `shell` pack needs it set there |
| `SPRING_PROFILES_ACTIVE` | all images | defaults to `container`, a profile with no config file — see below |

All images run as uid 10001 and write under `/home/smith/.embabel-smith` (traces, storage settings, git
source cache). A read-only root filesystem needs that path mounted writable.

`SPRING_PROFILES_ACTIVE` deserves a note. The studio's *default* profile is `local`, and
`application-local.sample.yaml` turns on `spring.docker.compose` against the repo-relative path
`./docker/docker-compose-infra.yml`. That path does not exist in an image, and a container
starting a container is not what anyone wants, so all three images default to a profile name that has
no config file anywhere in the repository. Override it and you own the consequences.

## How these images run

Every program an image starts is a GraalVM native image: `/opt/smith/bin/studio`, on the runner
`/opt/smith/bin/runtime` and `/opt/smith/bin/builder`, and on the a2ui surface
`/opt/smith/bin/a2ui`. There is no JVM in any image — no `java`, no
`CLASSPATH`, no `JAVA_OPTS` — so an entrypoint execs a binary rather than assembling a command line
around one. The memory knob is the container's own limit: a native program sizes its heap from the
cgroup, and a `-XX:` flag handed to it as a program argument is an argument it does not understand,
which is why the runner's entrypoint dropped that machinery rather than translating it. Startup costs
milliseconds rather than a JVM boot; the studio's healthcheck still waits, because the Embabel platform
scans packages and builds its decision registry before the context is ready.

The modules still build jars, and two of them are how you would run one on a host.
`modules/embabel-smith-studio` and `modules/runtime/embabel-smith-runtime-cli` are packaged with `repackage` under
`<classifier>exec</classifier>`, so `mvn package` leaves each module with both the plain jar and a
`-exec.jar` that boots on its own:

```bash
mvn -DskipTests package -pl modules/embabel-smith-studio
java -jar modules/embabel-smith-studio/target/embabel-smith-studio-0.1.0-SNAPSHOT-exec.jar
```

That is a host command, and it is the whole of it: the program reads no run arguments, so `java -jar`
starts a web application that serves until something stops it. The served surface has no jar to run:
`embabel-smith-runtime-a2a` is a library and a native image, so on a host it boots from source with
`make run-a2a`, and the image runs the module's native `embabel-smith-runtime-a2a` binary, staged as
`/opt/smith/bin/runtime`. The run comes afterwards — a `message/send` posted to its `/a2a`, or, in a
process that embeds the module, a call into `AgentSpecRunService`. Nothing in either image reads an
`-exec.jar`, and a repackaged jar's classes sit under `BOOT-INF/classes` where a normal classpath
cannot see them.

Three consequences worth knowing:

- The studio's frontend is built *inside* the image. `frontend-maven-plugin` downloads Node 26 and
  runs `npm install`, `npm update` and `npm run build`; Vite writes the bundle into
  `src/main/resources/static`, which is gitignored. That stage needs network, and the build stage needs
  `libatomic1` or the downloaded Node binary fails with exit 127. The npm stage is bound to
  `generate-resources` so the bundle is in `target/classes` before the image is compiled, and it then
  has to be registered into the binary: a native image carries resources as a flat registered set with
  no directory entries, so an asset the build did not register is missing from a studio that otherwise
  boots and answers its API. See the 404 entry below.
- The runner's two legs stay separate programs. Both modules ship an `application.yml` at their
  classpath root, so one merged artifact would let one silently answer for the other.
- A property flipped at run time selects between beans the image was compiled with and cannot add one
  it was built without, because Spring's AOT pass decides `@ConditionalOnProperty` during the compile.
  `docs/architecture/containers.md` has the packaging detail, including the traps that come with compiling three
  binaries in one build stage.

## CI

`.github/workflows/docker.yml` builds the studio and runner targets, runs `docker/smoke.sh`, scans
the images and publishes to `ghcr.io/<owner>/embabel-smith-{studio,runner}` on a push to the default
branch or a `v*` tag. Pull requests build and smoke-test but never publish. The workflow does not
build or publish the `a2ui` target yet — the Dockerfile builds and boots it inside the build stage,
but the publish matrix and `smoke.sh` still name only the two older images. The smoke test makes no
model call, so the model-backed legs are not covered there — those stay with the `@Tag("live")`
tests and `examples/`.

## Troubleshooting

**The model-backed legs fail on a DNS lookup.** A container resolves names with its own resolver, so
an endpoint given as a `.local` name — mDNS, served on a host by `nss-mdns` and Avahi, neither of
which the image carries — does not resolve inside it, and the run dies in the HTTP client
with an OkHttp `Dns.lookup` stack rather than at the model. The same applies to an alias that only
exists in the host's `/etc/hosts`.

`--network host` does **not** fix a `.local` name: shared networking still leaves the container
without an mDNS resolver. What works is telling the container the address directly:

```bash
docker run --add-host spark.local:192.168.1.197 ... embabel-smith-runner
```

Under Compose it is the same statement as an `extra_hosts` entry on the `demo` service, which is
commented in `docker-compose.yml` for exactly this reason. An endpoint given as an IP address, or as
a name in real DNS, needs neither. This is why the CI smoke test makes no model call at all.

**The studio boots and then exits with a `BuilderPackSurface` refusal.** That is
`improveSource` refusing to run the self-improvement loop without a checkout of this repository to
rewrite, which an image never has. The image's default `EMBABEL_SMITH_STUDIO_SOURCES` takes that branch; if
you cleared it to an empty value, set it (or `EMBABEL_SMITH_STUDIO_IMPROVE_SOURCE`) to any source URI and the
studio starts.

**The studio serves the UI but 404s at `/`.** The frontend is built inside the image, not stored in
git, and the binary has to be compiled with the bundle registered into it: a native image carries its
resources as a flat named set rather than as directories, so an asset that reached `target/classes` and
was not registered is simply absent. Two checks stand between that state and a shipped image — the
build boots the studio binary and waits for it to answer `/api/status`, and `docker/smoke.sh` asks the
running container for `/`. If the state ships anyway, the Vite step in `docker/Dockerfile` stopped
doing its job.

**`npm install` fails with exit 127** and `libatomic.so.1` in the message — the build stage installs
the `libatomic1` package the downloaded Node binary is linked against.

## Checking a build

```bash
docker/smoke.sh                       # STUDIO_IMAGE / RUNNER_IMAGE override the :local defaults
STUDIO_PORT=18080 docker/smoke.sh     # when 8080 is taken
RUNTIME_PORT=18092 docker/smoke.sh    # the host port the runtime is published on; the container
                                     # binds 8080, which the script passes as SERVER_PORT
```

It asserts that the studio answers `/api/status`, serves the SPA bundle at `/`, answers
`/api/sources` with JSON, and returns 404 rather than the SPA fallback for an unknown `/api` route;
that the runner's `probe` sees both an agent-spec source and a skill directory; and that the runtime
binary, booted from the runner image as its own container, answers `/api/v1/platform-info` and serves
an agent card that lists skills, with a control request to a path nothing registers answering 404. That
last group is the one that can only be made against an image: a JVM test evaluates the same conditions
at startup and can be green while the compiled binary answers 405. Studio logs print on failure, because
a Spring boot failure sits in the middle of them, not at the end.
