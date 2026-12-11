#!/usr/bin/env bash

set -euo pipefail
cd "$(dirname "$0")"
# shellcheck disable=SC1091
. ./embabel-smith-cli.sh

timeout_s="${EMBABEL_SMITH_PARITY_TIMEOUT:-2700}"
flow="${EMBABEL_SMITH_PARITY_FLOW:-agentic}"
case "$flow" in
  agentic) flow_pack="builder-agentic-blueprint, two steps, host-side checks" ;;
  harness) flow_pack="builder-harness, three steps: survey, decide what to read next, draft" ;;
  *)
    echo "EMBABEL_SMITH_PARITY_FLOW must be agentic or harness, not '$flow'" >&2
    exit 2 ;;
esac
inputs=("$@")
if [ ${#inputs[@]} -eq 0 ]; then
  inputs=(parcel-claims Sentinel TradingAgents)
fi

embabel_smith_load_endpoint_env

# The three inputs the prior record used, at the paths it used them. Two are examples; the third
# is the builder's own test blueprint, which is where that record read it from.
parity_dir() {
  local slug="$1"
  case "$(echo "$slug" | tr '[:upper:]' '[:lower:]')" in
    parcel-claims | parcelclaims)
      echo "$EMBABEL_SMITH_ROOT/modules/builder/embabel-smith-builder/src/test/resources/blueprints/parcel-claims" ;;
    *) blueprint_dir "$slug" ;;
  esac
}

echo "flow      : ${flow} (${flow_pack})"
echo "timeout   : ${timeout_s}s per build (EMBABEL_SMITH_PARITY_TIMEOUT)"
echo "endpoint  : ${OPENAI_CUSTOM_BASE_URL:-unset} / model ${EMBABEL_MODELS_DEFAULT_LLM:-default-llm}"
echo "bar       : 2 of 3 built, from the java arm of the prior parity record"
echo

# The classpath is resolved once, here, rather than per build: `timeout` cannot exec a shell
# function, so the loop below runs `java` directly and cannot call run_embabel_smith. Compiling and
# resolving up front also means a build is not cut short by the classpath resolution landing
# inside its own timeout.
echo "classpath : resolving the builder and its dependencies"
EMBABEL_SMITH_JCP="$EMBABEL_SMITH_ROOT/$BUILDER_MODULE/target/classes:$(smith_classpath)"
echo

summary=()
worst=0
for slug in "${inputs[@]}"; do
  docs="$(parity_dir "$slug")"
  if [ ! -d "$docs" ]; then
    echo "No blueprint directory at $docs — available:" >&2
    ls -1 "$EMBABEL_SMITH_ROOT/examples/blueprints" >&2
    exit 2
  fi

  out_dir="$EMBABEL_SMITH_ROOT/examples/out/$(basename "$docs")/$flow"
  mkdir -p "$out_dir"
  echo "==> $slug  ($docs)"

  # The same harness the prior parity record used: a hard timeout around a plain `java -cp` of
  # the builder, because a build that the endpoint has stalled can sit there indefinitely and an
  # untimed batch is how an afternoon disappears.
  #
  # Pack loading does not depend on where the build starts: each pack generator addresses its pack through
  # core/BuilderPackPaths, which resolves it as a classpath resource under the module's
  # src/main/resources/specs. The cd into the module is the harness's standing convention, not a
  # requirement — --docs, --out and the classpath are all absolute — so a "failed to load the builder
  # pack" line here now means the build failed, not that the harness was standing in the wrong directory.
  set +e
  (cd "$EMBABEL_SMITH_ROOT/$BUILDER_MODULE" && timeout -k 30 "$timeout_s" \
    java -cp "$EMBABEL_SMITH_JCP" "$BUILDER_MAIN" build --docs "$docs" \
      --target agent-spec \
      --technique single-shot \
      --flow "$flow" \
      --out "folder:$out_dir/published" \
      --overwrite) \
    >"$out_dir/build.log" 2>&1
  exit_code=$?
  set -e
  embabel_smith_write_report "$out_dir/build.log" "$out_dir/report.md"
  echo "$exit_code" >"$out_dir/exit.txt"

  if [ "$exit_code" -eq 124 ] || [ "$exit_code" -eq 137 ]; then
    echo "    cut off by the ${timeout_s}s timeout — this one is NOT a verdict." >&2
    worst=1
  fi

  # The three columns the prior record counted, by the same log patterns so the numbers are
  # comparable rather than merely similar. The fourth separates the two things a zero in the
  # third column can mean: a step that was offered tools and declined them, which is the
  # recorded failure mode, and a step that never started a loop at all.
  answered=$(grep -c 'received LLM response' "$out_dir/build.log" 2>/dev/null || true)
  spent=$(grep -cE 'Retry attempt|timed out after' "$out_dir/build.log" 2>/dev/null || true)
  # Underscores included, deliberately, and this column is not comparable with the prior record's.
  # The pattern here used to be 'calling tool [A-Za-z]+\(', which cannot match a snake_case name —
  # and every tool a build actually reaches is snake_case (read_doc, list_docs, list_packs,
  # rank_packs, assemble_corpus, scan_spec, and the derived <skill>_<file> names). It printed 0
  # against logs holding 386, 183, 50 and 13 calls, so a zero in this column in any earlier run
  # said nothing about whether the step used its tools.
  tool_calls=$(grep -cE 'calling tool [A-Za-z_][A-Za-z0-9_]*\(' "$out_dir/build.log" 2>/dev/null || true)
  offered=$(grep -cE 'starting tool loop \[[^]]' "$out_dir/build.log" 2>/dev/null || true)
  verdict="exit $exit_code"
  # Anchored on the agent-spec report's first word: BuildResult.report() prints "BUILD OK:" and "BUILD
  # BLOCKED at". The skill target's SkillBuildResult.report() (skill/SkillBuildResult.java:74,98) prints
  # "SKILL BUILD OK:" and "SKILL BUILD BLOCKED at", which neither ^BUILD pattern matches — so widening
  # this script to --target skill means adding both strings here first, or every skill run counts as
  # neither BUILT nor BLOCKED and the built count, which is the bar, quietly reads 0.
  if grep -q '^BUILD OK' "$out_dir/report.md" 2>/dev/null; then
    verdict="BUILT"
  elif grep -q '^BUILD BLOCKED' "$out_dir/report.md" 2>/dev/null; then
    verdict="BLOCKED at $(sed -n 's/^BUILD BLOCKED at \([a-z]*\).*/\1/p' "$out_dir/report.md" | head -1)"
  fi
  summary+=("$(printf '%-14s %-24s answered=%-4s spent=%-4s offered=%-3s tool calls=%s' \
    "$slug" "$verdict" "${answered:-0}" "${spent:-0}" "${offered:-0}" "${tool_calls:-0}")")
  echo "    $verdict, answered=${answered:-0} spent-without-answer=${spent:-0} \
steps-offered-tools=${offered:-0} tool-calls=${tool_calls:-0}"
  echo "    report: $out_dir/report.md"
done

echo
echo "--- parity summary (built count is the bar, cost is the price) ---------"
built=0
for line in "${summary[@]}"; do
  echo "  $line"
  case "$line" in *BUILT*) built=$((built + 1)) ;; esac
done
echo
echo "built ${built} of ${#inputs[@]} against a bar of 2/3."
if [ "$built" -ge 2 ]; then
  echo "Output parity holds. Whether the flip is justified is a separate question: check the"
  echo "answered-call column against the java arm's 9-14 before arguing it is."
else
  echo "Output parity does not hold on this run. The default stays --flow java, and the reason"
  echo "is recorded here rather than in a prompt fix someone tries next."
fi
exit "$worst"
