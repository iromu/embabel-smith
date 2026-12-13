# syntax=docker/dockerfile:1
# Author: Ivan Rodriguez
#
# One Maven build stage, three product targets, each running a GraalVM native image — there is no
# JVM, no CLASSPATH and no JAVA_OPTS in any final image:
#
#   docker build -f docker/Dockerfile --target studio -t embabel-smith-studio .
#   docker build -f docker/Dockerfile --target runner -t embabel-smith-runner .
#   docker build -f docker/Dockerfile --target a2ui -t embabel-smith-a2ui .
#
# The images and their variables: docker/README.md. The packaging traps: docs/architecture/containers.md.

# ---------------------------------------------------------------------------
# build: the reactor, compiled to native images
# ---------------------------------------------------------------------------
FROM debian:12-slim AS build

# No usable GraalVM image exists — jdk-community:25 carries no native-image — so the compiler comes
# from the same graalvm-ce-builds artifact binary.yml downloads, keeping container and CI on
# one version. --strip-components=1 is required: the archive's top directory carries a build number.
# build-essential and zlib1g-dev are not optional — the analysis ends by shelling out to gcc, and
# native-image always passes -lz; both failure modes read as a broken GraalVM. libatomic1 is for
# the frontend's Node binary. linux-x64 is hard-coded: the pipeline is linux/amd64 only.
# The graal-* archives name the JDK version and innovation number, not the GraalVM version, so
# both pins travel together: 25.6.5.1 ships as jdk 25.0.5.1, innovation 6.
ARG GRAAL_VERSION=25.6.5.1
ARG GRAAL_ASSET=graalvm-community-jdk-25i6-25.0.5.1
RUN apt-get update \
    && apt-get install -y --no-install-recommends \
        build-essential ca-certificates curl libatomic1 zlib1g-dev \
    && rm -rf /var/lib/apt/lists/* \
    && mkdir -p /opt/graalvm \
    && curl -fsSL --retry 3 \
        "https://github.com/graalvm/graalvm-ce-builds/releases/download/graal-${GRAAL_VERSION}/${GRAAL_ASSET}_linux-x64_bin.tar.gz" \
        | tar -xz --strip-components=1 -C /opt/graalvm \
    && /opt/graalvm/bin/native-image --version \
    && /opt/graalvm/bin/java -version

# JAVA_HOME is the JDK itself, not native-image's resolved path — that symlink lands in lib/svm/bin,
# which is not a JDK. ./mvnw keeps the repository's pinned Maven as the only Maven.
ENV JAVA_HOME=/opt/graalvm \
    PATH=/opt/graalvm/bin:$PATH

# An ARG because a workflow's step env never reaches the RUN inside an image build. The launcher
# sizes a heap at a quarter of the machine's memory; uncapped, the compiler is killed at the
# cgroup limit — a crash, not an OOM error. 14g is the studio's number: it is the heaviest module
# (Tomcat, JPA, Hibernate) and died at 10g with `Error: Java heap space`. Override downward where
# the machine cannot hold it.
ARG NATIVE_IMAGE_OPTIONS=-J-Xmx14g
ENV NATIVE_IMAGE_OPTIONS=$NATIVE_IMAGE_OPTIONS

WORKDIR /src

# The whole tree, filtered by .dockerignore — the reactor is named by the poms, not this file.
COPY . .

# -DskipTests: the suite is the CI gate's job, and process-aot rewrites the classes tests run
# against. The probes that follow boot each binary and ask it, because a native image carries
# resources as a flat set with no listing — an unregistered SPA asset 404s silently — and AOT
# settles @ConditionalOnProperty at compile time, so only booting sees either.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -ntp -Pnative -DskipTests package \
        -pl modules/studio,modules/runtime/runtime-a2a,modules/builder/builder-cli,modules/runtime/runtime-a2ui -am \
    && mkdir -p /staging/studio/bin /staging/runner/bin /staging/a2ui/bin \
    && cp modules/studio/target/embabel-smith-studio /staging/studio/bin/studio \
    && cp modules/runtime/runtime-a2a/target/embabel-smith-runtime-a2a /staging/runner/bin/runtime \
    && cp modules/builder/builder-cli/target/embabel-smith /staging/runner/bin/builder \
    && cp modules/runtime/runtime-a2ui/target/embabel-smith-runtime-a2ui /staging/a2ui/bin/a2ui \
    && for b in /staging/studio/bin/studio /staging/runner/bin/runtime /staging/runner/bin/builder /staging/a2ui/bin/a2ui; do \
           head -c 4 "$b" | grep -q ELF || { echo "$b is not a native executable"; exit 1; }; \
       done \
    && echo "binaries: studio $(du -h /staging/studio/bin/studio | cut -f1), runtime $(du -h /staging/runner/bin/runtime | cut -f1), builder $(du -h /staging/runner/bin/builder | cut -f1), a2ui $(du -h /staging/a2ui/bin/a2ui | cut -f1)" \
    && ( mkdir -p /tmp/probe-source \
        && cp -r agent-specs/explainer /tmp/probe-source/explainer \
        && EMBABEL_SMITH_AGENT_SOURCE=folder:/tmp/probe-source SERVER_PORT=18098 \
           modules/runtime/runtime-a2a/target/embabel-smith-runtime-a2a \
           > /tmp/runtime-probe.log 2>&1 & \
           runtime_pid=$!; \
           ready=1; \
           for _ in $(seq 1 90); do \
               curl -fsS -o /dev/null http://127.0.0.1:18098/api/v1/platform-info 2>/dev/null && { ready=0; break; }; \
               sleep 1; \
           done; \
           if [ "$ready" -ne 0 ]; then \
               echo "the native runtime did not become ready — the build did not decide to serve"; \
               tail -30 /tmp/runtime-probe.log; \
               kill "$runtime_pid" 2>/dev/null; exit 1; \
           fi; \
           curl -fsS http://127.0.0.1:18098/a2a/.well-known/agent.json 2>/dev/null | grep -q '"skills"' \
               || { echo "the native runtime serves /api/v1/platform-info but its agent card carries no skills"; \
                    kill "$runtime_pid" 2>/dev/null; exit 1; }; \
           kill "$runtime_pid" 2>/dev/null; \
           echo "runtime binary answered /api/v1/platform-info and served a card with skills from its source" ) \
    && ( modules/builder/builder-cli/target/embabel-smith --help 2>&1 | grep -q 'Usage: embabel-smith' \
        || { echo "the builder binary does not print its usage"; exit 1; } ) \
    && ( mkdir -p /tmp/probe-specs \
        && SPRING_PROFILES_ACTIVE=container EMBABEL_SMITH_STUDIO_SOURCES=folder:/tmp/probe-specs \
           modules/studio/target/embabel-smith-studio --server.port=18099 \
           > /tmp/studio-probe.log 2>&1 & \
           studio_pid=$!; \
           ready=1; \
           for _ in $(seq 1 90); do \
               curl -fsS -o /dev/null http://127.0.0.1:18099/api/status 2>/dev/null && { ready=0; break; }; \
               sleep 1; \
           done; \
           if [ "$ready" -ne 0 ]; then \
               echo "the native studio did not become ready"; tail -30 /tmp/studio-probe.log; \
               kill "$studio_pid" 2>/dev/null; exit 1; \
           fi; \
           asset=$(curl -fsS http://127.0.0.1:18099/ 2>/dev/null \
                   | grep -oE '/assets/[A-Za-z0-9._-]+\.js' | head -1); \
           if [ -z "$asset" ]; then \
               echo "the studio binary served no index.html naming a bundle — its SPA assets were not registered into the image"; \
               kill "$studio_pid" 2>/dev/null; exit 1; \
           fi; \
           curl -fsS -o /dev/null "http://127.0.0.1:18099$asset" \
               || { echo "the studio binary serves an index.html whose $asset it cannot serve"; \
                    kill "$studio_pid" 2>/dev/null; exit 1; }; \
           kill "$studio_pid" 2>/dev/null; \
           echo "studio binary answered /api/status and serves $asset" ) \
    && ( mkdir -p /tmp/probe-a2ui \
        && cp -r agent-specs/explainer /tmp/probe-a2ui/explainer \
        && EMBABEL_SMITH_A2UI_SOURCE=folder:/tmp/probe-a2ui SERVER_PORT=18097 \
           modules/runtime/runtime-a2ui/target/embabel-smith-runtime-a2ui \
           > /tmp/a2ui-probe.log 2>&1 & \
           a2ui_pid=$!; \
           ready=1; \
           for _ in $(seq 1 90); do \
               curl -fsS -o /dev/null http://127.0.0.1:18097/api/status 2>/dev/null && { ready=0; break; }; \
               sleep 1; \
           done; \
           if [ "$ready" -ne 0 ]; then \
               echo "the native a2ui surface did not become ready"; tail -30 /tmp/a2ui-probe.log; \
               kill "$a2ui_pid" 2>/dev/null; exit 1; \
           fi; \
           curl -fsS http://127.0.0.1:18097/api/status 2>/dev/null | grep -q '"sourceReadable":true' \
               || { echo "the a2ui binary cannot read the spec source it was pointed at"; \
                    kill "$a2ui_pid" 2>/dev/null; exit 1; }; \
           curl -fsS http://127.0.0.1:18097/ 2>/dev/null | grep -q 'renderer-bundle.js' \
               || { echo "the a2ui binary serves no index.html naming its renderer bundle — the page assets were not registered into the image"; \
                    kill "$a2ui_pid" 2>/dev/null; exit 1; }; \
           kill "$a2ui_pid"; \
           echo "a2ui binary answered /api/status with a readable source and serves its page" )

# ---------------------------------------------------------------------------
# studio: the UI
# ---------------------------------------------------------------------------
FROM cgr.dev/chainguard/wolfi-base AS studio

# The ARG names are undotted on purpose: BuildKit reads a dot inside ${...} as a substitution
# modifier and fails the build. The workflow passes the values; a plain build leaves them empty.
ARG OCI_TITLE=embabel-smith-studio
ARG OCI_SOURCE=
ARG OCI_REVISION=
ARG OCI_VERSION=
LABEL org.opencontainers.image.title="$OCI_TITLE" \
      org.opencontainers.image.source="$OCI_SOURCE" \
      org.opencontainers.image.revision="$OCI_REVISION" \
      org.opencontainers.image.version="$OCI_VERSION" \
      org.opencontainers.image.description="Embabel Smith studio: one browser surface over the builder, the no-code runtime and the spec sources" \
      org.opencontainers.image.licenses="Apache-2.0"

# curl is for the HEALTHCHECK only — the application runs a compiled binary, not a JVM. Wolfi ships
# no useradd, so the smith entries are hand-written; the studio writes under ~/.embabel-smith, so a
# read-only root filesystem needs that mounted writable — see docker/docker-compose.yml.
RUN apk add --no-cache curl \
    && printf 'smith:x:10001:10001::/home/smith:/sbin/nologin\n' >> /etc/passwd \
    && printf 'smith:x:10001:\n' >> /etc/group \
    && mkdir -p /opt/smith /opt/smith/specs /home/smith/.embabel-smith \
    && chown -R smith:smith /opt/smith /home/smith

COPY --from=build --chown=smith:smith /staging/studio/bin/studio /opt/smith/bin/studio

WORKDIR /opt/smith
USER smith

# EMBABEL_SMITH_STUDIO_SOURCES has a non-empty default because with both sources empty the improve-source
# fallback walks the filesystem for a checkout of this repository and refuses when it finds none —
# an image has none, so that refusal is a startup failure. Any source takes the other branch.
# SPRING_PROFILES_ACTIVE names a profile with no config file anywhere: the studio's default `local`
# turns on spring.docker.compose against a repo path that does not exist in the image. There is no
# JAVA_OPTS — a compiled program takes a -XX: flag as a program argument it does not understand.
ENV SERVER_PORT=8080 \
    SPRING_PROFILES_ACTIVE=container \
    EMBABEL_SMITH_STUDIO_SOURCES="folder:/opt/smith/specs"

EXPOSE 8080

# /api/status answers 200 with no model endpoint configured, so the probe never depends on a secret.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -fsS "http://127.0.0.1:${SERVER_PORT}/api/status" || exit 1

# Exec form, with the program re-execed so it becomes PID 1 and receives SIGTERM: Spring Boot then
# closes its context instead of being killed at the grace period.
ENTRYPOINT ["sh", "-c", "exec /opt/smith/bin/studio \"$@\""]

# ---------------------------------------------------------------------------
# runner: the same product, pointed at a sample of itself
# ---------------------------------------------------------------------------
FROM cgr.dev/chainguard/wolfi-base AS runner

ARG OCI_TITLE=embabel-smith-runner
ARG OCI_SOURCE=
ARG OCI_REVISION=
ARG OCI_VERSION=
LABEL org.opencontainers.image.title="$OCI_TITLE" \
      org.opencontainers.image.source="$OCI_SOURCE" \
      org.opencontainers.image.revision="$OCI_REVISION" \
      org.opencontainers.image.version="$OCI_VERSION" \
      org.opencontainers.image.description="Embabel Smith sample runner: ingests agent specs and skill folders with no compiler and answers a request" \
      org.opencontainers.image.licenses="Apache-2.0"

RUN apk add --no-cache curl \
    && printf 'smith:x:10001:10001::/home/smith:/sbin/nologin\n' >> /etc/passwd \
    && printf 'smith:x:10001:\n' >> /etc/group \
    && mkdir -p /opt/smith /home/smith/.embabel-smith \
    && chown -R smith:smith /opt/smith /home/smith

# Two binaries because they are two modules: each ships an application.yml at its own classpath
# root, and one merged artifact would let one silently answer for the other. The runtime is a
# service — it boots a servlet host and takes no run arguments — so the agents leg asks it over
# HTTP; docker-compose.yml runs the same binary as a long-lived service.
COPY --from=build --chown=smith:smith /staging/runner/bin/runtime /opt/smith/bin/runtime
COPY --from=build --chown=smith:smith /staging/runner/bin/builder /opt/smith/bin/builder
# --chmod because a checkout with core.fileMode=false would deliver an entrypoint the kernel
# refuses to exec — an image that cannot start rather than a build error.
COPY --chown=smith:smith --chmod=0755 docker/embabel-smith-runner.sh /opt/smith/bin/smith

# `folder:` names a directory that CONTAINS packs, so the explainer sits one level down — pointing
# at the pack itself answers "contains no agent specs". Only explainer is baked in: the repo's
# shell-runner pack declares the `shell` tool group, and the trust gate checks every pack in a
# source, not just the ones a plan picks, so adding it would make every default run refuse at
# standard tier. One pack means the demo needs no goal.
COPY --chown=smith:smith agent-specs/explainer/ /opt/smith/samples/agents/explainer/
COPY --chown=smith:smith modules/builder/builder-common/src/main/resources/skills/ /opt/smith/samples/skills/

WORKDIR /opt/smith
USER smith

ENV SPRING_PROFILES_ACTIVE=container \
    EMBABEL_SMITH_AGENT_SOURCE="folder:/opt/smith/samples/agents" \
    EMBABEL_SMITH_AGENT_GOAL="" \
    EMBABEL_SMITH_AGENT_INPUT="Explain how a coffee machine works" \
    EMBABEL_SMITH_SKILL_DIR="/opt/smith/samples/skills" \
    EMBABEL_SMITH_SKILL_REQUEST="What can this skill do for me?" \
    EMBABEL_SMITH_TRUST_TIER="standard"

ENTRYPOINT ["/opt/smith/bin/smith"]

# ---------------------------------------------------------------------------
# a2ui: the browser surface over the runtime engine
# ---------------------------------------------------------------------------
FROM cgr.dev/chainguard/wolfi-base AS a2ui

ARG OCI_TITLE=embabel-smith-a2ui
ARG OCI_SOURCE=
ARG OCI_REVISION=
ARG OCI_VERSION=
LABEL org.opencontainers.image.title="$OCI_TITLE" \
      org.opencontainers.image.source="$OCI_SOURCE" \
      org.opencontainers.image.revision="$OCI_REVISION" \
      org.opencontainers.image.version="$OCI_VERSION" \
      org.opencontainers.image.description="Embabel Smith A2UI surface: one browser surface over the runtime engine, rendering a run of any installed pack" \
      org.opencontainers.image.licenses="Apache-2.0"

RUN apk add --no-cache curl \
    && printf 'smith:x:10001:10001::/home/smith:/sbin/nologin\n' >> /etc/passwd \
    && printf 'smith:x:10001:\n' >> /etc/group \
    && mkdir -p /opt/smith /opt/smith/specs /home/smith/.embabel-smith \
    && chown -R smith:smith /opt/smith /home/smith

COPY --from=build --chown=smith:smith /staging/a2ui/bin/a2ui /opt/smith/bin/a2ui

WORKDIR /opt/smith
USER smith

# The trust tier defaults to high because the gate is source-wide: a mounted source containing the
# shell-runner pack blocks every run at standard.
ENV SERVER_PORT=8080 \
    SPRING_PROFILES_ACTIVE=container \
    EMBABEL_SMITH_A2UI_SOURCE="folder:/opt/smith/specs"

EXPOSE 8080

# /api/status answers 200 with or without a model endpoint and reports whether the spec source reads.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -fsS "http://127.0.0.1:${SERVER_PORT}/api/status" || exit 1

# Exec form, with the program re-execed so it becomes PID 1 and receives SIGTERM.
ENTRYPOINT ["sh", "-c", "exec /opt/smith/bin/a2ui \"$@\""]
