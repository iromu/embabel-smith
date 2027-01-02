#!/usr/bin/env bash
# Author: Ivan Rodriguez
#
# Build the three image groups (native, jre-wolfi, jre-noble) on this machine and optionally push
# them to GHCR and Docker Hub. docker/README.md documents the groups, their tag suffixes and each
# group's run-time contract; this is the workstation entry point that CI's docker.yml mirrors.
#
# Usage: docker/build-images.sh <native|wolfi|buildpacks|all> [--push] [--smoke]
#   --push needs DOCKERHUB_USERNAME and both registries logged in; VERSION, NATIVE_HEAP, BUILDER
#   and GHCR_OWNER override the defaults. Without --push nothing leaves the machine.

set -euo pipefail

# The six image-bearing modules, named after their artifact ID. runtime-tui is excluded — a
# terminal app, not an image.
MODULES=(studio runtime-a2a runtime-a2ui admin-server runtime-copilotkit runtime-msteams)
module_dir() {
	case "$1" in
	studio) echo "modules/studio" ;;
	admin-server) echo "modules/admin/admin-server" ;;
	*) echo "modules/runtime/$1" ;;
	esac
}

GROUP="${1:-}"
shift || true
PUSH=0
SMOKE=0
for arg in "$@"; do
	case "$arg" in
	--push) PUSH=1 ;;
	--smoke) SMOKE=1 ;;
	*) echo "unknown argument: $arg" >&2; exit 2 ;;
	esac
done

if [ -z "$GROUP" ]; then
	echo "usage: docker/build-images.sh <native|wolfi|buildpacks|all> [--push] [--smoke]" >&2
	exit 2
fi
case "$GROUP" in
native | wolfi | buildpacks | all) ;;
*) echo "unknown group: $GROUP (want native, wolfi, buildpacks or all)" >&2; exit 2 ;;
esac

# The repository root, so the script runs from anywhere.
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

# The version rides the root pom, so a version bump never leaves this script stale.
VERSION="${VERSION:-$(awk -F'[<>]' '/<version>/{print $3; exit}' pom.xml)}"
NATIVE_HEAP="${NATIVE_HEAP:-48g}"
BUILDER="${BUILDER:-paketobuildpacks/builder-noble-java-tiny}"
GHCR_OWNER="${GHCR_OWNER:-iromu}"
GHCR_REGISTRY="ghcr.io"
DOCKERHUB_REGISTRY="docker.io"

BUILD_BASE_IMAGE="$GHCR_REGISTRY/$GHCR_OWNER/embabel-smith-build-base:latest"
STAGING_DIR="docker/.staging"

# oci_build_args echoes the --build-arg flags the per-module and wolfi Dockerfiles take, so a local
# image carries the same provenance a CI image would.
oci_build_args() {
	local module="$1"
	echo "--build-arg" "OCI_TITLE=embabel-smith-$module"
	echo "--build-arg" "OCI_SOURCE=https://github.com/$GHCR_OWNER/embabel-smith"
	echo "--build-arg" "OCI_REVISION=$(git rev-parse HEAD 2>/dev/null || echo unknown)"
	echo "--build-arg" "OCI_VERSION=$VERSION"
}

require_dockerhub_username() {
	if [ -z "${DOCKERHUB_USERNAME:-}" ]; then
		echo "--push needs DOCKERHUB_USERNAME set to the Docker Hub account; refusing to guess." >&2
		exit 1
	fi
}

# --- the exec jars ------------------------------------------------------------
# One Maven pass builds all six -exec.jar, shared by the wolfi and buildpacks groups so `all`
# builds them once. -am is what makes the single-module goals resolve: the dependencies are built
# in the reactor, never looked up in ~/.m2 or the (401) remote.
JARS_BUILT=0
build_jars() {
	[ "$JARS_BUILT" = 1 ] && return 0
	echo "jars: building the six exec jars (one Maven pass, -am)"
	./mvnw -B -ntp package -DskipTests \
		-pl modules/studio,modules/admin/admin-server,modules/runtime/runtime-a2a,modules/runtime/runtime-a2ui,modules/runtime/runtime-copilotkit,modules/runtime/runtime-msteams \
		-am
	JARS_BUILT=1
}

# --- native ------------------------------------------------------------------
# Each image is built by its own thin Dockerfile, which compiles that one module on the shared
# toolchain base and probes the binary before packaging. The base is built once if absent; the
# heap cap rides as a build-arg because a shell's env never reaches the RUN inside an image build.
build_native() {
	if ! docker image inspect "$BUILD_BASE_IMAGE" >/dev/null 2>&1; then
		echo "native: toolchain base not present locally — building it (one-time, ~300 MB GraalVM)"
		docker build -q -f docker/build-base.Dockerfile -t "$BUILD_BASE_IMAGE" .
	fi
	for module in "${MODULES[@]}"; do
		echo "native: building embabel-smith-$module:native (heap cap $NATIVE_HEAP)"
		# shellcheck disable=SC2046
		docker build -q -f "docker/$module.Dockerfile" \
			--build-arg "NATIVE_IMAGE_HEAP=$NATIVE_HEAP" \
			$(oci_build_args "$module") \
			-t "embabel-smith-$module:native" .
	done
}

# --- jre-wolfi ---------------------------------------------------------------
# Each exec jar is staged at docker/.staging/app — the name carries no .jar suffix because
# .dockerignore excludes *.jar from the build context — and the one generic Dockerfile packages it.
build_wolfi() {
	build_jars
	mkdir -p "$STAGING_DIR"
	for module in "${MODULES[@]}"; do
		local jar
		jar="$(module_dir "$module")/target/$module-$VERSION-exec.jar"
		if [ ! -f "$jar" ]; then
			echo "wolfi: missing $jar — did the Maven pass build it?" >&2
			exit 1
		fi
		echo "wolfi: building embabel-smith-$module:jre-wolfi from $(basename "$jar")"
		cp "$jar" "$STAGING_DIR/app"
		# shellcheck disable=SC2046
		docker build -q -f docker/jre-wolfi.Dockerfile \
			$(oci_build_args "$module") \
			--build-arg "OCI_DESCRIPTION=Embabel Smith $module: a JVM runtime on a wolfi base" \
			-t "embabel-smith-$module:jre-wolfi" .
	done
	rm -rf "$STAGING_DIR"
}

# --- jre-noble ---------------------------------------------------------------
# pack drives Docker's BuildKit and the Paketo builder — the same tool CI runs, so a local pass and
# a pipeline pass mean one thing. The exec jar is staged alone (with its .jar extension, which pack
# reads directly — .dockerignore does not apply here) so the buildpacks see one unambiguous jar.
build_buildpacks() {
	build_jars
	for module in "${MODULES[@]}"; do
		local jar stage_dir
		jar="$(module_dir "$module")/target/$module-$VERSION-exec.jar"
		if [ ! -f "$jar" ]; then
			echo "buildpacks: missing $jar — did the Maven pass build it?" >&2
			exit 1
		fi
		stage_dir="$(mktemp -d)"
		cp "$jar" "$stage_dir/app.jar"
		echo "buildpacks: building embabel-smith-$module:jre-noble via pack ($BUILDER)"
		pack build "embabel-smith-$module:jre-noble" --path "$stage_dir" --builder "$BUILDER" >/dev/null
		rm -rf "$stage_dir"
	done
}

# --- push --------------------------------------------------------------------
# Tag each built image for both registries and push. The moving <suffix> tag tracks the latest of
# that group; <version>-<suffix> pins it.
push_images() {
	require_dockerhub_username
	local suffix="$1"
	local module image registry_path
	for module in "${MODULES[@]}"; do
		image="embabel-smith-$module:$suffix"
		docker image inspect "$image" >/dev/null 2>&1 || {
			echo "push: $image not built; skipping (build the group first)" >&2
			continue
		}
		for registry_path in \
			"$GHCR_REGISTRY/$GHCR_OWNER/embabel-smith-$module" \
			"$DOCKERHUB_REGISTRY/$DOCKERHUB_USERNAME/embabel-smith-$module"; do
			docker tag "$image" "$registry_path:$suffix"
			docker tag "$image" "$registry_path:$VERSION-$suffix"
			docker push -q "$registry_path:$suffix"
			docker push -q "$registry_path:$VERSION-$suffix"
			echo "push: $registry_path:$suffix and :$VERSION-$suffix"
		done
	done
}

# --- smoke -------------------------------------------------------------------
smoke_images() {
	local suffix="$1"
	echo "smoke: running docker/smoke.sh against the :$suffix images"
	STUDIO_IMAGE="embabel-smith-studio:$suffix" \
		RUNTIME_IMAGE="embabel-smith-runtime-a2a:$suffix" \
		A2UI_IMAGE="embabel-smith-runtime-a2ui:$suffix" \
		ADMIN_IMAGE="embabel-smith-admin-server:$suffix" \
		COPILOTKIT_IMAGE="embabel-smith-runtime-copilotkit:$suffix" \
		MSTEAMS_IMAGE="embabel-smith-runtime-msteams:$suffix" \
		bash docker/smoke.sh
}

# --- main --------------------------------------------------------------------
case "$GROUP" in
native)
	build_native
	[ "$PUSH" = 1 ] && push_images native
	[ "$SMOKE" = 1 ] && smoke_images native
	;;
wolfi)
	build_wolfi
	[ "$PUSH" = 1 ] && push_images jre-wolfi
	[ "$SMOKE" = 1 ] && smoke_images jre-wolfi
	;;
buildpacks)
	if [ "$SMOKE" = 1 ]; then
		echo "buildpacks: --smoke does not apply — docker/smoke.sh does not cover this group; CI verifies it with a /actuator/health boot check" >&2
		exit 2
	fi
	build_buildpacks
	[ "$PUSH" = 1 ] && push_images jre-noble
	;;
all)
	build_native
	build_wolfi
	build_buildpacks
	[ "$PUSH" = 1 ] && { push_images native; push_images jre-wolfi; push_images jre-noble; }
	[ "$SMOKE" = 1 ] && { smoke_images native; smoke_images jre-wolfi; }
	;;
esac

echo "done: $GROUP image(s) built$([ "$PUSH" = 1 ] && echo ' and pushed')"
