---
title: "Containers: three images from one build, and the pipeline that proves them"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "docker/Dockerfile"
  - "docker/docker-compose.yml"
  - "docker/smoke.sh"
  - "docker/README.md"
  - ".github/workflows/docker.yml"
  - "Makefile"
updated_at: "2026-12-17"
---

# Containers

Three images built from one Maven build — one per image-bearing module, each named after its artifact ID
([[native-binary]]): the claim that an artifact runs with no compiler and no warm `~/.m2` can only be
tested on a machine that has neither, and a container is that machine. The images are also how CI proves
the runtime's A2A surface and the studio's served frontend bundle without making a model call. The matrix
is exactly the modules that ship as images — `modules/studio`, `modules/runtime/runtime-a2a` and
`modules/runtime/runtime-a2ui` — and the builder has no image: `binary.yml` compiles its binary on the
host.

## One Dockerfile, three targets

`docker/Dockerfile` holds one build stage and three product targets, `studio`, `runtime-a2a` and
`runtime-a2ui` (`docker/README.md:7`; the single build stage compiles all three binaries at once). The
build context is the repository root, because the compile that happens inside the image needs the
reactor; `.dockerignore` at the root trims what that context carries. The second and third targets are
mostly cache hits on the first. `make docker-build` builds all three (`Makefile:134-137`), and
`docker-smoke` and `docker-clean` drive the script and images below.

## Compose

`docker/docker-compose.yml` runs the three products as services:

| Service | How it is reached |
| --- | --- |
| `studio` | `${EMBABEL_SMITH_STUDIO_PORT:-8080}:8080` (`docker/docker-compose.yml:8`) |
| `runtime` | `${EMBABEL_SMITH_RUNTIME_PORT:-18090}:8080` (`:36`) |
| `a2ui` | `${EMBABEL_SMITH_A2UI_PORT:-18029}:8080` (`:80`) |
| `postgres` | under the `storage` profile (`:113`) |

The runtime service is the runtime-a2a image run as itself — the image's entrypoint execs the binary as
PID 1 — with its own published host port, a healthcheck on `GET /api/v1/platform-info` and a 35 s stop
grace so an accepted run finishes instead of being SIGKILLed. The a2ui service boots and serves its page
offline — its healthcheck answers 200 with no endpoint and no key and names whether the spec source reads
— and defaults its trust tier to HIGH because the gate is source-wide: the mounted source holds
shell-runner, and every run in a source is checked against its specifications before any model call.

## What the smoke script proves

`docker/smoke.sh` is the same script CI and `make docker-smoke` run. It boots all three images and asks
each for its surface: the studio's `/api/status`, its SPA at `/`, its `/api/sources`, and that an unknown
`/api` route returns a 404 rather than the SPA fallback (`docker/smoke.sh:59`); the runtime's
`/api/v1/platform-info` and its sub-paths, the agent card at `/a2a/.well-known/agent.json` listing
skills, and a control 404 on a path nothing registers (`:120`); and the a2ui surface's `/api/status`
reporting the mounted source readable and its index.html naming the renderer bundle (`:202`). The
runtime and a2ui legs mount the repository's `agent-specs/` over the images' empty source directory —
no image bakes a sample.

## The CI leg

`.github/workflows/docker.yml` is manual-only: its one trigger is `workflow_dispatch` (`:6-8`, "Manual-only
while the fixes are debugged"), so nothing builds the images automatically today. When it is run it builds
the three targets with `docker/build-push-action@v6` (`:107`, `:126`, `:145`), runs the smoke script
(`:164`), and scans all three images with trivy in report-only mode (`:172`, `:181`, `:190` —
`exit-code: 0`). The publish job (`:214`) is gated on `github.event_name == 'push'`, so with the
dispatch-only trigger it publishes nothing; when the push trigger returns it publishes
`ghcr.io/<owner>/embabel-smith-{studio,runtime-a2a,runtime-a2ui}` on a push to `main` or a `v*` tag.

See [[embabel-smith-studio]], [[embabel-smith-runtime]], [[a2ui-surface]] and [[build-tooling]].
