# syntax=docker/dockerfile:1
# Author: Ivan Rodriguez
#
# The shared toolchain base: the GraalVM native-image compiler plus the build tools the analysis
# shells out to, and nothing else — no project code. The six per-module Dockerfiles start FROM this
# image and compile one module each, so the ~300 MB GraalVM download happens once — `make docker-base`
# builds it locally — instead of once per module build.
#
#   docker build -f docker/build-base.Dockerfile -t ghcr.io/iromu/embabel-smith-build-base:latest .
#
# No usable GraalVM image exists — jdk-community:25 carries no native-image — so the compiler comes
# from the same graalvm-ce-builds artifact binary.yml downloads, keeping container and CI on one
# version. --strip-components=1 is required: the archive's top directory carries a build number.
# build-essential and zlib1g-dev are not optional — the analysis ends by shelling out to gcc, and
# native-image always passes -lz; both failure modes read as a broken GraalVM. libatomic1 is for
# the frontend's Node binary. linux-x64 is hard-coded: the pipeline is linux/amd64 only.
# The graal-* archives name the JDK version and innovation number, not the GraalVM version, so
# both pins travel together: 25.6.5.1 ships as jdk 25.0.5.1, innovation 6.
FROM debian:12-slim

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
