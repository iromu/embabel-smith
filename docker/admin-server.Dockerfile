# syntax=docker/dockerfile:1
# Author: Ivan Rodriguez
#
# The admin-server image: compiles the admin-server module to a GraalVM native image on the shared
# toolchain base, then packages the binary into a minimal wolfi-base image. One module per
# Dockerfile — the reactor's -am pulls only admin-server's dependencies, never the other five
# images' modules.
#
#   docker build -f docker/admin-server.Dockerfile -t embabel-smith-admin-server .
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
# resources as a flat set with no listing — an unregistered SPA asset 404s silently — and AOT
# settles @ConditionalOnProperty at compile time, so only booting sees either.
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -ntp -Pnative -DskipTests -Dnative.image.heap=$NATIVE_IMAGE_HEAP package \
        -pl modules/admin/admin-server -am \
    && mkdir -p /staging/admin-server/bin \
    && cp modules/admin/admin-server/target/embabel-smith-admin-server /staging/admin-server/bin/admin-server \
    && { head -c 4 /staging/admin-server/bin/admin-server | grep -q ELF || { echo "admin-server is not a native executable"; exit 1; }; } \
    && echo "admin-server binary: $(du -h /staging/admin-server/bin/admin-server | cut -f1)" \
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
           kill "$admin_pid" 2>/dev/null; \
           echo "admin-server binary answered /api/admin/runtimes and serves $asset" )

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
