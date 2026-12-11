#!/usr/bin/env bash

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

CLASSES="$PWD/../../../embabel-smith-common/target/classes"
if [ ! -d "$CLASSES" ]; then
  echo "embabel-smith-common is not compiled — no $CLASSES." >&2
  echo "Run: make -C ../../.. compile   (or ./mvnw -q -pl embabel-smith-common -am compile -o)" >&2
  exit 2
fi

CP_FILE="$(mktemp)"
trap 'rm -f "$CP_FILE"' EXIT

# The validator reads YAML, so its own dependencies are needed alongside its classes. Resolved
# offline against the local repository; a fresh machine without them needs one online resolve.
if ! (cd "$PWD/../../.." && ./mvnw -q -o -pl embabel-smith-common dependency:build-classpath \
      -Dmdep.outputFile="$CP_FILE" -DincludeScope=runtime) 2>/dev/null; then
  echo "Could not resolve the embabel-smith-common classpath offline." >&2
  exit 2
fi

java -cp "$CLASSES:$(cat "$CP_FILE")" CheckSpecs.java "$target"
