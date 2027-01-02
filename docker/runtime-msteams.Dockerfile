# syntax=docker/dockerfile:1
# Author: Ivan Rodriguez
#
# The runtime-msteams image: compiles the runtime-msteams module to a GraalVM native image on the
# shared toolchain base, then packages the binary into a minimal wolfi-base image. One module per
# Dockerfile — the reactor's -am pulls only runtime-msteams's dependencies, never the other five
# images' modules.
#
#   docker build -f docker/runtime-msteams.Dockerfile -t embabel-smith-runtime-msteams .
#
# The base carries the GraalVM toolchain; build it first (make docker-base) or pull it from GHCR.
ARG BUILD_BASE=ghcr.io/iromu/embabel-smith-build-base:latest
FROM ${BUILD_BASE} AS build

# The native-image compiler's heap: Maven takes it as -Dnative.image.heap and the pom's buildArgs
# hand it to the compiler's JVM as -J-Xmx. Override downward where the machine cannot hold it.
ARG NATIVE_IMAGE_HEAP=14g

WORKDIR /src

# The whole tree, filtered by .dockerignore — -am needs the dependency modules' sources, and the
# reactor is named by the poms, not this file.
COPY . .

# -DskipTests: the suite is the CI gate's job, and process-aot rewrites the classes tests run
# against. The probe that follows boots the binary and asks it by POSTing the activity that earns
# the disclosure greeting, because a native image carries resources as a flat set with no listing
# and AOT settles @ConditionalOnProperty at compile time, so only booting sees either.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -ntp -Pnative -DskipTests -Dnative.image.heap=$NATIVE_IMAGE_HEAP package \
        -pl modules/runtime/runtime-msteams -am \
    && mkdir -p /staging/runtime-msteams/bin \
    && cp modules/runtime/runtime-msteams/target/embabel-smith-runtime-msteams /staging/runtime-msteams/bin/runtime-msteams \
    && { head -c 4 /staging/runtime-msteams/bin/runtime-msteams | grep -q ELF || { echo "runtime-msteams is not a native executable"; exit 1; }; } \
    && echo "runtime-msteams binary: $(du -h /staging/runtime-msteams/bin/runtime-msteams | cut -f1)" \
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
           kill "$msteams_pid" 2>/dev/null; \
           echo "msteams binary answered /api/messages with a greeting to a conversationUpdate" )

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
