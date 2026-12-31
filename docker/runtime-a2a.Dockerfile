# syntax=docker/dockerfile:1
# Author: Ivan Rodriguez
#
# The runtime-a2a image: compiles the runtime-a2a module to a GraalVM native image on the shared
# toolchain base, then packages the binary into a minimal wolfi-base image. One module per
# Dockerfile — the reactor's -am pulls only runtime-a2a's dependencies, never the other five
# images' modules.
#
#   docker build -f docker/runtime-a2a.Dockerfile -t embabel-smith-runtime-a2a .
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
# resources as a flat set with no listing and AOT settles @ConditionalOnProperty at compile time,
# so only booting sees either.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -ntp -Pnative -DskipTests -Dnative.image.heap=$NATIVE_IMAGE_HEAP package \
        -pl modules/runtime/runtime-a2a -am \
    && mkdir -p /staging/runtime-a2a/bin \
    && cp modules/runtime/runtime-a2a/target/embabel-smith-runtime-a2a /staging/runtime-a2a/bin/runtime-a2a \
    && { head -c 4 /staging/runtime-a2a/bin/runtime-a2a | grep -q ELF || { echo "runtime-a2a is not a native executable"; exit 1; }; } \
    && echo "runtime-a2a binary: $(du -h /staging/runtime-a2a/bin/runtime-a2a | cut -f1)" \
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
           echo "runtime binary answered /api/v1/platform-info and served a card with skills from its source" )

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
