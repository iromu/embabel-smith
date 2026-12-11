#!/usr/bin/env bash

set -euo pipefail
cd "$(dirname "$0")"
# shellcheck disable=SC1091
. ./embabel-smith-cli.sh

blueprint="${1:-}"
if [ -z "$blueprint" ]; then
  echo "Usage: ./generate-skill.sh <blueprint> [-- <extra embabel-smith build args>]" >&2
  ls -1 "$EMBABEL_SMITH_ROOT/examples/blueprints" >&2
  exit 2
fi
shift
docs="$(blueprint_dir "$blueprint")"
# Same contract as generate-spec.sh: everything after a literal `--` goes to `embabel-smith build`, and
# the `--` itself is consumed here. Passing it on would be read by picocli as end-of-options,
# which turns the flags after it into unknown positional arguments and fails the run at startup.
extra=()
while [ $# -gt 0 ]; do
  case "$1" in
    --) shift; extra=("$@"); break ;;
    *) extra+=("$1"); shift ;;
  esac
done

embabel_smith_load_endpoint_env

out_dir="$EMBABEL_SMITH_ROOT/examples/out/$(basename "$docs")/skill"
mkdir -p "$out_dir"

echo "blueprint : $docs"
echo "target    : skill"
echo "output    : $out_dir"
echo "endpoint  : $OPENAI_CUSTOM_BASE_URL / model ${EMBABEL_MODELS_DEFAULT_LLM:-default-llm}"
echo

set +e
run_embabel_smith build --docs "$docs" \
  --target skill \
  --out "folder:$out_dir/published" \
  --overwrite \
  ${extra[@]+"${extra[@]}"} \
  >"$out_dir/build.log" 2>&1 &
cli_pid=$!
# embabel_smith_progress blocks here until the build exits; `wait` in the current shell (not inside
# $(...), whose subshell cannot see this child) then gives its real exit code.
embabel_smith_progress "$out_dir/build.log" "$cli_pid"
exit_code=0
wait "$cli_pid" || exit_code=$?
embabel_smith_write_report "$out_dir/build.log" "$out_dir/report.md"
set -e

echo "$exit_code" >"$out_dir/exit.txt"
echo
echo "--- build report -----------------------------------------------------"
if [ -s "$out_dir/report.md" ]; then
  cat "$out_dir/report.md"
else
  # The CLI prints its report only when a build reaches a verdict. An empty report means the
  # JVM died before one — a bad endpoint, a context that would not start — so say so and
  # show the end of the log instead of an empty screen.
  echo "(no build report — the CLI reached no verdict. Last lines of build.log:)"
  tail -20 "$out_dir/build.log"
fi
echo
if [ "$exit_code" -eq 0 ]; then
  echo "==> published: $out_dir/published"
elif [ -s "$out_dir/report.md" ]; then
  echo "==> blocked or failed (exit $exit_code) — report.md names the stage and the reason." >&2
else
  echo "==> no verdict reached (exit $exit_code) — build.log holds the whole stream." >&2
fi
exit "$exit_code"
