# Containers

Six images — one per image-bearing module, each named after its artifact ID — each compiled from its
own thin Dockerfile against a shared GraalVM toolchain base. The files are in `docker/`, and
`docker/README.md` is the run guide.
Commands and the pipeline's run steps:
[`quickstart-runtime.md`](../guides/quickstart-runtime.md) §Track B; ports:
[`modules.md`](modules.md) §Ports.

```mermaid
flowchart LR
    BASE("shared toolchain base\n(docker/build-base.Dockerfile)\nGraalVM native-image + build tools,\nno project code")
    subgraph BUILD["six thin per-module Dockerfiles — each compiles one module (-pl <module> -am) on the base, then packages the binary"]
        S("studio\nwolfi-base · bin/studio\nuid 10001, :8080")
        X("runtime-a2a\nwolfi-base · bin/runtime-a2a\nuid 10001, :8080")
        A("runtime-a2ui\nwolfi-base · bin/runtime-a2ui\nuid 10001, :8080")
        ADM("admin-server\nwolfi-base · bin/admin-server\nuid 10001, :8080")
        CK("runtime-copilotkit\nwolfi-base · bin/runtime-copilotkit\nuid 10001, :8080")
        MT("runtime-msteams\nwolfi-base · bin/runtime-msteams\nuid 10001, :8080")
    end
    BASE --> S
    BASE --> X
    BASE --> A
    BASE --> ADM
    BASE --> CK
    BASE --> MT
    UI("browser") --> S
    UIA("browser") --> A
    UIC("browser") --> CK
    UIADM("browser") --> ADM
    TB("Teams / Bot Framework") --> MT
    S --> SRC("spec source\nfolder: / git:")
    A --> SRC
    X --> SRC
    CK --> SRC
    MT --> SRC

    classDef buildN fill:#2b233d,stroke:#b493ff,color:#e8edf6
    classDef served fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef viewer fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    classDef srcS fill:#3b2809,stroke:#f5a524,color:#e8edf6
    class BASE buildN
    class S,X,A,ADM,CK,MT served
    class UI,UIA,UIC,UIADM,TB viewer
    class SRC srcS
```

## The six images

The matrix is exactly the modules that ship as images: `modules/studio`,
`modules/runtime/runtime-a2a`, `modules/runtime/runtime-a2ui`, `modules/admin/admin-server`,
`modules/runtime/runtime-copilotkit` and `modules/runtime/runtime-msteams`. The builder has no image —
`binary.yml` compiles its binary on the host. `modules/runtime/runtime-tui` is a terminal app with no
HTTP surface, so it has no healthcheck to boot and asks for no image.

**studio** runs `org.iromu.embabel.smith.studio.EmbabelSmithStudioApplication` and serves the UI plus its REST routes on
`SERVER_PORT` (8080).

- It needs nothing to boot: no database, no model endpoint, no key. Its `application.yml` feeds inert
  placeholders (`sk-studio-no-endpoint`, base URL `http://127.0.0.1:9/v1`) so that a container with no secrets
  reaches a serving state and `/api/status` answers `configured: false`.
- Storage resolves from a settings document, then from `embabel-smith.studio.storage.url`, and otherwise stays
  unbound — the studio runs without a database rather than failing without one. Postgres is an optional
  Compose service, not a dependency.

**runtime-a2a** runs `modules/runtime/runtime-a2a`'s native binary as a service.

- It boots a servlet host, answers `POST /a2a` and the platform's own introspection endpoints, and stays
  up, reading no arguments. Its source, tier and port come from its environment:
  `EMBABEL_SMITH_SOURCE` names the source, `EMBABEL_SMITH_TRUST_TIER` the tier and `SERVER_PORT`
  the bound port.
- The engine of `modules/runtime/runtime-common` runs in-process; a run is a `message/send` posted to
  `/a2a`, and the agent card advertises only the goals a run under the granted tier can reach — the card
  is the tier's verdict.
- The image carries an empty `/opt/smith/specs` and names it as the default source; mounting a source
  over it is the normal way to give it something to serve.

**runtime-a2ui** runs `org.iromu.embabel.smith.a2ui.A2uiSurfaceApplication` and serves the one browser surface that renders
a run of any installed spec, over the engine it runs in-process.

- It needs nothing to boot either: its `application.yml` carries the same inert placeholders, and its own
  `/api/status` answers 200 with or without a model endpoint, naming whether the configured spec source
  reads. A run needs the endpoint the runtime's needs.
- `EMBABEL_SMITH_SOURCE` names the spec source and `EMBABEL_SMITH_TRUST_TIER` the tier every run executes under;
  the tier defaults to HIGH because the gate is source-wide — a source holding the `shell-runner` spec
  blocks every run in it at standard.

**admin-server** runs `org.iromu.embabel.smith.admin.server.EmbabelSmithAdminApplication` and serves the fleet's
admin surface — the runtime registry, the run board and the dashboard — as a web app at `/`.

- It runs no engine: no spec source, no model endpoint, no key. It boots with nothing configured and
  `GET /api/admin/runtimes` answers an empty list until a runtime registers with it.
- The fleet it shows is whatever runtimes push to it through their `admin-client`; the surface itself
  takes no run arguments.

**runtime-copilotkit** runs `org.iromu.embabel.smith.copilotkit.CopilotKitSurfaceApplication` and serves the
CopilotKit chat surface over the engine it runs in-process.

- It needs nothing to boot: its `application.yml` carries the same inert placeholders, and
  `GET /api/copilotkit/info` answers the handshake with no model endpoint. A run needs the endpoint the
  runtime's needs.
- `EMBABEL_SMITH_SOURCE` and `EMBABEL_SMITH_TRUST_TIER` mean what they mean on the runtime surfaces.

**runtime-msteams** runs `org.iromu.embabel.smith.msteams.MsTeamsSurfaceApplication` and serves the Bot
Framework messaging surface: one `POST /api/messages` endpoint that answers a Teams activity with the
engine's reply, as text or as an Adaptive Card.

- It has no GET route and no page. The healthcheck POSTs the `conversationUpdate` activity that earns the
  disclosure greeting, which answers 200 with no model call.
- The echo delivery is the local loop; a real Teams channel needs `EMBABEL_SMITH_MSTEAMS_DELIVERY=connector`
  and the bot's app id and secret.

All six run as uid 10001. The five engine-bearing ones write under `/home/smith/.embabel-smith` — traces,
storage settings, the git source cache — so a read-only root filesystem needs that path mounted writable;
the admin surface runs no engine and writes no traces.

## How one build makes all six

Every process an image runs is a GraalVM native image, compiled by the same `-Pnative` profile `make native`
uses. One reactor invocation produces six binaries — `embabel-smith-studio` from `modules/studio`,
`embabel-smith-runtime-a2a` from `modules/runtime/runtime-a2a`, `embabel-smith-runtime-a2ui` from
`modules/runtime/runtime-a2ui`, `embabel-smith-admin-server` from `modules/admin/admin-server`,
`embabel-smith-runtime-copilotkit` from `modules/runtime/runtime-copilotkit` and
`embabel-smith-runtime-msteams` from `modules/runtime/runtime-msteams` — and the
six final stages divide them: the
studio image carries `/opt/smith/bin/studio`; the runtime-a2a image carries `/opt/smith/bin/runtime-a2a`;
the runtime-a2ui image carries `/opt/smith/bin/runtime-a2ui`; the admin-server image carries
`/opt/smith/bin/admin-server`; the runtime-copilotkit image carries `/opt/smith/bin/runtime-copilotkit`;
the runtime-msteams image carries `/opt/smith/bin/runtime-msteams`.

- All six final stages are `cgr.dev/chainguard/wolfi-base` — a glibc base of around 18 MB, in which the
  native binaries need only `libc.so.6` and `libz.so.1`, both present. The only package any of them installs
  is `curl`, for the healthcheck; Wolfi ships no `useradd`, so the `smith` uid is a hand-written
  `/etc/passwd` entry.
- There is no JVM in any image: no `java`, no `CLASSPATH`, no `JAVA_OPTS`. A native program sizes its own
  memory from the container's cgroup and reads a `-XX:` flag handed to it as a program argument it does not
  understand.
- A module joins that build only if its own pom declares the profile's three executions — Boot's
  `process-aot`, a `maven-resources-plugin` copy folding the AOT output into `target/classes`, and
  `native-maven-plugin:compile-no-fork` at `package`. The builder has carried the opt-in since `make native`
  existed; the mechanics, including the two hint directories under `META-INF/native-image/` and how they grow
  by failure rather than by guesswork, are in [`builder.md`](builder.md) §Native binary.
- The root profile supplies what is common to all six — the GraalVM reachability-metadata repository and
  `--no-fallback` — so an application that static analysis cannot close fails the build instead of shipping a
  fallback.
- The compiler is downloaded because there is nothing to inherit from: `ghcr.io/graalvm/jdk-community:25`
  ships no `native-image`, and there is no `native-community` tag for 25. The build stage is `debian:12-slim`
  with `build-essential`, `zlib1g-dev`, `ca-certificates`, `curl` and `libatomic1`, plus GraalVM Community
  25.6.5.1 (`graal-25.6.5.1` on the graalvm-ce-builds release) — the same artifact `binary.yml`
  downloads, which keeps the container's compiler and the CI's on one version.
- `build-essential` and `zlib1g-dev` are there only to finish the link: GraalVM's analysis runs to completion
  and the last step shells out to `gcc`. A slim stage then fails in two ways that both read as a broken
  GraalVM: no compiler → `Default native-compiler executable 'gcc' not found`; compiler but no zlib
  development symlink → `/usr/bin/ld: cannot find -lz`. GitHub runners ship both packages, so the CI path
  never shows either. Neither belongs in a final image — a native binary is self-contained.
- The `repackage` execution with the `exec` classifier stays in the studio's pom, where it serves a host
  rather than a container. `mvn package` leaves two artifacts there: the thin jar its library consumers keep
  compiling against, and `target/studio-<version>-exec.jar` with `Main-Class` set to Boot's
  `JarLauncher`, `Start-Class` set and `BOOT-INF/` inside — the one a standalone `java -jar` run uses. The
  classifier remains load-bearing: the `studio` artifact is a library dependency of
  `poc/poc-27-recursive-self-improvement`, and a repackaged jar keeps its classes under `BOOT-INF/classes`,
  where an ordinary classpath cannot see them — so repackaging *in place* would have left that module
  compiling against a jar it cannot read. The runtime module no longer repackages at all: it is a library
  now, its plain jar the whole of its artifact, and the served surface it once hosted ships as the
  `runtime-a2a` module's native binary.

## Packaging traps

Three consequences of compiling rather than packaging:

- **The frontend bundle must be generated before the resources copy, not merely generated.** Vite writes into
  each frontend module's `src/main/resources/static` — `modules/studio`, `modules/admin/admin-server` and
  `modules/runtime/runtime-copilotkit` — and `maven-resources-plugin` at `process-resources`
  is what puts that directory into `target/classes`. The modules' npm executions used to be bound to
  `compile` — after that copy — so a clean single-pass build produced a surface whose classes had no `static/`:
  it booted perfectly and 404'd at `/`, and only a *second* build on the same tree looked right, because the
  second copies what the first generated. That was a packaging bug applying to every artifact built from a
  clean checkout, not a container quirk. The executions now run at `generate-resources`, the plugin's own
  default phase.
  Native packaging repeats the failure one level up and removes the way to see it: an image carries its
  resources as a flat registered set with no directory entries, so an SPA that reached `target/classes` and
  was not registered into the binary is silently absent from the thing that ships. A jar can be inspected with
  `jar tf`; a native image's resource set has no listing a script could grep. The check is behavioural
  instead — the build boots each frontend binary and waits for it to answer, and `docker/smoke.sh`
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
  The case that matters here is `/a2a`: the surface's beans — this repository's `EmbabelSmithA2aAutoConfiguration`
  and the library configuration it imports — are gated on `embabel-smith.a2a.enabled`, which has no default, so an
  image compiled with the flag absent contains not merely disabled beans but the routes nowhere: dead-code
  analysis removes the classes, and what is left of the resolver is an `@Import` string on a configuration
  that was never registered. The studio image is the negative side of the same coin — with A2A hosting
  retired from it, its classpath carries no surface class at all, and `GET /a2a/.well-known/agent.json`
  returns the SPA's `index.html` while `POST /a2a` answers 405 with the body an unknown path gets, whatever
  `EMBABEL_SMITH_A2A_ENABLED` says.
  The surface's own image does not have that problem: its launcher's `main` sets `embabel-smith.a2a.enabled`
  as a system property before the context reads its config, which is what makes the compiled binary and a
  JVM boot agree about a surface that is the product's rather than an opt-in.
  What the freeze demands is a check only an image can make, and the build makes it twice:
  `docker/runtime-a2a.Dockerfile` boots the runtime binary and requires an HTTP answer from it plus a card naming skills —
  the assertion that replaced the `embabel-smith-runtime run --help` grep the retired command left behind — and
  `docker/smoke.sh` asks the running image for both halves of the surface. A green `@SpringBootTest` and a
  binary that answers 405 are compatible outcomes, which is why neither check is optional. The surface stays
  a development surface, widened to a port anyone on the network can open — [`runtime.md`](runtime.md) §A2A
  surface keeps that posture and the deviations.

## The profile the images set

Five of the six set `SPRING_PROFILES_ACTIVE=container` — a profile name with no config file anywhere in the repository.

- The studio's, admin-server's and CopilotKit surface's *default* profile is `local`. The studio's
  `application-local.sample.yaml` turns on `spring.docker.compose` against the repo-relative path
  `./docker/docker-compose-infra.yml` — a path not inside an image, and a container starting a container is not
  what anyone wants; admin-server's and CopilotKit's `local` profiles pick up a gitignored
  `application-local.yaml` that exists only on a developer's machine. The image names a profile with no config
  file anywhere so none of these apply.
- Setting it to `local` inside a container asks the studio to run Compose; the base config keeps
  `required: false`, so the attempt is survivable rather than fatal.
- The runtime-a2a and runtime-a2ui images carry the same setting although neither module's own configuration names a
  Compose file — for those processes the value is symmetry rather than a fix.
- runtime-msteams sets no profile: its module names no default `local` profile, so there is nothing for the
  image to step off.

## Spec sources from a container

Sources are named by the same `folder:` / `git:` grammar the studio's own parser accepts —
[`spec-sources.md`](../reference/spec-sources.md). `EMBABEL_SMITH_SOURCE` takes a comma-separated list
of them: the studio offers every source it names, and a runtime surface runs the first.

- `folder:` names a directory that *contains* spec directories, not a spec: pointing it at
  `agent-specs/explainer` itself answers `contains no agent specs`, and the spec belongs one level down.
- No image bakes a sample: each engine-bearing image carries an empty `/opt/smith/specs` and names it as the
  default source — the admin surface runs no engine, so it names no source and carries no specs directory.
  Mounting the repository's specs over that path is the normal way to give a surface something to serve.
- Mounting the repository's whole `agent-specs/` raises one difference. `agent-specs/shell-runner`
  declares the `shell` tool group, and the trust gate checks every spec in a source rather than only the steps
  a plan selects, so a source containing it refuses at the `standard` tier:

  ```text
  Run blocked by trust tier: agent specification 'shell-runner' declares tool group(s) [shell]
  that require a higher trust tier (granted: standard). Re-run with the higher tier to allow
  these steps.
  ```

  The refusal happens before any model call, which makes it the cheapest available proof that the gate is
  live. The images' default tier is `high`, which admits the spec; `EMBABEL_SMITH_TRUST_TIER=standard`
  is the setting that produces the refusal — [`trust-and-lifecycle.md`](trust-and-lifecycle.md) §Trust tiers.

## The container leg

`.github/workflows/docker.yml` runs on a `v*` tag alone: it builds the six targets with BuildKit cache scopes that each
build reads all six of — a `type=gha` cache is addressed by scope and the targets share one build stage, so a
build restricted to its own scope would rebuild the reactor — then runs `docker/smoke.sh`, scans the images
with Trivy, and only then publishes `ghcr.io/<owner>/embabel-smith-{studio,runtime-a2a,runtime-a2ui,admin-server,runtime-copilotkit,runtime-msteams}`
and Docker Hub's `docker.io/<username>/embabel-smith-{studio,runtime-a2a,runtime-a2ui,admin-server,runtime-copilotkit,runtime-msteams}`, tagged
`<version>`, `<major>.<minor>` and `latest`, under the `DOCKERHUB_USERNAME`/`DOCKERHUB_TOKEN` secrets.

`docker/smoke.sh` is the gate, and it is the same script a developer runs, so a green CI run means the same
thing as a local one. It asserts:

- the studio answers `/api/status`, serves the SPA bundle at `/`, answers `/api/sources` with JSON, and
  returns 404 rather than the SPA fallback for an unknown `/api` route;
- the runtime binary, booted as its own container with the repository's specs mounted, answers
  `/api/v1/platform-info` and each of its sub-paths and serves an agent card that lists skills — with a control
  request to a path nothing registers answering 404, so a pass cannot come from a catch-all. That group is the
  check that proves the native build decided to serve: a JVM test evaluates the same conditions at startup and can
  be green while the compiled artifact answers 405.
- the a2ui surface answers `/api/status` reporting the mounted source readable, and serves an index.html
  naming its renderer bundle — the same two assertions the build stage makes against the binary.
- admin-server answers `/api/admin/runtimes` with JSON and serves its SPA at `/`;
- the CopilotKit surface answers `/api/copilotkit/info` with a mode and `/api/greeting` with text, and serves
  its page at `/`;
- the messaging surface answers the `conversationUpdate` POST that earns its greeting, returns 405 to a GET on
  the POST-only path — the discriminator against a build that served but never registered the surface — and 404
  to an unknown route.

The leg compiles the binaries itself, so it is also the container's native gate: reachability metadata
or AOT hints that go missing fail the build rather than the smoke. The gap it cannot close is a native-only
failure that needs a model call to surface.

Two settings make the compile survivable on a hosted runner, and they travel together: the workflow adds a
6 GB swapfile before building, and the native profile caps the compiler's heap at 14 GB — `-J-Xmx` from
the `native.image.heap` property, which the Dockerfile overrides through its `NATIVE_IMAGE_HEAP` arg.
The native compiles in one build stage peak past a runner's 16 GB, and a cgroup kill arrives looking
like a compiler crash rather than an out-of-memory error. `binary.yml` uses the same pairing for the
host build: it compiles the builder and then the a2a surface's binary, each at the same 14 GB cap the
pom sets — the number the studio's analysis, which died at 10g inside the image, set.

Publishing rebuilds rather than re-tagging, and the studio's frontend stage runs `npm install` against
`package-lock.json` (`modules/studio/pom.xml`) with no `npm update` step — the lockfile is the
source of truth, and dependencies are refreshed deliberately and committed with the lock change. The Java
half of a pushed image is a function of the commit, and the SPA bundle a function of the committed lockfile.

**What a green container run does not cover:**

- **No model call from the checks.** There is no endpoint and no key on a runner, and none of the paths these
  checks take consults a model: the studio is checked to the point where it serves without one, the runtime
  is checked to its card and its introspection, the a2ui surface to its status and its page, and admin-server,
  the CopilotKit surface and the messaging surface to their routes, handshakes and pages. That is a
  property of the checks, not of the image's placeholders. Generation, eval, running a goal and answering with
  a skill stay with the `@Tag("live")` tests and `examples/`.
- **No publish from a pull request**, matching the rule that a `git:` publish always pushes — a
  shared-state action — [`modules.md`](modules.md) §Cross-cutting invariants.
- **The scan reports and does not gate.** What ships is a slim Wolfi userland around a compiled binary, and
  the advisories that remain are in layers this repository does not control; failing pull requests on them
  trains people to ignore the report.
- **linux/amd64 only.** No SBOM, no attestation, no multi-architecture manifest.
- **Not the studio's Postgres path** — storage-unbound is the state tested.
- The reactor is gated by `offline-verification.yml`, and `binary.yml` compiles the builder's binary as
  a command and the a2a surface's as a service — booting the latter and asking it both halves of its
  surface, the host-side twin of the container's assertion. This leg does not re-run either, though it
  compiles the same six binaries from the same commit.

## Evidence

- Image contents, healthcheck behaviour, the SPA at `/`, and the runtime service's two halves with a
  404 control — `docker/smoke.sh`, run identically in CI and by a developer.
- The native build deciding to serve — the `docker/runtime-a2a.Dockerfile` boot assertion of an HTTP answer plus a card
  naming skills, and the same pair in `binary.yml` on the host.
- The `/a2a` freeze — the studio image's `GET /a2a/.well-known/agent.json` returning `index.html` and
  `POST /a2a` answering 405. Measured with `EMBABEL_SMITH_A2A_ENABLED=true` set, when the studio image
  still carried the surface; since A2A hosting left the studio with it, the same answers hold with no
  surface class on the classpath at all.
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
