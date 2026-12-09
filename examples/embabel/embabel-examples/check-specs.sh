#!/usr/bin/env bash
#
# check-specs.sh — validate every pack in this directory with the project's own validator.
#
# Runs smith-common's AgentSpecValidator over each directory that carries a manifest.yml, so a
# hand-written pack is checked against the format's nine invariants rather than read by eye. The
# checks that matter here are the ones a hand-written pack trips: a key the format does not
# implement (UNKNOWN_STEP_KEY), a type no types/ file declares (DANGLING_TYPE_REF), a declared
# input its prompt never names (PROMPT_IGNORES_DECLARED_INPUT), and a goal that is not exported.
#
# Usage:
#   ./check-specs.sh                 # every pack under this directory
#   ./check-specs.sh horoscope        # one example's packs
#   ./check-specs.sh ../../agent-specs   # any other pack tree
#
# Needs smith-common compiled: `make -C ../../.. compile` or `./mvnw -q -pl smith-common
# -am compile -o`. Advisory findings are printed but do not fail a pack — `isValid()` is the
# absence of errors, and an advisory is a fact about a deployable pack (a declaration the
# runtime ignores, a file a rewrite would drop).

set -euo pipefail
INVOKED_AT="$PWD"
cd "$(dirname "$0")"

# A path argument is taken from where the script was invoked, not from this directory — a
# `./examples/embabel/embabel-examples/check-specs.sh agent-specs` from the repository root means the
# repository's agent-specs. A name that exists beside the script wins, which is how
# `./check-specs.sh horoscope` reaches one example.
target="${1:-.}"
case "$target" in
  /*) ;;
  .) target="$PWD" ;;
  *)
    if [ -e "$target" ]; then target="$PWD/$target"
    elif [ -e "$INVOKED_AT/$target" ]; then target="$INVOKED_AT/$target"
    else
      echo "No such directory: $1" >&2
      echo "Checked $PWD and $INVOKED_AT." >&2
      exit 2
    fi ;;
esac
[ -d "$target" ] || { echo "Not a directory: $target" >&2; exit 2; }

CLASSES="$PWD/../../../smith-common/target/classes"
if [ ! -d "$CLASSES" ]; then
  echo "smith-common is not compiled — no $CLASSES." >&2
  echo "Run: make -C ../../.. compile   (or ./mvnw -q -pl smith-common -am compile -o)" >&2
  exit 2
fi

CP_FILE="$(mktemp)"
trap 'rm -f "$CP_FILE"' EXIT

# The validator reads YAML, so its own dependencies are needed alongside its classes. Resolved
# offline against the local repository; a fresh machine without them needs one online resolve.
if ! (cd "$PWD/../../.." && ./mvnw -q -o -pl smith-common dependency:build-classpath \
      -Dmdep.outputFile="$CP_FILE" -DincludeScope=runtime) 2>/dev/null; then
  echo "Could not resolve the smith-common classpath offline." >&2
  exit 2
fi

java -cp "$CLASSES:$(cat "$CP_FILE")" CheckSpecs.java "$target"
