#!/usr/bin/env bash
# Generated hints only — copy into builder-traced-hints/; the hand-written builder-native-hints/ is never regenerated.
set -euo pipefail

DIR=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
REPO=$(cd "$DIR/.." && pwd)

# A GraalVM JDK is the one that ships the tracing agent; llm.env may well JAVA_HOME elsewhere,
# so this is a fixed default rather than a fallback.
GRAAL_HOME=${GRAAL_HOME:-$HOME/.sdkman/candidates/java/25-graalce}
test -x "$GRAAL_HOME/bin/java" || { echo "no GraalVM at $GRAAL_HOME (sdk install java 25-graalce)"; exit 1; }
export JAVA_HOME="$GRAAL_HOME"
export PATH="$JAVA_HOME/bin:$PATH"

OUT=${OUT:-/tmp/embabel-smith-hints}
MODULE=$REPO/modules/builder/embabel-smith-builder
CP="$MODULE/target/classes:$(cat "${CP_FILE:-/tmp/embabel-smith-cp.txt}")"

rm -rf "$OUT"
mkdir -p "$OUT"

# The agent writes on JVM exit, so every invocation below contributes; a failing run is not a
# reason to stop collecting.
run() {
	echo "### embabel-smith $*"
	"$JAVA_HOME/bin/java" \
		-agentlib:native-image-agent=config-merge-dir="$OUT" \
		-cp "$CP" org.iromu.embabel.smith.builder.EmbabelSmithBuilderApplication "$@" || true
}

cd "$REPO"
run
run build --help
run blueprint --help
run build "An analyst reads a market brief and writes a one paragraph summary." \
	--out "folder:/tmp/embabel-smith-hints-out" --max-refine 0

# The offline suite covers the validate / write / publish and security paths, which no single
# CLI invocation reaches. `verify` because the integration tests are failsafe *ITs at the
# integration-test phase — `test` alone would stop tracing them. Both plugins fork their own
# JVM and read the same argLine, hence JAVA_HOME above.
./mvnw -q verify -pl :embabel-smith-builder \
	-DargLine="-agentlib:native-image-agent=config-merge-dir=$OUT" || true

python3 - "$OUT/reachability-metadata.json" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
print("collected:", len(d.get("reflection", [])), "reflection entries,",
      len(d.get("resources", [])), "resource globs")
print("->", sys.argv[1])
PY
