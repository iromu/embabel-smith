# syntax=docker/dockerfile:1
# Author: Ivan Rodriguez
#
# The runtime-a2ui image: compiles the runtime-a2ui module to a GraalVM native image on the shared
# toolchain base, then packages the binary into a minimal wolfi-base image. One module per
# Dockerfile — the reactor's -am pulls only runtime-a2ui's dependencies, never the other five
# images' modules.
#
#   docker build -f docker/runtime-a2ui.Dockerfile -t embabel-smith-runtime-a2ui .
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
# against. The probe that follows boots the binary and asks it, because a native image carries
# resources as a flat set with no listing — an unregistered page asset 404s silently — and AOT
# settles @ConditionalOnProperty at compile time, so only booting sees either.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -ntp -Pnative -DskipTests -Dnative.image.heap=$NATIVE_IMAGE_HEAP package \
        -pl modules/runtime/runtime-a2ui -am \
    && mkdir -p /staging/runtime-a2ui/bin \
    && cp modules/runtime/runtime-a2ui/target/embabel-smith-runtime-a2ui /staging/runtime-a2ui/bin/runtime-a2ui \
    && { head -c 4 /staging/runtime-a2ui/bin/runtime-a2ui | grep -q ELF || { echo "runtime-a2ui is not a native executable"; exit 1; }; } \
    && echo "runtime-a2ui binary: $(du -h /staging/runtime-a2ui/bin/runtime-a2ui | cut -f1)" \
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
           asset=$(curl -fsS http://127.0.0.1:18097/ 2>/dev/null \
                   | grep -oE '/assets/[A-Za-z0-9._-]+\.js' | head -1); \
           if [ -z "$asset" ]; then \
               echo "the a2ui binary served no index.html naming a bundle — its page assets were not registered into the image"; \
               kill "$a2ui_pid" 2>/dev/null; exit 1; \
           fi; \
           curl -fsS -o /dev/null "http://127.0.0.1:18097$asset" \
               || { echo "the a2ui binary serves an index.html whose $asset it cannot serve"; \
                    kill "$a2ui_pid" 2>/dev/null; exit 1; }; \
           kill "$a2ui_pid" 2>/dev/null; \
           echo "a2ui binary answered /api/status with a readable source and serves its page" )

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
