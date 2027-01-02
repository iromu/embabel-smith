# syntax=docker/dockerfile:1
# Author: Ivan Rodriguez
#
# The JVM image on a wolfi base: one generic Dockerfile for all six image-bearing modules. Unlike
# the native images, which compile inside the build, this one ships a jar the build script produced
# on the host and stages at docker/.staging/app — the name carries no .jar suffix because the
# repository's .dockerignore excludes *.jar from the build context, and a jar that never reaches the
# context cannot be copied. The script builds the module's -exec.jar, copies it here, and runs
# `docker build -f docker/jre-wolfi.Dockerfile .` from the repository root; the module is named by
# the image tag, not by anything in this file.
#
#   docker build -f docker/jre-wolfi.Dockerfile \
#       --build-arg OCI_TITLE=embabel-smith-studio \
#       -t embabel-smith-studio:jre-wolfi .
#
# The base carries the headless JRE and curl (the healthcheck only); the application is a jar, so
# the entrypoint assembles `java -jar` around it and the JVM becomes PID 1 to receive SIGTERM.
FROM cgr.dev/chainguard/wolfi-base

ARG OCI_TITLE=embabel-smith
ARG OCI_SOURCE=
ARG OCI_REVISION=
ARG OCI_VERSION=
ARG OCI_DESCRIPTION="Embabel Smith surface: a JVM runtime on a wolfi base"
LABEL org.opencontainers.image.title="$OCI_TITLE" \
      org.opencontainers.image.source="$OCI_SOURCE" \
      org.opencontainers.image.revision="$OCI_REVISION" \
      org.opencontainers.image.version="$OCI_VERSION" \
      org.opencontainers.image.description="$OCI_DESCRIPTION" \
      org.opencontainers.image.licenses="Apache-2.0"

# openjdk-25-jre-headless matches the repository's Java 25; curl is for the HEALTHCHECK only. No
# wolfi openjdk package wires a /usr/bin/java launcher — the binary lands under
# /usr/lib/jvm/java-<major>-openjdk/bin with no symlink — so the link is made here, resolved at
# build time rather than hardcoding the directory. Wolfi ships no useradd, so the smith entries are
# hand-written, mirroring the native images.
RUN apk add --no-cache openjdk-25-jre-headless curl \
    && ln -s "$(find /usr/lib/jvm -name java -type f -path '*/bin/java' | head -1)" /usr/bin/java \
    && printf 'smith:x:10001:10001::/home/smith:/sbin/nologin\n' >> /etc/passwd \
    && printf 'smith:x:10001:\n' >> /etc/group \
    && mkdir -p /opt/smith/specs /home/smith/.embabel-smith \
    && chown -R smith:smith /opt/smith /home/smith

# The exec jar the build script staged. A repackaged Boot jar carries the module's classes under
# BOOT-INF/classes and its frontend bundle as a registered resource, so `java -jar` boots the same
# surface the native image serves.
COPY --chown=smith:smith docker/.staging/app /opt/smith/app.jar
COPY --chown=smith:smith NOTICE LICENSE /opt/smith/

WORKDIR /opt/smith
USER smith

# The same environment the native images set: a port, the profile name that has no config file
# anywhere (see docker/README.md), and a spec source that names the empty directory the image
# carries — mounting the repository's specs over it is the normal way to give a runtime something
# to serve.
ENV SERVER_PORT=8080 \
    SPRING_PROFILES_ACTIVE=container \
    EMBABEL_SMITH_SOURCE="folder:/opt/smith/specs" \
    JAVA_OPTS=""

EXPOSE 8080

# A listening check, not a surface check: any HTTP answer means the JVM is up and the servlet host
# bound the port, and docker/smoke.sh is what proves the surface itself answers. msteams has no GET
# route at all, so a per-module endpoint probe would not generalise; the native images keep their
# precise probes, these carry one that holds for all six.
HEALTHCHECK --interval=15s --timeout=3s --start-period=90s --retries=5 \
    CMD curl -s -o /dev/null "http://127.0.0.1:${SERVER_PORT}/" || exit 1

# JAVA_OPTS is word-split by the shell, so `-e JAVA_OPTS=-Xmx512m` reaches the JVM; unset, it is
# empty and the JVM sizes its heap from the container's cgroup limit.
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /opt/smith/app.jar \"$@\""]
