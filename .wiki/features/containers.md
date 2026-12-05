---
title: "Containers: two images from one build, and the pipeline that proves them"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "docker/Dockerfile"
  - "docker/docker-compose.yml"
  - "docker/smoke.sh"
  - "docker/smith-runner.sh"
  - "docker/README.md"
  - ".github/workflows/docker.yml"
  - "Makefile"
updated_at: "2026-12-04"
---

# Containers

Two images built from one Maven build. They exist because both products ship as native binaries
([[native-binary]]): the claim that an artifact runs with no compiler and no warm `~/.m2` can only be
tested on a machine that has neither, and a container is that machine. The images are also how CI proves
the runtime's A2A surface and the studio's served frontend bundle without making a model call.

## One Dockerfile, two targets

`docker/Dockerfile` holds one build stage and two product targets, `studio` and `runner`
(`docker/README.md:7`). The build context is the repository root, because the compile that happens inside
the image needs the reactor; `.dockerignore` at the root trims what that context carries. The second
target is mostly cache hits on the first. `make docker-build` is the pair of `docker build` commands
(`Makefile:80-81`); `docker-smoke`, `docker-demo` and `docker-clean` drive the script and compose file
below.

## Compose

`docker/docker-compose.yml` runs the two products as services and the runner as a one-shot:

| Service | How it is reached |
| --- | --- |
| `studio` | `${SMITH_STUDIO_PORT:-8080}:8080` (`docker/docker-compose.yml:28`) |
| `runtime` | `${SMITH_RUNTIME_PORT:-18090}:8080` (`:60`) |
| `demo` | one-shot, under the `demo` profile (`:91`) |
| `postgres` | under the `storage` profile (`:120`) |

The studio reaches the runtime at `http://runtime:8080` (`:100`) — the service name and container port,
not a published host port. `make docker-demo` brings up the `demo` profile: both services plus the
runner's verdict, which is the leg that needs a model endpoint.

## The runner has modes

The runner image does not have one behaviour. Its modes are `prove` (default), `agents [INPUT]`,
`skill [REQUEST]`, `probe` and `run`, with pass-through for `skill-run`, `build` and `blueprint`
(`docker/README.md:61-64`; `docker run --rm <image> help` prints the list). `probe` prints the agent-spec
source and skill directory the image can see and whether a model endpoint is configured — it needs
neither an endpoint nor a running peer, which is why it is the mode CI runs (`docker/README.md:51,59`).

## What the smoke script proves

`docker/smoke.sh` is the same script CI and `make docker-smoke` run. It probes six things: the studio's
`/api/status` (`docker/smoke.sh:116`), its `/api/sources` (`:146`), that an unknown `/api` route returns
a 404 rather than the SPA fallback (`:157`), the runtime's `/api/v1/platform-info` (`:187`), the agent
card at `/a2a/.well-known/agent.json` (`:211`), and a platform-info path (`:230`).

## The CI leg

`.github/workflows/docker.yml` builds both targets with `docker/build-push-action@v6` (`:96`, `:114`),
runs the smoke script (`:136`), and scans both images with trivy in report-only mode (`:139`, `:148`).
It publishes to ghcr only on a push to `main` or a `v*` tag (`:170-172`), so a pull request builds and
proves images and publishes nothing.

See [[smith-studio]], [[smith-runtime]] and [[build-tooling]].
