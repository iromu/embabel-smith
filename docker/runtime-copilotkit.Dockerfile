# syntax=docker/dockerfile:1
# Author: Ivan Rodriguez
#
# The runtime-copilotkit image: compiles the runtime-copilotkit module to a GraalVM native image on
# the shared toolchain base, then packages the binary into a minimal wolfi-base image. One module
# per Dockerfile — the reactor's -am pulls only runtime-copilotkit's dependencies, never the other
# five images' modules.
#
#   docker build -f docker/runtime-copilotkit.Dockerfile -t embabel-smith-runtime-copilotkit .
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
# resources as a flat set with no listing — an unregistered chat asset 404s silently — and AOT
# settles @ConditionalOnProperty at compile time, so only booting sees either.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -ntp -Pnative -DskipTests -Dnative.image.heap=$NATIVE_IMAGE_HEAP package \
        -pl modules/runtime/runtime-copilotkit -am \
    && mkdir -p /staging/runtime-copilotkit/bin \
    && cp modules/runtime/runtime-copilotkit/target/embabel-smith-runtime-copilotkit /staging/runtime-copilotkit/bin/runtime-copilotkit \
    && { head -c 4 /staging/runtime-copilotkit/bin/runtime-copilotkit | grep -q ELF || { echo "runtime-copilotkit is not a native executable"; exit 1; }; } \
    && echo "runtime-copilotkit binary: $(du -h /staging/runtime-copilotkit/bin/runtime-copilotkit | cut -f1)" \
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
           kill "$copilotkit_pid" 2>/dev/null; \
           echo "copilotkit binary answered /api/copilotkit/info and serves $asset" )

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
