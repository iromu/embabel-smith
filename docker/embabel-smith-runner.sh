#!/bin/sh
# Author: Ivan Rodriguez
#
# The runtime is a service that takes no run arguments — this script posts it message/send over HTTP.
# There is no JAVA_OPTS: a native binary sizes itself from the container's cgroup, reading -XX: flags as arguments.

set -euo pipefail

ROOT="${EMBABEL_SMITH_HOME:-/opt/smith}"
# Two products, one per module. The builder's is a command-line program, so it is invoked directly;
# the runtime's is a service, so the only thing this script does with its binary is start it. The
# builder's binary is renamed on the way in so this entrypoint keeps the name the image's ENTRYPOINT
# already uses.
RUNTIME_BIN="$ROOT/bin/runtime"
BUILDER_BIN="$ROOT/bin/builder"

# Where the agents leg sends its request. The compose default is the service name; a host run
# against a runtime started by hand overrides it (http://127.0.0.1:18090).
EMBABEL_SMITH_RUNTIME_URL="${EMBABEL_SMITH_RUNTIME_URL:-http://runtime:8080}"

EMBABEL_SMITH_AGENT_SOURCE="${EMBABEL_SMITH_AGENT_SOURCE:-$ROOT/samples/agents}"
EMBABEL_SMITH_AGENT_GOAL="${EMBABEL_SMITH_AGENT_GOAL:-}"
EMBABEL_SMITH_AGENT_INPUT="${EMBABEL_SMITH_AGENT_INPUT:-Explain how a coffee machine works}"
EMBABEL_SMITH_SKILL_DIR="${EMBABEL_SMITH_SKILL_DIR:-$ROOT/samples/skills}"
EMBABEL_SMITH_SKILL_REQUEST="${EMBABEL_SMITH_SKILL_REQUEST:-What can this skill do for me?}"
EMBABEL_SMITH_TRUST_TIER="${EMBABEL_SMITH_TRUST_TIER:-standard}"

# The CLI wants a source URI, not a path: `folder:` or `git:`, and it refuses a bare path with
# "spec source URI '...' has no scheme". A bare path is also the natural thing to set from a
# -v mount, so it is accepted here and given the scheme it meant rather than failing on syntax.
case "$EMBABEL_SMITH_AGENT_SOURCE" in
	folder:* | git:*) ;;
	*) EMBABEL_SMITH_AGENT_SOURCE="folder:$EMBABEL_SMITH_AGENT_SOURCE" ;;
esac

java_runtime() {
	exec "$RUNTIME_BIN" "$@"
}

java_builder() {
	exec "$BUILDER_BIN" "$@"
}

# A model call is the only thing that can answer either leg, and the failure mode without one is
# an endpoint error buried in a Spring start-up log, so it is worth saying up front.
endpoint_note() {
	if [ -z "${OPENAI_CUSTOM_BASE_URL:-}${OPENAI_API_KEY:-}${ANTHROPIC_API_KEY:-}${GEMINI_API_KEY:-}" ]; then
		echo "note: no model endpoint is configured, so this leg will fail at the model call." >&2
		echo "note: set OPENAI_CUSTOM_BASE_URL, OPENAI_CUSTOM_API_KEY, OPENAI_CUSTOM_MODELS" >&2
		echo "note: and EMBABEL_MODELS_DEFAULT_LLM (or use 'probe', which needs none)." >&2
	fi
}

# The agents leg's verdict on a body, kept apart from the request that produced it so the
# scoring is checkable against canned bodies: an envelope of any kind means the leg's own job —
# reaching the served surface — is done, and what the service decided about the run is reported
# rather than re-decided.
score_agents_response() {
	case "$1" in
	*'"jsonrpc"'*)
		case "$1" in
			*'"state":"completed"'*) echo "-- agents: ok, the run completed (output above)" ;;
			*'"state":"failed"'*) echo "-- agents: the service refused the run (reason above)" ;;
			*) echo "-- agents: the service answered with a JSON-RPC envelope (body above)" ;;
		esac
	;;
	*)
		echo "-- agents: no JSON-RPC answer from $EMBABEL_SMITH_RUNTIME_URL/a2a" >&2
		return 1
		;;
	esac
}

leg_agents() {
	local input="${1:-$EMBABEL_SMITH_AGENT_INPUT}"
	echo "== agents: message/send to $EMBABEL_SMITH_RUNTIME_URL (trust tier $EMBABEL_SMITH_TRUST_TIER)"

	# The service and this one-shot job are started by the same `docker compose up`, so the first
	# request can arrive before the runtime binds. /api/v1/platform-info is the right thing to wait
	# on: it answers with no model endpoint and no key, so the wait is about the service being up,
	# never about a secret having been passed.
	local ready=1
	for _ in $(seq 1 60); do
		curl -fsS -o /dev/null "$EMBABEL_SMITH_RUNTIME_URL/api/v1/platform-info" 2>/dev/null && { ready=0; break; }
		sleep 1
	done
	if [ "$ready" -ne 0 ]; then
		echo "-- agents: no answer from $EMBABEL_SMITH_RUNTIME_URL — is the runtime service up?" >&2
		return 2
	fi

	# Only the request travels here. The source, the tier and the trace location belong to the
	# service's environment, which is what makes this the same request a caller on the host makes.
	local esc meta=""
	esc=${input//\\/\\\\}
	esc=${esc//\"/\\\"}
	if [ -n "$EMBABEL_SMITH_AGENT_GOAL" ]; then
		local goal=${EMBABEL_SMITH_AGENT_GOAL//\\/\\\\}
		goal=${goal//\"/\\\"}
		meta=",\"metadata\":{\"goal\":\"$goal\"}"
	fi

	local response rc=0
	response=$(curl -sS -X POST "$EMBABEL_SMITH_RUNTIME_URL/a2a" \
		-H 'content-type: application/json' -H 'accept: application/json' \
		--data "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"message/send\",\"params\":{\"message\":{\"role\":\"user\",\"kind\":\"message\",\"messageId\":\"embabel-smith-runner\",\"parts\":[{\"kind\":\"text\",\"text\":\"$esc\"}]}$meta}}") ||
		rc=$?
	if [ "$rc" -ne 0 ]; then
		echo "-- agents: the request did not reach the runtime, exit $rc" >&2
		return "$rc"
	fi

	# The leg's own job is the request, not the run: it proves a container that runs no command of
	# its own can drive the served surface. It fails when nothing answered with a JSON-RPC envelope,
	# which is precisely what the compiled binary did before its inbound types were registered, and
	# otherwise reports what the service decided without re-deciding it — a completed task carries
	# the goal's output, a tier block names the capability it wanted and the tier that would allow
	# it, and an ambiguity refusal names the goals to choose between.
	printf '%s\n' "$response"
	score_agents_response "$response"
}

leg_skill() {
	local request="${1:-$EMBABEL_SMITH_SKILL_REQUEST}"
	echo "== skills: embabel-smith skill-run over $EMBABEL_SMITH_SKILL_DIR"
	local rc=0
	"$BUILDER_BIN" skill-run --skill-dir "$EMBABEL_SMITH_SKILL_DIR" "$request" || rc=$?
	if [ "$rc" -eq 0 ]; then
		echo "-- skills: ok"
	else
		echo "-- skills: failed, exit $rc" >&2
	fi
	return "$rc"
}

probe() {
	# The source is a URI, not a path, so strip the scheme before touching the filesystem — a
	# directory test against "folder:/opt/..." is a test against a name that cannot exist.
	local uri="$EMBABEL_SMITH_AGENT_SOURCE" path kind
	case "$uri" in
	folder:*)
		path="${uri#folder:}"
		kind=folder
		;;
	git:*)
		path="${uri#git:}"
		kind=git
		;;
	*)
		path="$uri"
		kind=folder
		;;
	esac

	echo "agent specs in $uri"
	local packs=0
	if [ "$kind" = git ]; then
		echo "  a git source resolves at run time; nothing to list here"
	elif [ -f "$path/manifest.yml" ]; then
		# A pack named directly. The run will refuse it — a source is a directory that CONTAINS
		# packs — so say so here rather than letting the failure arrive as "contains no agent specs".
		echo "  $(basename "$path") — a pack, not a source: point EMBABEL_SMITH_AGENT_SOURCE at its parent"
	else
		local dir
		for dir in "$path"/*/; do
			[ -f "$dir/manifest.yml" ] || continue
			packs=$((packs + 1))
			echo "  $(basename "$dir") — $(find "$dir/steps" -name '*.yml' 2>/dev/null | wc -l) step(s)"
		done
	fi
	echo "agent packs: $packs"
	echo "skills in $EMBABEL_SMITH_SKILL_DIR"
	local dir
	local skills=0
	for dir in "$EMBABEL_SMITH_SKILL_DIR"/*/; do
		[ -f "$dir/SKILL.md" ] || continue
		skills=$((skills + 1))
		echo "  $(basename "$dir") — $(find "$dir" -type f | wc -l) file(s)"
	done
	echo "skill folders: $skills"
	# Stated, not probed: this leg's job is to say what the image holds, and it has to answer that
	# with no service beside it. A missing runtime service is a compose problem, not a broken image.
	echo "runtime service (agents leg posts here): $EMBABEL_SMITH_RUNTIME_URL"
	if [ -n "${OPENAI_CUSTOM_BASE_URL:-}${OPENAI_API_KEY:-}${ANTHROPIC_API_KEY:-}${GEMINI_API_KEY:-}" ]; then
		echo "model endpoint: configured"
	else
		echo "model endpoint: not configured"
	fi
}

usage() {
	cat <<'EOF'
Modes:
  prove [INPUT]      run both legs and print a verdict (default)
  agents [INPUT]     one goal over the runtime service at EMBABEL_SMITH_RUNTIME_URL
  skill  [REQUEST]   one request over the skills in EMBABEL_SMITH_SKILL_DIR
  probe              say what the image can see; makes no model call and needs no peer
  score BODY         score a body the way the agents leg scores a response, for the check in
                     smoke.sh — it contacts nothing
  run                start the runtime binary as a service (it takes no run arguments)
  skill-run ARGS...  pass through to `embabel-smith skill-run`
  build     ARGS...  pass through to `embabel-smith build` (needs a model endpoint)
  help

The skills leg and the agents leg each need a model endpoint: OPENAI_CUSTOM_BASE_URL,
OPENAI_CUSTOM_API_KEY, OPENAI_CUSTOM_MODELS and EMBABEL_MODELS_DEFAULT_LLM — with nothing baked
into the image. The runtime service needs one too, and it is the SERVICE's environment that
decides, not this script's.
EOF
}

cmd="${1:-prove}"
[ $# -gt 0 ] && shift || true
case "$cmd" in
	prove)
		endpoint_note
		rc_agents=0
		rc_skill=0
		leg_agents "${1:-}" || rc_agents=$?
		echo
		leg_skill "${1:-}" || rc_skill=$?
		echo
		echo "== verdict"
		printf '   agent specs : %s\n' "$([ "$rc_agents" -eq 0 ] && echo ran || echo "failed ($rc_agents)")"
		printf '   skill folder: %s\n' "$([ "$rc_skill" -eq 0 ] && echo loaded || echo "failed ($rc_skill)")"
		[ "$rc_agents" -eq 0 ] && [ "$rc_skill" -eq 0 ]
		;;
	agents) leg_agents "${1:-}" ;;
	skill) leg_skill "${1:-}" ;;
	probe) probe ;;
	score)
		printf '%s\n' "${1:-}"
		score_agents_response "${1:-}"
		;;
	help | --help | -h) usage ;;
	# The runtime is a service, so this mode starts it and stays in the foreground. Arguments are
	# not forwarded: the binary reads no run arguments, and passing a source or a goal here would be
	# a silently ignored option — its source, tier and port come from its environment.
	run) java_runtime ;;
	skill-run) java_builder "$cmd" "$@" ;;
	build | blueprint) java_builder "$cmd" "$@" ;;
	*)
		echo "unknown mode: $cmd" >&2
		usage >&2
		exit 2
		;;
esac
