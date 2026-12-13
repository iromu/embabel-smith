---
title: "Containers: three images from one build, and the pipeline that proves them"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "docker/Dockerfile"
  - "docker/docker-compose.yml"
  - "docker/smoke.sh"
  - "docker/embabel-smith-runner.sh"
  - "docker/README.md"
  - ".github/workflows/docker.yml"
  - "Makefile"
updated_at: "2026-12-11"
---

# Containers

Three images built from one Maven build. They exist because both products ship as native binaries
([[native-binary]]): the claim that an artifact runs with no compiler and no warm `~/.m2` can only be
tested on a machine that has neither, and a container is that machine. The images are also how CI proves
the runtime's A2A surface and the studio's served frontend bundle without making a model call.

## One Dockerfile, three targets

`docker/Dockerfile` holds one build stage and three product targets, `studio`, `runner` and `a2ui`
(`docker/README.md:7`; the single build stage compiles all three binaries at once). The build context is
the repository root, because the compile that happens inside the image needs the reactor; `.dockerignore`
at the root trims what that context carries. The second and third targets are mostly cache hits on the
first. `make docker-build` is the pair of `docker build` commands for the studio and the runner
(`Makefile:133-134`) — the a2ui target has no make target of its own and is built by the compose service
below. `docker-smoke`, `docker-demo` and `docker-clean` drive the script and compose file below.

## Compose

`docker/docker-compose.yml` runs the three products as services and the runner as a one-shot:

| Service | How it is reached |
| --- | --- |
| `studio` | `${EMBABEL_SMITH_STUDIO_PORT:-8080}:8080` (`docker/docker-compose.yml:10`) |
| `runtime` | `${EMBABEL_SMITH_RUNTIME_PORT:-18090}:8080` (`:49`) |
| `a2ui` | `${EMBABEL_SMITH_A2UI_PORT:-18029}:8080` (`:86`) |
| `demo` | one-shot, under the `demo` profile (`:116`) |
| `postgres` | under the `storage` profile (`:145`) |

The a2ui service boots and serves its page offline — its healthcheck answers 200 with no endpoint and no
key and names whether the spec source reads (`:72-76`) — and defaults its trust tier to HIGH because the
gate is source-wide: the mounted source holds shell-runner, and every run in a source is checked against
its packs before any model call (`:90`). The demo one-shot asks the runtime over HTTP at
`http://runtime:8080` (`EMBABEL_SMITH_RUNTIME_URL`, `:125`) — the service name and container port, not a
published host port — and waits for both services to be healthy before it runs (`:134-138`).
`make docker-demo` brings up the `demo` profile: both services plus the runner's verdict, which is the
leg that needs a model endpoint.

## The runner has modes

The runner image does not have one behaviour. Its modes are `prove` (default), `agents [INPUT]`,
`skill [REQUEST]`, `probe` and `run`, with pass-through for `skill-run`, `build` and `blueprint`
(`docker/README.md:61-64`; `docker run --rm <image> help` prints the list). `probe` prints the agent-spec
source and skill directory the image can see and whether a model endpoint is configured — it needs
neither an endpoint nor a running peer, which is why it is the mode CI runs (`docker/README.md:51,57-59`).

## What the smoke script proves

`docker/smoke.sh` is the same script CI and `make docker-smoke` run. It boots the studio and the runtime
and probes six things: the studio's `/api/status` (`docker/smoke.sh:95`), its `/api/sources` (`:119`),
that an unknown `/api` route returns a 404 rather than the SPA fallback (`:130`), the runtime's
`/api/v1/platform-info` (`:173`), the agent card at `/a2a/.well-known/agent.json` (`:183-187`), and a
platform-info path (`:203-205`). It also scores the runner script against three frozen A2A verdict bodies
(`:50-78`) and runs the runner image's `probe` mode, requiring it to see at least one agent pack and one
skill folder (`:228-247`).

## The CI leg

`.github/workflows/docker.yml` is manual-only: its one trigger is `workflow_dispatch` (`:4-6`, "Manual-only
while the fixes are debugged"), so nothing builds the images automatically today. When it is run it builds
the studio and runner targets with `docker/build-push-action@v6` (`:91`, `:109`), runs the smoke script
(`:131`), and scans both images with trivy in report-only mode (`:134`, `:143` — `exit-code: 0`). The
publish job (`:165`) is gated on `github.event_name == 'push'` (`:167`), so with the dispatch-only trigger
it publishes nothing; when the push trigger returns it publishes to ghcr on a push to `main` or a `v*`
tag. The workflow does not build the a2ui target (`docker/README.md:206-211`): CI proves two images, and
the third is proved by its compose service and the module's own tests.

See [[embabel-smith-studio]], [[embabel-smith-runtime]], [[a2ui-surface]] and [[build-tooling]].
