#!/usr/bin/env bash
# Author: Ivan Rodriguez
# Prints "skip" when every frontend tree still matches its stamp, else "build";
# "record" rewrites the stamps after a build. The stamp lives in frontend/target
# (gitignored, excluded from the hash), so any source change forces a rebuild.
set -euo pipefail
cd "$(dirname "$0")/.."

MODULES="prod/embabel-smith-studio prod/embabel-smith-runtime-a2ui poc/poc-28-a2ui-generic-ui"

hash_of() {
    {
        cat "$1/pom.xml"
        find "$1/frontend" -type f \
            -not -path '*/node/*' -not -path '*/node_modules/*' \
            -not -path '*/target/*' -not -path '*/shots/*' -print0 \
            | sort -z | xargs -0 cat
    } | sha1sum | cut -d' ' -f1
}

case "${1:-check}" in
    check)
        for m in $MODULES; do
            stamp="$m/frontend/target/frontend-hash"
            if [ ! -f "$stamp" ] || [ "$(cat "$stamp")" != "$(hash_of "$m")" ]; then
                echo build
                exit 0
            fi
        done
        echo skip
        ;;
    record)
        for m in $MODULES; do
            mkdir -p "$m/frontend/target"
            hash_of "$m" >"$m/frontend/target/frontend-hash"
        done
        ;;
    *)
        echo "usage: $0 check|record" >&2
        exit 2
        ;;
esac
