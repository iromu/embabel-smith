# Containers

Three images, built from one Maven build. The files are in `docker/`, and `docker/README.md` is the run guide.
Commands and the pipeline's run steps:
[`../guide/build-and-run-containers.md`](../guide/build-and-run-containers.md); ports:
[`modules.md`](modules.md) §Ports.

```mermaid
flowchart LR
    subgraph BUILD["one Maven build (docker/Dockerfile, stage build)\nGraalVM native-image, -Pnative"]
        R["reactor: smith-common + prod\nstudio, runtime, builder, a2ui surface\nfour native binaries"]
    end
    S["target studio\ndebian:12-slim\nbin/studio\nuid 10001, :8080"]
    X["target runner\ndebian:12-slim\nbin/runtime + bin/builder\n+ samples/agents + samples/skills"]
    A["target a2ui\ndebian:12-slim\nbin/a2ui\nuid 10001, :8080"]
    R --> S
    R --> X
    R --> A
    UI["browser"] --> S
    UIA["browser"] --> A
    S --> SRC["spec source\nfolder: / git:"]
    A --> SRC
    X -->|"boots as a service"| RS["runtime service\nbin/runtime\nPOST /a2a · :18090"]
    RS --> SRC
    X -->|"smith skill-run"| SK["published skill directory"]
    SVC["studio :8080 (healthy)"] -.-> DEMO["runner one-shot\nprove -> verdict"]
    RS -.->|"message/send"| DEMO
    X -.-> DEMO
```

## The three images

**studio** runs `com.embabel.smith.studio.SmithStudioApplication` and serves the UI plus its REST routes on
`SERVER_PORT` (8080).

- It needs nothing to boot: no database, no model endpoint, no key. Its `application.yml` feeds inert
  placeholders (`sk-studio-no-endpoint`, base URL `http://127.0.0.1:9/v1`) so that a container with no secrets
  reaches a serving state and `/api/status` answers `configured: false`.
- Storage resolves from a settings document, then from `smith.studio.storage.url`, and otherwise stays
  unbound — the studio runs without a database rather than failing without one. Postgres is an optional
  Compose service, not a dependency.

**runner** carries the product's two programs and a sample of the repository's own artifacts.

- `bin/runtime`, from `prod/embabel-smith-runtime`, is a service and not a command: it boots a servlet host,
  answers `POST /a2a` and the platform's own introspection endpoints, and stays up, reading no arguments.
- `smith skill-run`, from `prod/embabel-smith-builder`, is a command line.
- Together they are the end-to-end demonstration that the pieces fit: an agent-spec source in, a goal out, a
  skill folder in, an answer out, with no compiler anywhere in the loop.
- The agents leg asks the runtime over HTTP rather than invoking the binary, and Compose runs that same binary
  as a long-lived service with its own published host port — so the proof exercises the surface a caller uses,
  not a route only the image could reach.

**a2ui** runs `com.embabel.smith.a2ui.A2uiSurfaceApplication` and serves the one browser surface that renders
a run of any installed pack, over the engine it runs in-process.

- It needs nothing to boot either: its `application.yml` carries the same inert placeholders, and its own
  `/api/status` answers 200 with or without a model endpoint, naming whether the configured spec source
  reads. A run needs the endpoint the runtime's needs.
- `SMITH_A2UI_SOURCE` names the spec source and `SMITH_A2UI_TRUST_TIER` the tier every run executes under;
  the tier defaults to HIGH because the gate is source-wide — a source holding the `shell-runner` pack
  blocks every run in it at standard.

All three run as uid 10001 and write under `/home/smith/.smith` — traces, storage settings, the git source cache —
so a read-only root filesystem needs that path mounted writable.

## How one build makes all three

Every process an image runs is a GraalVM native image, compiled by the same `-Pnative` profile `make native`
uses. One reactor invocation produces four binaries — `smith-studio` from `prod/embabel-smith-studio`,
`smith-runtime` from `prod/embabel-smith-runtime`, `smith` from `prod/embabel-smith-builder` and
`smith-runtime-a2ui` from `prod/embabel-smith-runtime-a2ui` — and the three final stages divide them: the
studio image carries `/opt/smith/bin/studio`; the runner carries `/opt/smith/bin/runtime` and
`/opt/smith/bin/builder`; the a2ui image carries `/opt/smith/bin/a2ui`.

- All three final stages are `debian:12-slim`, and the only package any of them installs is `curl`, for the healthcheck.
- There is no JVM in any image: no `java`, no `CLASSPATH`, no `JAVA_OPTS`. A native program sizes its own
  memory from the container's cgroup and reads a `-XX:` flag handed to it as a program argument it does not
  understand.
- A module joins that build only if its own pom declares the profile's three executions — Boot's
  `process-aot`, a `maven-resources-plugin` copy folding the AOT output into `target/classes`, and
  `native-maven-plugin:compile-no-fork` at `package`. The builder has carried the opt-in since `make native`
  existed; the mechanics, including the two hint directories under `META-INF/native-image/` and how they grow
  by failure rather than by guesswork, are in [`builder.md`](builder.md) §Native binary.
- The root profile supplies what is common to all four — the GraalVM reachability-metadata repository and
  `--no-fallback` — so an application that static analysis cannot close fails the build instead of shipping a
  fallback.
- The compiler is downloaded because there is nothing to inherit from: `ghcr.io/graalvm/jdk-community:25`
  ships no `native-image`, and there is no `native-community` tag for 25. The build stage is `debian:12-slim`
  with `build-essential`, `zlib1g-dev`, `ca-certificates`, `curl` and `libatomic1`, plus GraalVM Community
  `jdk-25.0.2` from the graalvm-ce-builds release — the same artifact `native-image.yml` downloads, which
  keeps the container's compiler and the CI's on one version.
- `build-essential` and `zlib1g-dev` are there only to finish the link: GraalVM's analysis runs to completion
  and the last step shells out to `gcc`. A slim stage then fails in two ways that both read as a broken
  GraalVM: no compiler → `Default native-compiler executable 'gcc' not found`; compiler but no zlib
  development symlink → `/usr/bin/ld: cannot find -lz`. GitHub runners ship both packages, so the CI path
  never shows either. Neither belongs in a final image — a native binary is self-contained.
- The `repackage` executions with the `exec` classifier stay in the studio's and the runtime's poms, where
  they serve a host rather than a container. `mvn package` leaves each module two artifacts: the thin jar its
  library consumers keep compiling against, and `target/<module>-<version>-exec.jar` with `Main-Class` set to
  Boot's `JarLauncher`, `Start-Class` set and `BOOT-INF/` inside — the one a standalone `java -jar` run uses.
  The classifier remains load-bearing: `embabel-smith-runtime` is a compile dependency of
  `embabel-smith-studio` (the module that used to sit between them, `embabel-smith-a2a-starter`, is deleted
  and the runtime hosts that surface itself), `embabel-smith-studio` is a library dependency of
  `poc/poc-27-recursive-self-improvement`, and a repackaged jar keeps its classes under `BOOT-INF/classes`,
  where an ordinary classpath cannot see them — so repackaging *in place* would have left two modules
  compiling against a jar they cannot read. What changed is only that the images stopped reading the artifact
  that motivated it.
- The runner's two legs stay two programs, as they were two mechanisms, and were never merged into one
  classpath: both modules ship an `application.yml` at their classpath root, so one merged artifact would let
  one silently answer for the other.

## Packaging traps

Three consequences of compiling rather than packaging:

- **The frontend bundle must be generated before the resources copy, not merely generated.** Vite writes into
  `prod/embabel-smith-studio/src/main/resources/static`, and `maven-resources-plugin` at `process-resources`
  is what puts that directory into `target/classes`. The module's three npm executions used to be bound to
  `compile` — after that copy — so a clean single-pass build produced a studio whose classes had no `static/`:
  it booted perfectly and 404'd at `/`, and only a *second* build on the same tree looked right, because the
  second copies what the first generated. That was a packaging bug applying to every artifact built from a
  clean checkout, not a container quirk. The executions now run at `generate-resources`, the plugin's own
  default phase.
  Native packaging repeats the failure one level up and removes the way to see it: an image carries its
  resources as a flat registered set with no directory entries, so an SPA that reached `target/classes` and
  was not registered into the binary is silently absent from the thing that ships. A jar can be inspected with
  `jar tf`; a native image's resource set has no listing a script could grep. The check is behavioural
  instead — the build boots the studio binary and waits for it to answer `/api/status`, and `docker/smoke.sh`
  asserts the bundle at `/`. `.dockerignore` drops the host's stale bundle, so inside the image nothing but
  the npm stage can have produced that directory.
- **The frontend toolchain needs `libatomic1`.** `frontend-maven-plugin` downloads a Node 26 binary linked
  against it; without the package `npm install` fails with exit 127 and
  `error while loading shared libraries: libatomic.so.1`. It is a build-time dependency of the frontend
  toolchain only and reaches neither final image, as with the compiler packages above.
- **A runtime switch cannot add a bean.** Spring's AOT pass decides `@ConditionalOnProperty` while the image
  compiles, so a property flipped at run time chooses between beans the binary already contains and cannot
  introduce one it was not built with. For those, what a deployment was *told* is the wrong question; the
  answer is in what the image was compiled from.
  The case that matters here is `/a2a`: the surface's beans — this repository's `SmithA2aAutoConfiguration`
  and the library configuration it imports — are gated on `smith.a2a.enabled`, which has no default, so an
  image compiled with the flag absent contains not merely disabled beans but the routes nowhere: dead-code
  analysis removes the classes, and what is left of the resolver is an `@Import` string on a configuration
  that was never registered. The studio image demonstrates it — with `SMITH_A2A_ENABLED=true` it boots Tomcat
  and answers `/api/status`, while `GET /a2a/.well-known/agent.json` returns the SPA's `index.html` and
  `POST /a2a` answers 405 with the body an unknown path gets, because the decision was taken at the build and
  no environment variable reopens it.
  The runtime does not have that problem: its `main` sets `smith.a2a.enabled` as a system property before the
  context reads its config, which is what makes the compiled binary and a JVM boot agree about a surface that
  is the product's rather than an opt-in.
  What the freeze demands is a check only an image can make, and the build makes it twice:
  `docker/Dockerfile` boots the runtime binary and requires an HTTP answer from it plus a card naming skills —
  the assertion that replaced the `smith-runtime run --help` grep the retired command left behind — and
  `docker/smoke.sh` asks the running image for both halves of the surface. A green `@SpringBootTest` and a
  binary that answers 405 are compatible outcomes, which is why neither check is optional. The surface stays
  a development surface, widened to a port anyone on the network can open — [`runtime.md`](runtime.md) §A2A
  surface keeps that posture and the deviations.

## The profile all three images set

All three set `SPRING_PROFILES_ACTIVE=container` — a profile name with no config file anywhere in the repository.

- The studio's *default* profile is `local`, and `application-local.sample.yaml` turns on
  `spring.docker.compose` against the repo-relative path `./docker/docker-compose-infra.yml`. That path is not
  inside an image, and a container starting a container is not what anyone wants.
- Setting it to `local` inside a container asks the studio to run Compose; the base config keeps
  `required: false`, so the attempt is survivable rather than fatal.
- The runner and a2ui images carry the same setting although neither module's own configuration names a
  Compose file — for those processes the value is symmetry rather than a fix.

## Spec sources from a container

Sources are named by the same `folder:` / `git:` grammar the studio's own parser accepts —
[`spec-sources.md`](spec-sources.md). `SMITH_STUDIO_SOURCES` takes a comma-separated list; the runner's
`SMITH_AGENT_SOURCE` takes one URI.

- `folder:` names a directory that *contains* pack directories, not a pack: pointing it at
  `agent-specs/explainer` itself answers `contains no agent specs`, and the pack belongs one level down.
- The runner's baked sample is `agent-specs/explainer` as a one-pack source — what lets the default run
  resolve its single exported goal with no `--goal` — and the builder's own shipped skill at
  `prod/embabel-smith-builder/src/main/resources/skills/` as the published skill directory.
- Mounting the repository's whole `agent-specs/` instead raises one difference. `agent-specs/shell-runner`
  declares the `shell` tool group, and the trust gate checks every pack in a source rather than only the steps
  a plan selects, so a source containing it refuses at the default `standard` tier:

  ```text
  Run blocked by trust tier: pack 'shell-runner' declares tool group(s) [shell]
  that require a higher trust tier (granted: standard). Re-run with the higher tier to allow
  these steps.
  ```

  The refusal happens before any model call, which makes it the cheapest available proof that the gate is
  live. `SMITH_TRUST_TIER=high` is the answer when the pack is meant to run —
  [`trust-and-lifecycle.md`](trust-and-lifecycle.md) §Trust tiers.

## The container leg

`.github/workflows/docker.yml` builds the studio and runner targets with BuildKit cache scopes that each
build reads both of — a `type=gha` cache is addressed by scope and the targets share one build stage, so a
build restricted to its own scope would rebuild the reactor — then runs `docker/smoke.sh`, scans the images
with Trivy, and publishes `ghcr.io/<owner>/embabel-smith-{studio,runner}` on a push to `main`, the
repository's default branch, or a `v*` tag. Pull requests build and smoke-test and do not publish. The
`a2ui` target is not in the workflow's matrix yet: the Dockerfile builds and boots the binary inside the
build stage, but the publish matrix and `smoke.sh` still name only the two older images.

`docker/smoke.sh` is the gate, and it is the same script a developer runs, so a green CI run means the same
thing as a local one. It asserts:

- the studio answers `/api/status`, serves the SPA bundle at `/`, answers `/api/sources` with JSON, and
  returns 404 rather than the SPA fallback for an unknown `/api` route;
- the runner's `probe` sees an agent-spec source and a skill directory;
- the runtime binary, booted from the runner image as its own container, answers `/api/v1/platform-info` and
  each of its sub-paths and serves an agent card that lists skills — with a control request to a path nothing
  registers answering 404, so a pass cannot come from a catch-all. That group is the check that proves the
  native build decided to serve: a JVM test evaluates the same conditions at startup and can be green while
  the compiled artifact answers 405.

The leg compiles the binaries itself, so it is also the container's native gate: reachability metadata
or AOT hints that go missing fail the build rather than the smoke. The gap it cannot close is a native-only
failure that needs a model call to surface.

Two settings make the compile survivable on a hosted runner, and they travel together: the workflow adds a
6 GB swapfile before building, and the Dockerfile carries `ARG NATIVE_IMAGE_OPTIONS=-J-Xmx14g` — the native
compiles in one build stage peak past a runner's 16 GB, and a cgroup kill arrives looking like a compiler
crash rather than an out-of-memory error. `native-image.yml` uses the same pairing for the host build at a
lower cap: it compiles the builder and then the runtime, each at a 10 GB heap, and the studio alone exhausted
a 10 GB heap during analysis — so the ceiling here is set by the studio rather than by either of them.

Publishing rebuilds rather than re-tagging, and the studio's frontend stage runs `npm install` against
`package-lock.json` (`prod/embabel-smith-studio/pom.xml`) with no `npm update` step — the lockfile is the
source of truth, and dependencies are refreshed deliberately and committed with the lock change. The Java
half of a pushed image is a function of the commit, and the SPA bundle a function of the committed lockfile.

**What a green container run does not cover:**

- **No model call from the checks.** There is no endpoint and no key on a runner, and none of the paths these
  checks take consults a model: the studio is checked to the point where it serves without one, and the runner
  is checked with `probe`, which reads its inputs and calls nothing. That is a property of the checks, not of
  the image's placeholders. Generation, eval, running a goal and answering with a skill stay with the
  `@Tag("live")` tests and `examples/`.
- **No publish from a pull request**, matching the rule that publishing commits and never pushes —
  [`modules.md`](modules.md) §Cross-cutting invariants.
- **The scan reports and does not gate.** What ships is a slim Debian userland around a compiled binary, and
  the advisories that remain are in layers this repository does not control; failing pull requests on them
  trains people to ignore the report.
- **linux/amd64 only.** No SBOM, no attestation, no multi-architecture manifest.
- **Not the studio's Postgres path** — storage-unbound is the state tested.
- The reactor is gated by `offline-verification.yml`, and `native-image.yml` compiles the builder's binary as
  a command and the runtime's as a service — booting the latter and asking it both halves of its surface, the
  host-side twin of the container's assertion. This leg does not re-run either, though it compiles the same
  three binaries from the same commit.

## Evidence

- Image contents, healthcheck behaviour, the SPA at `/`, `probe`, and the runtime service's two halves with a
  404 control — `docker/smoke.sh`, run identically in CI and by a developer.
- The native build deciding to serve — the `docker/Dockerfile` boot assertion of an HTTP answer plus a card
  naming skills, and the same pair in `native-image.yml` on the host.
- The `/a2a` freeze — the studio image's `GET /a2a/.well-known/agent.json` returning `index.html` and
  `POST /a2a` answering 405 with `SMITH_A2A_ENABLED=true` set.
- The trust refusal before any model call — observed in a container run; the tiers themselves are pinned by
  the runtime's tests, [`trust-and-lifecycle.md`](trust-and-lifecycle.md) §Evidence.
- A leg that does reach the model — **measured, not gated**: it sends the request to api.openai.com carrying
  the placeholder as its credential and comes back `401: Incorrect API key provided`; measured on the compiled
  runtime serving a goal that needs the model, 3m4s of retries, then a failed task.
- The 404-at-`/` clean-build failure and its fix (`generate-resources`) — a packaging bug that applied to
  every artifact built from a clean checkout; **no test pins the phase binding**, so a rebind to `compile`
  reintroduces it silently and only `docker/smoke.sh` sees the result.
- Reproducibility of the SPA bundle — `npm install` resolves against the committed `package-lock.json`,
  and there is no `npm update` step to rewrite it between builds.
