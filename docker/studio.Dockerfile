# syntax=docker/dockerfile:1
# Author: Ivan Rodriguez
#
# The studio image: compiles the studio module to a GraalVM native image on the shared toolchain
# base, then packages the binary into a minimal wolfi-base image. One module per Dockerfile — the
# reactor's -am pulls only studio's dependencies, never the other five images' modules, so this
# build never compiles runtime-a2a, runtime-a2ui, admin-server, runtime-copilotkit or
# runtime-msteams.
#
#   docker build -f docker/studio.Dockerfile -t embabel-smith-studio .
#
# The base carries the GraalVM toolchain; build it first (make docker-base) or pull it from GHCR.
ARG BUILD_BASE=ghcr.io/iromu/embabel-smith-build-base:latest
FROM ${BUILD_BASE} AS build

# The native-image compiler's heap: Maven takes it as -Dnative.image.heap and the pom's buildArgs
# hand it to the compiler's JVM as -J-Xmx. An ARG because a workflow's step env never reaches the
# RUN inside an image build. 14g is the studio's number: it is the heaviest module (Tomcat, JPA,
# Hibernate) and died at 10g with `Error: Java heap space`. Override downward where the machine
# cannot hold it.
ARG NATIVE_IMAGE_HEAP=14g

WORKDIR /src

# The whole tree, filtered by .dockerignore — -am needs the dependency modules' sources, and the
# reactor is named by the poms, not this file.
COPY . .

# -DskipTests: the suite is the CI gate's job, and process-aot rewrites the classes tests run
# against. The probe that follows boots the binary and asks it, because a native image carries
# resources as a flat set with no listing — an unregistered SPA asset 404s silently — and AOT
# settles @ConditionalOnProperty at compile time, so only booting sees either.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -ntp -Pnative -DskipTests -Dnative.image.heap=$NATIVE_IMAGE_HEAP package \
        -pl modules/studio -am \
    && mkdir -p /staging/studio/bin \
    && cp modules/studio/target/embabel-smith-studio /staging/studio/bin/studio \
    && { head -c 4 /staging/studio/bin/studio | grep -q ELF || { echo "studio is not a native executable"; exit 1; }; } \
    && echo "studio binary: $(du -h /staging/studio/bin/studio | cut -f1)" \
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
           echo "studio binary answered /api/status and serves $asset" )

# ---------------------------------------------------------------------------
# studio: the UI
# ---------------------------------------------------------------------------
FROM cgr.dev/chainguard/wolfi-base AS studio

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
