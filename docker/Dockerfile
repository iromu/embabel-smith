# syntax=docker/dockerfile:1
# Author: Ivan Rodriguez
#
# One Maven build stage, six product targets — one per image-bearing module — each running a
# GraalVM native image: there is no JVM, no CLASSPATH and no JAVA_OPTS in any final image:
#
#   docker build -f docker/Dockerfile --target studio -t embabel-smith-studio .
#   docker build -f docker/Dockerfile --target runtime-a2a -t embabel-smith-runtime-a2a .
#   docker build -f docker/Dockerfile --target runtime-a2ui -t embabel-smith-runtime-a2ui .
#   docker build -f docker/Dockerfile --target admin-server -t embabel-smith-admin-server .
#   docker build -f docker/Dockerfile --target runtime-copilotkit -t embabel-smith-runtime-copilotkit .
#   docker build -f docker/Dockerfile --target runtime-msteams -t embabel-smith-runtime-msteams .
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
        -pl modules/studio,modules/runtime/runtime-a2a,modules/runtime/runtime-a2ui,modules/admin/admin-server,modules/runtime/runtime-copilotkit,modules/runtime/runtime-msteams -am \
    && mkdir -p /staging/studio/bin /staging/runtime-a2a/bin /staging/runtime-a2ui/bin /staging/admin-server/bin /staging/runtime-copilotkit/bin /staging/runtime-msteams/bin \
    && cp modules/studio/target/embabel-smith-studio /staging/studio/bin/studio \
    && cp modules/runtime/runtime-a2a/target/embabel-smith-runtime-a2a /staging/runtime-a2a/bin/runtime-a2a \
    && cp modules/runtime/runtime-a2ui/target/embabel-smith-runtime-a2ui /staging/runtime-a2ui/bin/runtime-a2ui \
    && cp modules/admin/admin-server/target/embabel-smith-admin-server /staging/admin-server/bin/admin-server \
    && cp modules/runtime/runtime-copilotkit/target/embabel-smith-runtime-copilotkit /staging/runtime-copilotkit/bin/runtime-copilotkit \
    && cp modules/runtime/runtime-msteams/target/embabel-smith-runtime-msteams /staging/runtime-msteams/bin/runtime-msteams \
    && for b in /staging/studio/bin/studio /staging/runtime-a2a/bin/runtime-a2a /staging/runtime-a2ui/bin/runtime-a2ui /staging/admin-server/bin/admin-server /staging/runtime-copilotkit/bin/runtime-copilotkit /staging/runtime-msteams/bin/runtime-msteams; do \
           head -c 4 "$b" | grep -q ELF || { echo "$b is not a native executable"; exit 1; }; \
       done \
    && echo "binaries: studio $(du -h /staging/studio/bin/studio | cut -f1), runtime-a2a $(du -h /staging/runtime-a2a/bin/runtime-a2a | cut -f1), runtime-a2ui $(du -h /staging/runtime-a2ui/bin/runtime-a2ui | cut -f1), admin-server $(du -h /staging/admin-server/bin/admin-server | cut -f1), runtime-copilotkit $(du -h /staging/runtime-copilotkit/bin/runtime-copilotkit | cut -f1), runtime-msteams $(du -h /staging/runtime-msteams/bin/runtime-msteams | cut -f1)" \
    && ( mkdir -p /tmp/probe-source \
        && cp -r agent-specs/explainer /tmp/probe-source/explainer \
        && EMBABEL_SMITH_SOURCE=folder:/tmp/probe-source SERVER_PORT=18098 \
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
    && ( mkdir -p /tmp/probe-specs \
        && SPRING_PROFILES_ACTIVE=container EMBABEL_SMITH_SOURCE=folder:/tmp/probe-specs \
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
        && EMBABEL_SMITH_SOURCE=folder:/tmp/probe-a2ui SERVER_PORT=18097 \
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
           echo "a2ui binary answered /api/status with a readable source and serves its page" ) \
    && ( SPRING_PROFILES_ACTIVE=container SERVER_PORT=18100 \
           modules/admin/admin-server/target/embabel-smith-admin-server \
           > /tmp/admin-probe.log 2>&1 & \
           admin_pid=$!; \
           ready=1; \
           for _ in $(seq 1 90); do \
               curl -fsS -o /dev/null http://127.0.0.1:18100/api/admin/runtimes 2>/dev/null && { ready=0; break; }; \
               sleep 1; \
           done; \
           if [ "$ready" -ne 0 ]; then \
               echo "the native admin-server did not become ready"; tail -30 /tmp/admin-probe.log; \
               kill "$admin_pid" 2>/dev/null; exit 1; \
           fi; \
           asset=$(curl -fsS http://127.0.0.1:18100/ 2>/dev/null \
                   | grep -oE '/assets/[A-Za-z0-9._-]+\.js' | head -1); \
           if [ -z "$asset" ]; then \
               echo "the admin-server binary served no index.html naming a bundle — its SPA assets were not registered into the image"; \
               kill "$admin_pid" 2>/dev/null; exit 1; \
           fi; \
           curl -fsS -o /dev/null "http://127.0.0.1:18100$asset" \
               || { echo "the admin-server binary serves an index.html whose $asset it cannot serve"; \
                    kill "$admin_pid" 2>/dev/null; exit 1; }; \
           kill "$admin_pid"; \
           echo "admin-server binary answered /api/admin/runtimes and serves $asset" ) \
    && ( mkdir -p /tmp/probe-copilotkit \
        && cp -r agent-specs/explainer /tmp/probe-copilotkit/explainer \
        && SPRING_PROFILES_ACTIVE=container EMBABEL_SMITH_SOURCE=folder:/tmp/probe-copilotkit SERVER_PORT=18101 \
           modules/runtime/runtime-copilotkit/target/embabel-smith-runtime-copilotkit \
           > /tmp/copilotkit-probe.log 2>&1 & \
           copilotkit_pid=$!; \
           ready=1; \
           for _ in $(seq 1 90); do \
               curl -fsS -o /dev/null http://127.0.0.1:18101/api/copilotkit/info 2>/dev/null && { ready=0; break; }; \
               sleep 1; \
           done; \
           if [ "$ready" -ne 0 ]; then \
               echo "the native copilotkit surface did not become ready"; tail -30 /tmp/copilotkit-probe.log; \
               kill "$copilotkit_pid" 2>/dev/null; exit 1; \
           fi; \
           curl -fsS http://127.0.0.1:18101/api/copilotkit/info 2>/dev/null | grep -q '"mode"' \
               || { echo "the copilotkit binary answers /api/copilotkit/info but its handshake carries no mode"; \
                    kill "$copilotkit_pid" 2>/dev/null; exit 1; }; \
           asset=$(curl -fsS http://127.0.0.1:18101/ 2>/dev/null \
                   | grep -oE '/assets/[A-Za-z0-9._-]+\.js' | head -1); \
           if [ -z "$asset" ]; then \
               echo "the copilotkit binary served no index.html naming a bundle — its chat assets were not registered into the image"; \
               kill "$copilotkit_pid" 2>/dev/null; exit 1; \
           fi; \
           curl -fsS -o /dev/null "http://127.0.0.1:18101$asset" \
               || { echo "the copilotkit binary serves an index.html whose $asset it cannot serve"; \
                    kill "$copilotkit_pid" 2>/dev/null; exit 1; }; \
           kill "$copilotkit_pid"; \
           echo "copilotkit binary answered /api/copilotkit/info and serves $asset" ) \
    && ( mkdir -p /tmp/probe-msteams \
        && cp -r agent-specs/explainer /tmp/probe-msteams/explainer \
        && EMBABEL_SMITH_SOURCE=folder:/tmp/probe-msteams SERVER_PORT=18102 \
           modules/runtime/runtime-msteams/target/embabel-smith-runtime-msteams \
           > /tmp/msteams-probe.log 2>&1 & \
           msteams_pid=$!; \
           ready=1; \
           for _ in $(seq 1 90); do \
               curl -fsS -o /dev/null -X POST -H 'Content-Type: application/json' \
                   -d '{"type":"conversationUpdate","recipient":{"id":"smith","name":"Smith"},"membersAdded":[{"id":"smith","name":"Smith"}]}' \
                   http://127.0.0.1:18102/api/messages 2>/dev/null && { ready=0; break; }; \
               sleep 1; \
           done; \
           if [ "$ready" -ne 0 ]; then \
               echo "the native msteams surface did not become ready"; tail -30 /tmp/msteams-probe.log; \
               kill "$msteams_pid" 2>/dev/null; exit 1; \
           fi; \
           curl -fsS -X POST -H 'Content-Type: application/json' \
               -d '{"type":"conversationUpdate","recipient":{"id":"smith","name":"Smith"},"membersAdded":[{"id":"smith","name":"Smith"}]}' \
               http://127.0.0.1:18102/api/messages 2>/dev/null | grep -q '"activities"' \
               || { echo "the msteams binary answers /api/messages but its reply carries no activities — the greeting never rendered"; \
                    kill "$msteams_pid" 2>/dev/null; exit 1; }; \
           kill "$msteams_pid"; \
           echo "msteams binary answered /api/messages with a greeting to a conversationUpdate" )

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
COPY --chown=smith:smith NOTICE LICENSE /opt/smith/

WORKDIR /opt/smith
USER smith

# EMBABEL_SMITH_SOURCE has a non-empty default because with it and the improve-source empty the fallback
# walks the filesystem for a checkout of this repository and refuses when it finds none — an image has
# none, so that refusal is a startup failure. Any source takes the other branch.
# SPRING_PROFILES_ACTIVE names a profile with no config file anywhere: the studio's default `local`
# turns on spring.docker.compose against a repo path that does not exist in the image. There is no
# JAVA_OPTS — a compiled program takes a -XX: flag as a program argument it does not understand.
ENV SERVER_PORT=8080 \
    SPRING_PROFILES_ACTIVE=container \
    EMBABEL_SMITH_SOURCE="folder:/opt/smith/specs"

EXPOSE 8080

# /api/status answers 200 with no model endpoint configured, so the probe never depends on a secret.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -fsS "http://127.0.0.1:${SERVER_PORT}/api/status" || exit 1

# Exec form, with the program re-execed so it becomes PID 1 and receives SIGTERM: Spring Boot then
# closes its context instead of being killed at the grace period.
ENTRYPOINT ["sh", "-c", "exec /opt/smith/bin/studio \"$@\""]

# ---------------------------------------------------------------------------
# runtime-a2a: the runtime engine's served surface
# ---------------------------------------------------------------------------
FROM cgr.dev/chainguard/wolfi-base AS runtime-a2a

ARG OCI_TITLE=embabel-smith-runtime-a2a
ARG OCI_SOURCE=
ARG OCI_REVISION=
ARG OCI_VERSION=
LABEL org.opencontainers.image.title="$OCI_TITLE" \
      org.opencontainers.image.source="$OCI_SOURCE" \
      org.opencontainers.image.revision="$OCI_REVISION" \
      org.opencontainers.image.version="$OCI_VERSION" \
      org.opencontainers.image.description="Embabel Smith runtime-a2a surface: the runtime engine as a service — POST /a2a plus the platform's introspection endpoints" \
      org.opencontainers.image.licenses="Apache-2.0"

RUN apk add --no-cache curl \
    && printf 'smith:x:10001:10001::/home/smith:/sbin/nologin\n' >> /etc/passwd \
    && printf 'smith:x:10001:\n' >> /etc/group \
    && mkdir -p /opt/smith /opt/smith/specs /home/smith/.embabel-smith \
    && chown -R smith:smith /opt/smith /home/smith

COPY --from=build --chown=smith:smith /staging/runtime-a2a/bin/runtime-a2a /opt/smith/bin/runtime-a2a
COPY --chown=smith:smith NOTICE LICENSE /opt/smith/

WORKDIR /opt/smith
USER smith

# The service takes no run arguments — its source, tier and port come from its environment, which
# is what the deployment supplies. SERVER_PORT names the port the published mapping targets.
ENV SERVER_PORT=8080 \
    SPRING_PROFILES_ACTIVE=container \
    EMBABEL_SMITH_SOURCE="folder:/opt/smith/specs"

EXPOSE 8080

# /api/v1/platform-info answers with no model endpoint and no source content, so the probe never
# depends on a secret or on what was mounted.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -fsS "http://127.0.0.1:${SERVER_PORT}/api/v1/platform-info" || exit 1

# Exec form, with the program re-execed so it becomes PID 1 and receives SIGTERM: Spring Boot then
# closes its context instead of being killed at the grace period.
ENTRYPOINT ["sh", "-c", "exec /opt/smith/bin/runtime-a2a \"$@\""]

# ---------------------------------------------------------------------------
# runtime-a2ui: the browser surface over the runtime engine
# ---------------------------------------------------------------------------
FROM cgr.dev/chainguard/wolfi-base AS runtime-a2ui

ARG OCI_TITLE=embabel-smith-runtime-a2ui
ARG OCI_SOURCE=
ARG OCI_REVISION=
ARG OCI_VERSION=
LABEL org.opencontainers.image.title="$OCI_TITLE" \
      org.opencontainers.image.source="$OCI_SOURCE" \
      org.opencontainers.image.revision="$OCI_REVISION" \
      org.opencontainers.image.version="$OCI_VERSION" \
      org.opencontainers.image.description="Embabel Smith runtime-a2ui surface: one browser surface over the runtime engine, rendering a run of any installed agent specification" \
      org.opencontainers.image.licenses="Apache-2.0"

RUN apk add --no-cache curl \
    && printf 'smith:x:10001:10001::/home/smith:/sbin/nologin\n' >> /etc/passwd \
    && printf 'smith:x:10001:\n' >> /etc/group \
    && mkdir -p /opt/smith /opt/smith/specs /home/smith/.embabel-smith \
    && chown -R smith:smith /opt/smith /home/smith

COPY --from=build --chown=smith:smith /staging/runtime-a2ui/bin/runtime-a2ui /opt/smith/bin/runtime-a2ui
COPY --chown=smith:smith NOTICE LICENSE /opt/smith/

WORKDIR /opt/smith
USER smith

# The trust tier defaults to high because the gate is source-wide: a mounted source containing the
# shell-runner spec blocks every run at standard.
ENV SERVER_PORT=8080 \
    SPRING_PROFILES_ACTIVE=container \
    EMBABEL_SMITH_SOURCE="folder:/opt/smith/specs"

EXPOSE 8080

# /api/status answers 200 with or without a model endpoint and reports whether the spec source reads.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -fsS "http://127.0.0.1:${SERVER_PORT}/api/status" || exit 1

# Exec form, with the program re-execed so it becomes PID 1 and receives SIGTERM.
ENTRYPOINT ["sh", "-c", "exec /opt/smith/bin/runtime-a2ui \"$@\""]

# ---------------------------------------------------------------------------
# admin-server: the fleet admin surface
# ---------------------------------------------------------------------------
FROM cgr.dev/chainguard/wolfi-base AS admin-server

ARG OCI_TITLE=embabel-smith-admin-server
ARG OCI_SOURCE=
ARG OCI_REVISION=
ARG OCI_VERSION=
LABEL org.opencontainers.image.title="$OCI_TITLE" \
      org.opencontainers.image.source="$OCI_SOURCE" \
      org.opencontainers.image.revision="$OCI_REVISION" \
      org.opencontainers.image.version="$OCI_VERSION" \
      org.opencontainers.image.description="Embabel Smith admin-server: the fleet admin surface — the runtime registry, run board and dashboard over the runtimes that push to it" \
      org.opencontainers.image.licenses="Apache-2.0"

RUN apk add --no-cache curl \
    && printf 'smith:x:10001:10001::/home/smith:/sbin/nologin\n' >> /etc/passwd \
    && printf 'smith:x:10001:\n' >> /etc/group \
    && mkdir -p /opt/smith /home/smith/.embabel-smith \
    && chown -R smith:smith /opt/smith /home/smith

COPY --from=build --chown=smith:smith /staging/admin-server/bin/admin-server /opt/smith/bin/admin-server
COPY --chown=smith:smith NOTICE LICENSE /opt/smith/

WORKDIR /opt/smith
USER smith

# No EMBABEL_SMITH_SOURCE: the admin surface runs no engine, so it names no spec source.
# SPRING_PROFILES_ACTIVE names a profile with no config file anywhere: the surface's default `local`
# turns on spring.docker.compose against a repo path that does not exist in the image.
ENV SERVER_PORT=8080 \
    SPRING_PROFILES_ACTIVE=container

EXPOSE 8080

# /api/admin/runtimes answers 200 with an empty fleet, so the probe never depends on a secret or
# on a runtime that has registered.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -fsS "http://127.0.0.1:${SERVER_PORT}/api/admin/runtimes" || exit 1

# Exec form, with the program re-execed so it becomes PID 1 and receives SIGTERM.
ENTRYPOINT ["sh", "-c", "exec /opt/smith/bin/admin-server \"$@\""]

# ---------------------------------------------------------------------------
# runtime-copilotkit: the CopilotKit chat surface over the runtime engine
# ---------------------------------------------------------------------------
FROM cgr.dev/chainguard/wolfi-base AS runtime-copilotkit

ARG OCI_TITLE=embabel-smith-runtime-copilotkit
ARG OCI_SOURCE=
ARG OCI_REVISION=
ARG OCI_VERSION=
LABEL org.opencontainers.image.title="$OCI_TITLE" \
      org.opencontainers.image.source="$OCI_SOURCE" \
      org.opencontainers.image.revision="$OCI_REVISION" \
      org.opencontainers.image.version="$OCI_VERSION" \
      org.opencontainers.image.description="Embabel Smith runtime-copilotkit surface: the CopilotKit chat surface over the runtime engine, streaming a run of any installed agent specification" \
      org.opencontainers.image.licenses="Apache-2.0"

RUN apk add --no-cache curl \
    && printf 'smith:x:10001:10001::/home/smith:/sbin/nologin\n' >> /etc/passwd \
    && printf 'smith:x:10001:\n' >> /etc/group \
    && mkdir -p /opt/smith /opt/smith/specs /home/smith/.embabel-smith \
    && chown -R smith:smith /opt/smith /home/smith

COPY --from=build --chown=smith:smith /staging/runtime-copilotkit/bin/runtime-copilotkit /opt/smith/bin/runtime-copilotkit
COPY --chown=smith:smith NOTICE LICENSE /opt/smith/

WORKDIR /opt/smith
USER smith

# The trust tier defaults to high because the gate is source-wide: a mounted source containing the
# shell-runner spec blocks every run at standard.
ENV SERVER_PORT=8080 \
    SPRING_PROFILES_ACTIVE=container \
    EMBABEL_SMITH_SOURCE="folder:/opt/smith/specs"

EXPOSE 8080

# /api/copilotkit/info answers 200 with the surface's handshake, no model endpoint and no key.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -fsS "http://127.0.0.1:${SERVER_PORT}/api/copilotkit/info" || exit 1

# Exec form, with the program re-execed so it becomes PID 1 and receives SIGTERM.
ENTRYPOINT ["sh", "-c", "exec /opt/smith/bin/runtime-copilotkit \"$@\""]

# ---------------------------------------------------------------------------
# runtime-msteams: the Bot Framework messaging surface over the runtime engine
# ---------------------------------------------------------------------------
FROM cgr.dev/chainguard/wolfi-base AS runtime-msteams

ARG OCI_TITLE=embabel-smith-runtime-msteams
ARG OCI_SOURCE=
ARG OCI_REVISION=
ARG OCI_VERSION=
LABEL org.opencontainers.image.title="$OCI_TITLE" \
      org.opencontainers.image.source="$OCI_SOURCE" \
      org.opencontainers.image.revision="$OCI_REVISION" \
      org.opencontainers.image.version="$OCI_VERSION" \
      org.opencontainers.image.description="Embabel Smith runtime-msteams surface: the Bot Framework messaging endpoint — POST /api/messages answers a Teams activity with the engine's reply" \
      org.opencontainers.image.licenses="Apache-2.0"

RUN apk add --no-cache curl \
    && printf 'smith:x:10001:10001::/home/smith:/sbin/nologin\n' >> /etc/passwd \
    && printf 'smith:x:10001:\n' >> /etc/group \
    && mkdir -p /opt/smith /opt/smith/specs /home/smith/.embabel-smith \
    && chown -R smith:smith /opt/smith /home/smith

COPY --from=build --chown=smith:smith /staging/runtime-msteams/bin/runtime-msteams /opt/smith/bin/runtime-msteams
COPY --chown=smith:smith NOTICE LICENSE /opt/smith/

WORKDIR /opt/smith
USER smith

# The trust tier defaults to high because the gate is source-wide: a mounted source containing the
# shell-runner spec blocks every run at standard. No SPRING_PROFILES_ACTIVE: the surface names no
# default `local` profile, so there is no dev profile for the image to step off.
ENV SERVER_PORT=8080 \
    EMBABEL_SMITH_SOURCE="folder:/opt/smith/specs"

EXPOSE 8080

# The surface has no GET route, so the healthcheck POSTs the activity that earns the disclosure
# greeting — a conversationUpdate that added the bot — which answers 200 with no model call and
# no connector, so the probe never depends on a secret.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -fsS -X POST -H "Content-Type: application/json" -d '{"type":"conversationUpdate","recipient":{"id":"smith","name":"Smith"},"membersAdded":[{"id":"smith","name":"Smith"}]}' "http://127.0.0.1:${SERVER_PORT}/api/messages" || exit 1

# Exec form, with the program re-execed so it becomes PID 1 and receives SIGTERM. Connector-mode
# runs travel off the request thread, so a stop drains them first.
ENTRYPOINT ["sh", "-c", "exec /opt/smith/bin/runtime-msteams \"$@\""]
