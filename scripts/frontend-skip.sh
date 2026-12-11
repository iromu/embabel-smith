#!/usr/bin/env bash
# Author: Ivan Rodriguez
# Prints "skip" when the frontend trees still match their stamps, else "build";
# "record" rewrites the stamps after a build. An optional second argument limits
# check/record to that one module, so one tree's change does not rebuild the others.
# The stamp lives in frontend/target (gitignored, excluded from the hash), so any
# source change forces a rebuild.
set -euo pipefail
cd "$(dirname "$0")/.."

MODULES="modules/embabel-smith-studio modules/runtime/embabel-smith-runtime-a2ui poc/poc-28-a2ui-generic-ui"

hash_of() {
    {
        cat "$1/pom.xml"
        find "$1/frontend" -type f \
            -not -path '*/node/*' -not -path '*/node_modules/*' \
            -not -path '*/target/*' -not -path '*/shots/*' -print0 \
            | sort -z | xargs -0 cat
    } | sha1sum | cut -d' ' -f1
}

targets="${2:-$MODULES}"

case "${1:-check}" in
    check)
        for m in $targets; do
            stamp="$m/frontend/target/frontend-hash"
            if [ ! -f "$stamp" ] || [ "$(cat "$stamp")" != "$(hash_of "$m")" ]; then
                echo build
                exit 0
            fi
        done
        echo skip
        ;;
    record)
        for m in $targets; do
            mkdir -p "$m/frontend/target"
            hash_of "$m" >"$m/frontend/target/frontend-hash"
        done
        ;;
    *)
        echo "usage: $0 check|record [module]" >&2
        exit 2
        ;;
esac
