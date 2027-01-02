# Containers

The six image-bearing modules — studio, runtime-a2a, runtime-a2ui, admin-server, runtime-copilotkit and runtime-msteams, named after their artifact IDs — ship as **three groups**, told apart by a tag suffix and built by different tools. The pipeline builds and publishes them; a workstation builds and pushes any of them.

| group | tag suffix | what it is | built by |
| --- | --- | --- | --- |
| **native** | `-native` | a GraalVM native image: the module compiled to a binary, no JVM in it | the per-module Dockerfiles on the shared toolchain base — **workstation only**, because the heaviest module peaks near 28 GiB of compiler RAM and no hosted runner carries it |
| **jre-wolfi** | `-jre-wolfi` | a JVM on a wolfi base, shipped as the module's `-exec.jar` | `docker/jre-wolfi.Dockerfile`, one generic Dockerfile for all six |
| **jre-noble** | `-jre-noble` | a JVM built by Paketo/Spring Boot buildpacks | `pack build` against the `-exec.jar` |

Every group produces the same six surfaces; the group is how the image is packaged and where it is built, not what it serves.

| file | what it is |
| --- | --- |
| `build-images.sh` | the workstation script: builds one or all three groups and optionally pushes them to GHCR and Docker Hub. `make docker-native`, `make docker-wolfi`, `make docker-buildpacks` and `make docker-all` wrap it |
| `build-base.Dockerfile` | the native group's shared toolchain base: the GraalVM native-image compiler and the build tools the analysis shells out to, and no project code |
| `studio.Dockerfile`, `runtime-a2a.Dockerfile`, `runtime-a2ui.Dockerfile`, `admin-server.Dockerfile`, `runtime-copilotkit.Dockerfile`, `runtime-msteams.Dockerfile` | the native group: one thin Dockerfile per image, compiling that one module on the base — the reactor's `-am` pulls its dependencies and nothing else — then packaging the binary into a minimal wolfi image |
| `jre-wolfi.Dockerfile` | the jre-wolfi group: one generic Dockerfile that packages a staged `-exec.jar` onto a wolfi base with the headless JRE |
| `docker-compose.yml` | the six surfaces as services, Postgres optional |
| `docker-compose-infra.yml` | the developer Postgres the studio's `local` profile auto-starts (predates this directory's other files) |
| `smoke.sh` | the check the native and jre-wolfi groups follow, runnable by hand: boots all six images and asks each for its surface |

The build-context filter is `.dockerignore` at the repository root, not in this directory.

## Quick start

One script builds any group on this machine — `make docker-native`, `make docker-wolfi`,
`make docker-buildpacks` and `make docker-all` wrap it:

```bash
docker/build-images.sh wolfi --smoke     # the six jre-wolfi images, then the surface check over them
docker/build-images.sh buildpacks        # the six jre-noble images via pack
docker/build-images.sh native            # the six native images — hours; GraalVM compiles each module
docker/build-images.sh all --push        # all three groups, then tag and push to GHCR and Docker Hub
```

Nothing reaches a registry unless `--push` says so. A push needs `DOCKERHUB_USERNAME` set and both
registries logged in — `docker login ghcr.io` and `docker login`. `VERSION=`, `NATIVE_HEAP=`,
`BUILDER=` and `SMOKE=1` pass through the make wrappers.

One image by hand — the script's steps, made visible (wolfi shown; native and buildpacks are the
same shape against their own Dockerfiles):

```bash
./mvnw package -DskipTests -pl modules/studio -am
mkdir -p docker/.staging && cp modules/studio/target/studio-*-exec.jar docker/.staging/app
docker build -f docker/jre-wolfi.Dockerfile -t embabel-smith-studio:jre-wolfi .
docker run -p 8080:8080 embabel-smith-studio:jre-wolfi          # http://localhost:8080
```

The native group starts `FROM` a shared GraalVM toolchain base — `make docker-base` builds it once,
and `build-images.sh native` builds it itself if it is absent.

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
  embabel-smith-studio:jre-wolfi
```

Same variables as the host run, same meaning — on any group. The native and wolfi images bake
`SERVER_PORT=8080` and `EMBABEL_SMITH_SOURCE=folder:/opt/smith/specs`, so the mount above is the
only wiring a run needs. A jre-noble image bakes nothing: it takes the port and the spec source from
the environment at run time, so a bp run also passes `-e SERVER_PORT=8080` and
`-e EMBABEL_SMITH_SOURCE=folder:/specs` with its specs mounted there.

## The runtime-a2a surface

The runtime-a2a image is the product's served surface: `bin/runtime-a2a` boots a servlet host,
serves `POST /a2a` and the platform's introspection endpoints, and stays up. It takes no run
arguments — its source, tier and port come from its environment. A run is a `message/send` posted
to its `/a2a`, over the engine of `modules/runtime/runtime-common`, which the module runs
in-process.

```bash
docker build -f docker/runtime-a2a.Dockerfile -t embabel-smith-runtime-a2a:native .
docker run -d -p 18090:8080 \
  -v "$PWD/agent-specs:/opt/smith/specs:ro" \
  embabel-smith-runtime-a2a:native
curl http://127.0.0.1:18090/a2a/.well-known/agent.json
```

The image carries an empty source directory and names it as the default; mounting the repository's
specs over it is the normal way to give it something to serve. `folder:` names a directory that
CONTAINS specs, so the mount above is one level above any spec. A run needs a model endpoint —
`OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`, `OPENAI_CUSTOM_MODELS` and
`EMBABEL_MODELS_DEFAULT_LLM`, nothing baked into the image — and the SERVICE's environment is what
decides, not a caller's. The agent card advertises only the goals a run under the granted tier can
reach, so a card is also the tier's verdict.

One of the repository's specs, `agent-specs/shell-runner`, declares the `shell` tool group. The
trust gate checks every spec in a source rather than only the steps a plan selects, so a source
containing it refuses at the `standard` tier with

```text
Run blocked by trust tier: agent specification 'shell-runner' declares tool group(s) [shell]
that require a higher trust tier (granted: standard). Re-run with the higher tier to allow
these steps.
```

That refusal happens before any model call and is the gate doing its job. The image's default
tier is `high`, which admits the spec — with a caveat measured rather than assumed: a `high` tier
over a source that contains `shell-runner` lets the planner reach for
that spec's `runCli` step while planning an unrelated goal, because the step's output type is one
the planner is short of. A source of the specs you mean to run beats a broad tier.

## The runtime-a2ui surface

The runtime-a2ui image is the browser surface over the same engine, running it in-process:
`bin/runtime-a2ui` serves a page that renders a run of any installed spec. Like the studio it
needs nothing to boot — `/api/status` answers 200 with or without a model endpoint and names
whether the configured spec source reads — and only a run needs the endpoint the runtime's needs.

```bash
docker build -f docker/runtime-a2ui.Dockerfile -t embabel-smith-runtime-a2ui:native .
docker run -d -p 18029:8080 \
  -v "$PWD/agent-specs:/opt/smith/specs:ro" \
  embabel-smith-runtime-a2ui:native               # http://localhost:18029
```

`EMBABEL_SMITH_SOURCE` names the spec source and `EMBABEL_SMITH_TRUST_TIER` the tier
every run executes under; the tier defaults to HIGH because the gate is source-wide — a source
holding the `shell-runner` spec blocks every run in it at standard.

## The admin-server surface

The admin-server image is the fleet's admin surface — the runtime registry, the run board and the
dashboard, served as a web app at `/`. It runs no engine: no spec source, no model endpoint, no
keys — so it boots with nothing configured and answers `GET /api/admin/runtimes`, an empty list
until a runtime registers with it.

```bash
docker build -f docker/admin-server.Dockerfile -t embabel-smith-admin-server:native .
docker run -d -p 18091:8080 embabel-smith-admin-server:native   # http://localhost:18091
```

The fleet it shows is whatever runtimes push to it: point each runtime's `admin-client` at this
surface's address and its runs appear on the board.

## The runtime-copilotkit surface

The runtime-copilotkit image is the CopilotKit chat surface over the same engine, running it
in-process: the binary serves a chat page and the CopilotKit protocol endpoints. Like the studio
and the a2ui surface it needs nothing to boot — `GET /api/copilotkit/info` answers the handshake
with no model endpoint, and `GET /api/greeting` the surface's greeting — and only a run needs the
endpoint the runtime's needs.

```bash
docker build -f docker/runtime-copilotkit.Dockerfile -t embabel-smith-runtime-copilotkit:native .
docker run -d -p 18030:8080 \
  -v "$PWD/agent-specs:/opt/smith/specs:ro" \
  embabel-smith-runtime-copilotkit:native           # http://localhost:18030
```

`EMBABEL_SMITH_SOURCE` and `EMBABEL_SMITH_TRUST_TIER` mean what they mean on the runtime surfaces.

## The runtime-msteams surface

The runtime-msteams image is the Bot Framework messaging surface over the same engine: one
`POST /api/messages` endpoint that answers a Teams activity with the engine's reply, as text or as
an Adaptive Card. It has no GET route and no page — the healthcheck, like the smoke test's, POSTs
the `conversationUpdate` activity that earns the disclosure greeting, which answers 200 with no
model call.

```bash
docker build -f docker/runtime-msteams.Dockerfile -t embabel-smith-runtime-msteams:native .
docker run -d -p 18031:8080 \
  -v "$PWD/agent-specs:/opt/smith/specs:ro" \
  embabel-smith-runtime-msteams:native
curl -X POST -H 'Content-Type: application/json' \
  -d '{"type":"conversationUpdate","recipient":{"id":"smith","name":"Smith"},"membersAdded":[{"id":"smith","name":"Smith"}]}' \
  http://127.0.0.1:18031/api/messages
```

The echo delivery is the local loop — what the Agents Playground and the emulator read. A real
Teams channel needs `EMBABEL_SMITH_MSTEAMS_DELIVERY=connector` and the bot's app id and secret,
and `EMBABEL_SMITH_MSTEAMS_AUTH_ENABLED=true` to verify the signed activity tokens.

## Compose

Compose builds the **native** group from the per-module Dockerfiles and tags each `:local` — a
developer convenience for running the six surfaces on one machine, not the release path. Each
Dockerfile compiles on the shared GraalVM toolchain base, which `make docker-base` builds locally or
the build pulls from GHCR. The release groups are what `build-images.sh` builds and pushes.

```bash
docker compose -f docker/docker-compose.yml up -d                # all six surfaces
docker compose -f docker/docker-compose.yml up -d studio         # just the UI
docker compose -f docker/docker-compose.yml --profile storage up -d     # + Postgres
```

The long-lived services are the six surfaces: the studio; the runtime — the runtime-a2a image run
as a service, with its own published host port and a healthcheck on `GET /api/v1/platform-info`;
the A2UI surface, healthchecked on its own `GET /api/status`; the admin-server, healthchecked on
`GET /api/admin/runtimes`; the CopilotKit chat surface, healthchecked on `GET
/api/copilotkit/info`; and the MS Teams messaging surface, healthchecked on the POST that earns its
greeting. The studio works with storage unbound, so Postgres is a profile and not a requirement.
`EMBABEL_SMITH_STUDIO_PORT`, `EMBABEL_SMITH_RUNTIME_PORT`, `EMBABEL_SMITH_A2UI_PORT`,
`EMBABEL_SMITH_ADMIN_PORT`, `EMBABEL_SMITH_COPILOTKIT_PORT` and `EMBABEL_SMITH_MSTEAMS_PORT` move
the published ports when any is taken.

## Variables

| variable | image | meaning |
| --- | --- | --- |
| `SERVER_PORT` | all images | the port each binds inside its own container; the published host side is `EMBABEL_SMITH_STUDIO_PORT` (8080), `EMBABEL_SMITH_RUNTIME_PORT` (18090), `EMBABEL_SMITH_A2UI_PORT` (18029), `EMBABEL_SMITH_ADMIN_PORT` (18091), `EMBABEL_SMITH_COPILOTKIT_PORT` (18030) and `EMBABEL_SMITH_MSTEAMS_PORT` (18031) |
| `EMBABEL_SMITH_SOURCE` | runtime-a2ui, runtime-copilotkit, runtime-msteams | the spec source the surface runs — a directory that *contains* spec directories |
| `EMBABEL_SMITH_TRUST_TIER` | runtime-a2ui, runtime-copilotkit, runtime-msteams | `high` (the surfaces' own default), because the gate is source-wide: a source holding a `shell` spec blocks every run in it at standard |
| `EMBABEL_SMITH_SOURCE` | studio | comma-separated `folder:<path>` / `git:<url>[#ref]` sources the panes offer |
| `EMBABEL_SMITH_STUDIO_IMPROVE_SOURCE` | studio | the source the improvement loop watches (defaults to the first of `EMBABEL_SMITH_SOURCE`) |
| `EMBABEL_SMITH_TRACE_DIR` | studio, runtime-a2a, runtime-copilotkit, runtime-msteams | where the JSONL trace store lives; the served runs of every engine-bearing surface write there too |
| `OPENAI_CUSTOM_BASE_URL` `_API_KEY` `_MODELS` | all images | an OpenAI-compatible endpoint |
| `EMBABEL_MODELS_DEFAULT_LLM` | all images | which of those models is the default |
| `ANTHROPIC_API_KEY`, `OPENAI_API_KEY`, `GEMINI_API_KEY` | all images | direct providers; nothing is baked into any image |
| `EMBABEL_SMITH_STUDIO_PORT` `EMBABEL_SMITH_RUNTIME_PORT` `EMBABEL_SMITH_A2UI_PORT` `EMBABEL_SMITH_ADMIN_PORT` `EMBABEL_SMITH_COPILOTKIT_PORT` `EMBABEL_SMITH_MSTEAMS_PORT` | compose | the host ports the six surfaces publish (8080, 18090, 18029, 18091, 18030 and 18031) |
| `EMBABEL_SMITH_SOURCE` | runtime-a2a | the spec source a run reads — a directory that *contains* spec directories. Under Compose it belongs to the runtime service's environment, since that is the process that ingests the source |
| `EMBABEL_SMITH_TRUST_TIER` | runtime-a2a | `high` (default) or `standard`. On the runtime service it is the deployment's answer rather than a field of the request; `standard` is the setting that refuses a source containing a `shell` spec |
| `EMBABEL_SMITH_MSTEAMS_DELIVERY` | runtime-msteams | `echo` (the local loop, the reply rides the HTTP response) or `connector` (a real Teams channel, the reply travels through the Bot Framework connector) |
| `EMBABEL_SMITH_MSTEAMS_APP_ID` `_APP_SECRET` | runtime-msteams | the bot's Microsoft App ID and secret, for the connector's service token; empty for the echo loop |
| `EMBABEL_SMITH_MSTEAMS_AUTH_ENABLED` | runtime-msteams | `false` by default — the Playground's mock activities carry no token; `true` verifies the signed activity tokens |
| `SPRING_PROFILES_ACTIVE` | studio, runtime-a2a, runtime-a2ui, admin-server, runtime-copilotkit | defaults to `container`, a profile with no config file — see below. runtime-msteams names no default `local` profile, so it sets none |

All images run as uid 10001 and write under `/home/smith/.embabel-smith` (traces, storage settings, git
source cache). A read-only root filesystem needs that path mounted writable.

`SPRING_PROFILES_ACTIVE` deserves a note. The studio's, admin-server's and CopilotKit surface's
*default* profile is `local`, and the studio's `application-local.sample.yaml` turns on
`spring.docker.compose` against the repo-relative path `./docker/docker-compose-infra.yml`. That
path does not exist in an image, and a container starting a container is not what anyone wants, so
those images default to a profile name that has no config file anywhere in the repository.
runtime-msteams names no default `local` profile, so it sets none. Override it and you own the
consequences.

## How these images run

The three groups are two run models: the **native** group runs a compiled binary with no JVM in the
image, and the **jre-wolfi** and **jre-noble** groups run the module's `-exec.jar` on a JVM. Same six
surfaces, same environment contract, two ways to start them.

### native — a GraalVM binary, no JVM

Every program a native image starts is a GraalVM native image: `/opt/smith/bin/studio`,
`/opt/smith/bin/runtime-a2a`, `/opt/smith/bin/runtime-a2ui`, `/opt/smith/bin/admin-server`,
`/opt/smith/bin/runtime-copilotkit` and `/opt/smith/bin/runtime-msteams`. There is no JVM in the
image — no `java`, no `CLASSPATH`, no `JAVA_OPTS` — so the entrypoint execs the binary rather than
assembling a command line around one, and it becomes PID 1 so `docker stop` reaches it with SIGTERM.
The memory knob is the container's own limit: a native program sizes its heap from the cgroup, and a
`-XX:` flag handed to it as a program argument is an argument it does not understand. Startup costs
milliseconds rather than a JVM boot; the healthchecks still wait, because the Embabel platform scans
packages and builds its decision registry before the context is ready.

### jre-wolfi and jre-noble — the `-exec.jar` on a JVM

Every image-bearing module is packaged with `repackage` under `<classifier>exec</classifier>`, so
`mvn package` leaves each module with both the plain library jar and a `-exec.jar` that boots on its
own. That one jar is what the two JVM groups ship:

```bash
mvn -DskipTests package -pl modules/studio
java -jar modules/studio/target/studio-0.1.0-SNAPSHOT-exec.jar
```

The program reads no run arguments, so `java -jar` starts a web application that serves until
something stops it. The two groups package that jar differently:

- **jre-wolfi** copies it to `/opt/smith/app.jar` on a wolfi base carrying the headless JRE, and the
  entrypoint assembles `exec java $JAVA_OPTS -jar /opt/smith/app.jar`. The image bakes the same
  environment the native images set — `SERVER_PORT=8080`, `SPRING_PROFILES_ACTIVE=container`,
  `EMBABEL_SMITH_SOURCE=folder:/opt/smith/specs` — so a run needs only the model endpoint and a specs
  mount. `JAVA_OPTS` is the memory knob here: `-e JAVA_OPTS=-Xmx512m` reaches the JVM, and unset it is
  empty, so the JVM sizes its heap from the container's cgroup limit.
- **jre-noble** is built by `pack` from the same jar, and the result is a standard buildpacks image:
  nothing is baked, so it takes its port and spec source from the environment at run time. A run
  passes `-e SERVER_PORT=8080` and `-e EMBABEL_SMITH_SOURCE=folder:/specs` with the specs mounted
  there; without `SERVER_PORT` the module binds the port its `application.yml` names — msteams, for
  one, binds 18031.

A repackaged jar's classes sit under `BOOT-INF/classes` where a normal classpath cannot see them, so
these images run the jar as an application, not as a library. A run comes afterwards — a `message/send`
posted to the runtime's `/a2a`, a chat message, a Teams activity — or, in a process that embeds the
module, a call into `AgentSpecRunService`.

Two consequences worth knowing, both native-group specifics:

- The studio's, admin-server's and CopilotKit surface's frontends are built *inside* the native
  image. `frontend-maven-plugin` downloads Node and runs `npm install` and `npm run build` (no
  `npm update` — package-lock.json is the source of truth); Vite writes the bundle into
  `src/main/resources/static`, which is gitignored. The JVM groups have no Node stage: the `-exec.jar`
  they ship was built by a host Maven pass that already ran the frontend, bundle included. The native
  stage needs network, and the build stage needs `libatomic1` or the downloaded Node binary fails with
  exit 127. The npm stage is bound to `generate-resources` so the bundle is in `target/classes` before
  the image is compiled, and it then has to be registered into the binary: a native image carries
  resources as a flat registered set with no directory entries, so an asset the build did not register
  is missing from a surface that otherwise boots and answers its API. See the 404 entry below.
- A property flipped at run time selects between beans the image was compiled with and cannot add one
  it was built without, because Spring's AOT pass decides `@ConditionalOnProperty` during the compile.
  `docs/architecture/containers.md` has the packaging detail, including the traps that come with
  compiling six binaries in one build stage.

## CI

`.github/workflows/docker.yml` runs on a `v*` tag alone (plus `workflow_dispatch`), and builds the two
JVM groups. **native is not a CI job**: the heaviest module peaks near 28 GiB of compiler RAM and no
hosted runner carries it, so a workstation builds it with `docker/build-images.sh native`.

Two jobs, each a six-module matrix (`max-parallel: 2`, `fail-fast: false`):

- **wolfi** — builds the module's `-exec.jar` with one Maven pass (`-am` resolves the dependencies in
  the reactor), stages it at `docker/.staging/app`, builds it with `docker/jre-wolfi.Dockerfile`,
  smoke-tests it with `docker/smoke.sh` narrowed by `SMOKE_ONLY`, scans it with Trivy, and pushes.
- **buildpacks** — builds the same `-exec.jar`, stages it alone in a scratch directory, runs
  `pack build` against the pinned builder, boot-checks that the image binds its port, scans it, and
  pushes. A buildpacks image takes its config from the environment, so the boot-check passes
  `SERVER_PORT` and a specs mount rather than relying on anything baked.

Each entry publishes to `ghcr.io/<owner>/embabel-smith-<module>` and Docker Hub's
`docker.io/<username>/embabel-smith-<module>`, tagged `<version>-<suffix>`,
`<major>.<minor>-<suffix>` and the moving `<suffix>` (`-jre-wolfi` or `-jre-noble`). A tag carrying a
`-` — a pre-release, like a smoke tag — builds and verifies both groups but skips the push, keeping
both registries clean while a change is being proven; only a tag without a `-` publishes. The Docker
Hub leg needs the `DOCKERHUB_USERNAME` and `DOCKERHUB_TOKEN` repository secrets — a Docker Hub account
access token — and the run fails before the build without them. There are no branch or pull-request
triggers, so the container leg runs only at release time. The smoke test makes no model call, so the
model-backed legs are not covered there — those stay with the `@Tag("live")` tests and `examples/`.
The builder binary is not in the image matrix; `binary.yml` compiles it on the host.

## Troubleshooting

**The model-backed legs fail on a DNS lookup.** A container resolves names with its own resolver, so
an endpoint given as a `.local` name — mDNS, served on a host by `nss-mdns` and Avahi, neither of
which the image carries — does not resolve inside it, and the run dies in the HTTP client
with an OkHttp `Dns.lookup` stack rather than at the model. The same applies to an alias that only
exists in the host's `/etc/hosts`.

`--network host` does **not** fix a `.local` name: shared networking still leaves the container
without an mDNS resolver. What works is telling the container the address directly:

```bash
docker run --add-host spark.local:192.168.1.197 ... embabel-smith-runtime-a2a
```

Under Compose it is the same statement as an `extra_hosts` entry on the service that needs it, which
`docker-compose.yml` has commented in place for exactly this reason. An endpoint given as an IP
address, or as a name in real DNS, needs neither. This is why the CI smoke test makes no model call
at all.

**The studio boots and then exits with a `BuilderAgentSpecSurface` refusal.** That is
`improveSource` refusing to run the self-improvement loop without a checkout of this repository to
rewrite, which an image never has. The image's default `EMBABEL_SMITH_SOURCE` takes that branch; if
you cleared it to an empty value, set it (or `EMBABEL_SMITH_STUDIO_IMPROVE_SOURCE`) to any source URI and the
studio starts.

**The studio serves the UI but 404s at `/`.** The frontend is built inside the image, not stored in
git, and the binary has to be compiled with the bundle registered into it: a native image carries its
resources as a flat named set rather than as directories, so an asset that reached `target/classes` and
was not registered is simply absent. Two checks stand between that state and a shipped image — the
build boots the studio binary and waits for it to answer `/api/status`, and `docker/smoke.sh` asks the
running container for `/`. If the state ships anyway, the Vite step in the studio image build
(`docker/studio.Dockerfile`) stopped doing its job.

**`npm install` fails with exit 127** and `libatomic.so.1` in the message — the build stage installs
the `libatomic1` package the downloaded Node binary is linked against.

## Checking a build

```bash
docker/smoke.sh                       # STUDIO_IMAGE / RUNTIME_IMAGE / A2UI_IMAGE / ADMIN_IMAGE / COPILOTKIT_IMAGE / MSTEAMS_IMAGE override the :local defaults
SMOKE_ONLY=studio docker/smoke.sh     # smoke one surface only — what each CI matrix entry does; empty runs all six
STUDIO_PORT=18080 docker/smoke.sh     # when 8080 is taken
ADMIN_PORT=18096 docker/smoke.sh      # the host port the admin surface is published on
```

It asserts that the studio answers `/api/status`, serves the SPA bundle at `/`, answers
`/api/sources` with JSON, and returns 404 rather than the SPA fallback for an unknown `/api` route;
that the runtime binary, booted as its own container with the repository's specs mounted, answers
`/api/v1/platform-info` and serves an agent card that lists skills, with a control request to a path
nothing registers answering 404; that the a2ui surface answers `/api/status` reporting a readable
source and serves its page at `/`; that admin-server answers
`/api/admin/runtimes` with JSON and serves its SPA; that the CopilotKit surface answers
`/api/copilotkit/info` with a mode and `/api/greeting` with text and serves its page; and that the
messaging surface answers the POST that earns its greeting, returns 405 to a GET on the POST-only
path and 404 to an unknown route. The runtime group is the one that can
only be made against an image: a JVM test evaluates the same conditions at startup and can be green
while the compiled binary answers 405. Logs print on failure, because a Spring boot failure sits in
the middle of them, not at the end.
