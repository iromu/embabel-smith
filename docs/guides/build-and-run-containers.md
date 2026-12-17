# Build and run the containers

Build the images, check them the way CI checks them, and run the compose stack.

Mechanism: [`../architecture/containers.md`](../architecture/containers.md) — one Maven build making
three binaries, the packaging traps, the profile all three images set, the container leg.

## Prerequisites

- Docker with BuildKit. The reactor compiles *inside* the image, which is the point.
- Disk and memory: the native compiles in one build stage peak past a 16 GB runner, which is why the
  Dockerfile carries `ARG NATIVE_IMAGE_OPTIONS=-J-Xmx14g` and the CI job adds a 6 GB swapfile.
- A model endpoint only for the runs you drive yourself. Nothing the checks do calls a model.

## Build

```bash
make docker-build          # the three targets, from docker/Dockerfile
```

or directly — the second build is mostly cache hits on the first, because all targets share one build
stage:

```bash
docker build -f docker/Dockerfile --target studio -t embabel-smith-studio .
docker build -f docker/Dockerfile --target runtime-a2a -t embabel-smith-runtime-a2a .
docker build -f docker/Dockerfile --target runtime-a2ui -t embabel-smith-runtime-a2ui .
```

The build context is the repository root, and `.dockerignore` there is what trims it.

## Check

```bash
make docker-smoke                      # the same script CI runs
STUDIO_PORT=18080 make docker-smoke    # when 8080 is taken
RUNTIME_PORT=18092 docker/smoke.sh     # the host port the runtime is published on
A2UI_PORT=18093 docker/smoke.sh        # the host port the surface is published on
```

It asserts that the studio answers `/api/status`, serves the SPA bundle at `/`, answers `/api/sources`
with JSON and returns 404 rather than the SPA fallback for an unknown `/api` route; that the runtime
binary, booted as its own container with the repository's packs mounted, answers `/api/v1/platform-info`
and serves an agent card that lists skills — with a control request to a path nothing registers
answering 404; and that the a2ui surface answers `/api/status` reporting the mounted source readable
and serves an index.html naming its renderer bundle. Logs print on failure.

## Run the stack

```bash
docker compose -f docker/docker-compose.yml up -d                    # studio :8080, runtime :18090, surface :18029
docker compose -f docker/docker-compose.yml up -d studio             # just the UI
docker compose -f docker/docker-compose.yml --profile storage up -d  # + Postgres
```

| Service | Image | Host port | Role |
| --- | --- | --- | --- |
| `studio` | studio | `EMBABEL_SMITH_STUDIO_PORT`, 8080 | the UI and its REST surface |
| `runtime` | runtime-a2a | `EMBABEL_SMITH_RUNTIME_PORT`, 18090 → container 8080 | the A2A surface and the platform's introspection |
| `a2ui` | runtime-a2ui | `EMBABEL_SMITH_A2UI_PORT`, 18029 → container 8080 | the browser surface over the runtime engine, in-process |
| `postgres` | `postgres:16` | — | optional, under the `storage` profile |

All three long-lived services take 90 seconds of start period before their healthchecks pass, and the
runtime service gets a 35 s stop grace so an accepted run finishes instead of being SIGKILLed.

Bringing the `storage` profile up does not point the studio at it. Wiring the studio to that service
means naming `embabel-smith.studio.storage.url` yourself on the studio service.

## Run a surface image alone

```bash
docker run -d -p 18090:8080 -v "$PWD/agent-specs:/opt/smith/specs:ro" embabel-smith-runtime-a2a
curl http://127.0.0.1:18090/a2a/.well-known/agent.json

docker run -d -p 18029:8080 -v "$PWD/agent-specs:/opt/smith/specs:ro" embabel-smith-runtime-a2ui
```

A run needs a model endpoint — pass `OPENAI_CUSTOM_BASE_URL`, `OPENAI_CUSTOM_API_KEY`,
`OPENAI_CUSTOM_MODELS` and `EMBABEL_MODELS_DEFAULT_LLM`; the SERVICE's environment decides, and
nothing is baked into the image. Mount the repository's packs (or a curated source) as the spec
source: `folder:` names a directory that CONTAINS packs.

## What the container leg does not gate

- **No model call from the checks.** No endpoint and no key on a runner, and none of the paths these
  checks take consults one. A leg that does reach the model sends the placeholder as its credential to
  api.openai.com and comes back `401: Incorrect API key provided`.
- **No publish from a pull request** — publishing commits and never pushes.
- **The Trivy scan reports and does not gate.**
- **`linux/amd64` only.** No SBOM, no attestation, no multi-architecture manifest.
- **Not the studio's Postgres path** — storage-unbound is the state tested.

The leg compiles the binaries itself, so it is also the container's native gate: reachability
metadata or AOT hints that go missing fail the build rather than the smoke.

## If … then …

- **A model-backed leg dies on a DNS lookup** — a `.local` endpoint name does not resolve inside the
  container, and `--network host` does not fix it. Give the endpoint an IP address, or add
  `--add-host spark.local:<ip>` (an `extra_hosts` entry on the service under Compose).
- **The studio boots and exits with a `BuilderPackSurface` refusal** — `improveSource` refuses to run
  the loop without a checkout to rewrite. Set `EMBABEL_SMITH_SOURCE` (or
  `EMBABEL_SMITH_STUDIO_IMPROVE_SOURCE`) to a source URI.
- **The studio serves `/api` and 404s at `/`** — the frontend stage of the build stopped doing its job;
  the bundle never reached the binary.
- **`npm install` fails with exit 127 and `libatomic.so.1`** — the build stage needs the `libatomic1`
  package the downloaded Node binary is linked against.
- **A run against the mounted `agent-specs/` is refused at the default tier** — that source contains
  `shell-runner`. `EMBABEL_SMITH_TRUST_TIER=high` on the runtime service is the answer when you mean it; a
  curated source beats a broad tier.
- **The service crash-loops on `OpenAI Custom API key required`** — an endpoint variable was passed as
  *empty* rather than left unset. An empty value binds over the image's inert placeholder; pass-through
  keys in the compose file deliberately carry no value at all.
- **A file write fails under a read-only root filesystem** — all three images run as uid 10001 and write
  under `/home/smith/.embabel-smith`; mount that path writable.
