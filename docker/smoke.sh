#!/usr/bin/env bash
# Author: Ivan Rodriguez
#
# smoke.sh — proves a built pair of images is actually usable, with no model endpoint and no
# secrets. This is the gate .github/workflows/docker.yml runs; running it by hand after a
# `docker build` is the same check.
#
#   STUDIO_IMAGE=embabel-smith-studio:local RUNNER_IMAGE=embabel-smith-runner:local docker/smoke.sh
#
# What it proves, and what it deliberately does not:
#
#   * the studio boots to a SERVING state as a container — not merely that the JVM started, but
#     that /api/status answers and / returns the SPA. That catches the two failures a Dockerfile
#     can hide: a missing frontend bundle (the studio would serve 404 at / while booting fine) and
#     a profile that makes the container try to start a container.
#   * the runtime binary, from the runner image, boots as a service and answers BOTH halves of its
#     surface. This is the check that proves the native build decided to serve: Spring's AOT pass
#     evaluates the web-application type and the surface's conditions while compiling, so a binary
#     that starts happily can still 404 at /a2a — which is what an environment variable could not
#     fix in the studio image. Nothing short of asking the compiled artifact says which way the
#     build went, and a native image has no resource listing a script could grep instead.
#   * the runner sees both kinds of input it exists to accept — an agent-spec source and a skill
#     directory — through its own probe, which makes no model call and contacts no peer.
#   * nothing about a model-backed path. There is no endpoint on a runner and no key in this
#     script, so `demo prove` is not exercised here; that stays a live check, the same one
#     examples/ and the @Tag("live") tests cover.
#
# Failures print the container logs, because a Spring boot failure sits in the middle of them and
# not on the last line.

set -uo pipefail

STUDIO_IMAGE="${STUDIO_IMAGE:-embabel-smith-studio:local}"
RUNNER_IMAGE="${RUNNER_IMAGE:-embabel-smith-runner:local}"
STUDIO_PORT="${STUDIO_PORT:-18080}"
RUNTIME_PORT="${RUNTIME_PORT:-18091}"
# Generous for a cold container on a shared runner; a warm boot is about 5s.
WAIT_SECONDS="${WAIT_SECONDS:-180}"

failures=0
studio_cid=""
runtime_cid=""

check() {
	local label="$1" ok="$2"
	if [ "$ok" = "0" ]; then
		printf '  ok    %s\n' "$label"
	else
		printf '  FAIL  %s\n' "$label"
		failures=$((failures + 1))
	fi
}

# Suffixed with the pid so two smoke runs on one machine cannot read each other's log.
LOG_FILE="${TMPDIR:-/tmp}/smith-studio-smoke-$$.log"
RUNTIME_LOG_FILE="${TMPDIR:-/tmp}/smith-runtime-smoke-$$.log"

capture_log() {
	[ -n "$studio_cid" ] && docker logs "$studio_cid" > "$LOG_FILE" 2>&1 || true
	[ -n "$runtime_cid" ] && docker logs "$runtime_cid" > "$RUNTIME_LOG_FILE" 2>&1 || true
}

cleanup() {
	if [ -n "$studio_cid" ]; then
		capture_log
		docker rm -f "$studio_cid" >/dev/null 2>&1 || true
	fi
	if [ -n "$runtime_cid" ]; then
		capture_log
		docker rm -f "$runtime_cid" >/dev/null 2>&1 || true
	fi
}
trap cleanup EXIT

echo "images: studio=$STUDIO_IMAGE runner=$RUNNER_IMAGE"

# --- runner script: the agents leg's scoring -----------------------------------
# The leg scores the body it got rather than the run the service decides, so the check is the
# six bodies it can meet, scored by the script itself. Neither an image nor a service is needed
# to state them, and standing up a runtime to produce each one would make the check depend on
# the thing it checks. The two that must score failed are a body with no JSON-RPC envelope and
# no body at all — the first is what the compiled binary returned before its inbound types were
# registered. The four that must score ran are each a run the SERVICE decided (a task that
# reached its goal, a tier block, an ambiguity refusal, a JSON-RPC error), which the leg reports
# without re-deciding any of them.
echo "== runner script: the agents leg scores the body it got"
runner_script="$(dirname "$0")/smith-runner.sh"

score_case() {
	local label="$1" want="$2" body="$3" got=0 verdict=ran
	bash "$runner_script" score "$body" >/dev/null 2>&1 || got=$?
	[ "$want" = 0 ] || verdict="failed ($want)"
	if [ "$got" = "$want" ]; then
		check "$label scores $verdict" 0
	else
		check "$label scores $verdict" 1
		printf '        scored %s instead\n' "$got"
	fi
}

score_case "an empty body" 1 ''
score_case "a body with no JSON-RPC envelope" 1 '{}'
score_case "a completed task" 0 '{"jsonrpc":"2.0","id":1,"result":{"kind":"task","id":"r-1","status":{"state":"completed"},"artifacts":[{"parts":[{"kind":"text","text":"A coffee machine heats water with an element and pumps it through the grounds."}]}]}}'
score_case "a tier block" 0 '{"jsonrpc":"2.0","id":1,"result":{"kind":"task","id":"r-2","status":{"state":"failed","message":{"parts":[{"kind":"text","text":"Run blocked by trust tier: pack shell declares tool group(s) [shell] that require a higher trust tier (granted: standard)"}]}}}}'
score_case "an ambiguity refusal" 0 '{"jsonrpc":"2.0","id":1,"result":{"kind":"task","id":"r-3","status":{"state":"failed","message":{"parts":[{"kind":"text","text":"More than one goal matches this request - choose between briefDone, explainDone and cliDone by naming metadata.goal"}]}}}}'
score_case "a JSON-RPC error envelope" 0 '{"jsonrpc":"2.0","id":1,"error":{"code":-32601,"message":"Method not found"}}'

# --- studio ------------------------------------------------------------------
echo "== studio: boot and serve"
# No --rm: a container that exits takes its log with it, and the failure message that matters is
# in that log. cleanup() removes it after capturing.
studio_cid=$(docker run -d -p "$STUDIO_PORT:8080" "$STUDIO_IMAGE")

ready=1
for _ in $(seq 1 "$WAIT_SECONDS"); do
	if curl -fsS -o /dev/null "http://127.0.0.1:$STUDIO_PORT/api/status" 2>/dev/null; then
		ready=0
		break
	fi
	sleep 1
done
check "boots and answers /api/status within ${WAIT_SECONDS}s" "$ready"

if [ "$ready" = "0" ]; then
	# The status body is the honest "no endpoint configured" report: the point is that it answers
	# at all without a key, not what it says about a model.
	status_body=$(curl -fsS "http://127.0.0.1:$STUDIO_PORT/api/status")
	printf '        /api/status -> %s\n' "$status_body"

	# The frontend bundle lives in the image, not in git. A studio that boots and 404s at / is a
	# studio whose npm build produced nothing, which is the failure the Dockerfile asserts against
	# and this is where it would surface anyway.
	root_body=$(curl -fsS "http://127.0.0.1:$STUDIO_PORT/" 2>/dev/null | tr -d '[:space:]')
	case "$root_body" in
	*"<html"* | *"<!doctypehtml"*) check "serves the SPA bundle at /" 0 ;;
	*)
		check "serves the SPA bundle at /" 1
		printf '        got: %s\n' "${root_body:0:120}"
		;;
	esac

	# /api/sources is the spec-source seam. The image names a source (its SMITH_STUDIO_SOURCES
	# default), so an empty list here means an empty directory, which is inert; a non-JSON answer
	# means the route is not there. A studio with no source named at all would not boot — see the
	# BuilderPackSurface note in docker/README.md.
	sources=$(curl -fsS "http://127.0.0.1:$STUDIO_PORT/api/sources")
	case "$sources" in
	\[* | '{'*) check "answers /api/sources with JSON" 0 ;;
	*)
		check "answers /api/sources with JSON" 1
		printf '        got: %s\n' "${sources:0:120}"
		;;
	esac

	# A 404 on an unknown api route, rather than the SPA fallback swallowing everything, is what
	# keeps the UI's own errors debuggable.
	api404=$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$STUDIO_PORT/api/not-a-route")
	[ "$api404" = "404" ] && check "unknown /api route is a 404, not the SPA" 0 ||
		check "unknown /api route is a 404, not the SPA" 1
else
	echo "        studio did not become ready; its log follows"
	docker logs "$studio_cid" 2>&1 | tail -40
	failures=$((failures + 3))
fi

# --- runtime -----------------------------------------------------------------
# The runner image's own binary, run as the service docker-compose.yml runs it. Both halves are
# asked because they are gated differently: /api/v1/platform-info comes with any servlet host, while
# /a2a is behind a condition the AOT pass settled at build time. One answering and the other 404ing
# is the signature of a build that served but did not register the surface.
echo "== runtime: boot as a service and serve both halves"
# The container's own port, named once and used on both sides of the mapping. The runner image's ENV
# block sets no SERVER_PORT, so with nothing passed the binary takes its port from
# SmithA2aEnvironmentPostProcessor's default — 18090 — while the mapping above would publish 8080,
# and the probe below could never connect to a port nothing binds. That is a port disagreement, not a
# boot failure, and it used to read as one. SERVER_PORT is what docker-compose.yml sets for this same
# service, so passing it here is also what makes "run as the service docker-compose.yml runs it"
# above actually true.
runtime_container_port=8080
runtime_cid=$(docker run -d --entrypoint /opt/smith/bin/runtime \
	-e SERVER_PORT="$runtime_container_port" \
	-p "$RUNTIME_PORT:$runtime_container_port" "$RUNNER_IMAGE")

runtime_ready=1
runtime_stalled=""
for _ in $(seq 1 "$WAIT_SECONDS"); do
	if curl -fsS -o /dev/null "http://127.0.0.1:$RUNTIME_PORT/api/v1/platform-info" 2>/dev/null; then
		runtime_ready=0
		break
	fi
	# A container that has already exited cannot become ready, so do not spend the remaining
	# seconds waiting for one. A container still running with the port shut is the other failure,
	# and the branch below tells the two apart.
	if [ "$(docker inspect -f '{{.State.Running}}' "$runtime_cid" 2>/dev/null)" != "true" ]; then
		runtime_stalled="it exited (state: $(docker inspect -f '{{.State.Status}}' "$runtime_cid" 2>/dev/null))"
		break
	fi
	sleep 1
done
check "boots and answers /api/v1/platform-info within ${WAIT_SECONDS}s" "$runtime_ready"

if [ "$runtime_ready" = "0" ]; then
	info=$(curl -fsS "http://127.0.0.1:$RUNTIME_PORT/api/v1/platform-info")
	printf '        /api/v1/platform-info -> %s\n' "${info:0:120}"

	# The image bakes one pack (agent-specs/explainer) as its source, so a card that answers 200
	# with a skills list is the compiled surface reading a real source. An unreadable source answers
	# 500 by design rather than publishing an empty card, so a 200 here is also the statement that
	# the source mount and the tier filter work in the binary.
	card=$(curl -sS -o /tmp/smith-smoke-card-"$$".json -w '%{http_code}' \
		"http://127.0.0.1:$RUNTIME_PORT/a2a/.well-known/agent.json" 2>/dev/null)
	card_code=$?
	if [ "$card_code" -ne 0 ] || [ "$card" != "200" ]; then
		check "serves its agent card at /a2a/.well-known/agent.json" 1
		printf '        got HTTP %s\n' "${card:-no answer}"
	else
		case "$(cat "/tmp/smith-smoke-card-$$.json")" in
		*'"skills"'*) check "serves an agent card that lists skills" 0 ;;
		*)
			check "serves an agent card that lists skills" 1
			printf '        got: %s\n' "$(head -c 120 "/tmp/smith-smoke-card-$$.json")"
			;;
		esac
	fi
	rm -f "/tmp/smith-smoke-card-$$.json"

	# The platform's introspection sub-paths ride with the host rather than with the surface, and a
	# container's readiness probe leans on them, so they are checked rather than assumed.
	for path in agents goals actions models tool-groups; do
		code=$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$RUNTIME_PORT/api/v1/platform-info/$path")
		[ "$code" = "200" ] && check "answers /api/v1/platform-info/$path" 0 ||
			check "answers /api/v1/platform-info/$path" 1
	done

	# A path nothing registers must 404, or every check above could be passing on a catch-all.
	r404=$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$RUNTIME_PORT/not-a-route")
	[ "$r404" = "404" ] && check "unknown route is a 404, not a catch-all" 0 ||
		check "unknown route is a 404, not a catch-all" 1
else
	if [ -n "$runtime_stalled" ]; then
		echo "        runtime did not boot: $runtime_stalled; its log follows"
	else
		# Still running, and the published port never answered: that is a mapping/bind
		# disagreement rather than a Spring boot failure, so say which, and print the line where
		# the binary names the port it actually chose.
		echo "        runtime is running but nothing answered http://127.0.0.1:$RUNTIME_PORT in ${WAIT_SECONDS}s."
		echo "        published $RUNTIME_PORT -> container port $runtime_container_port, with SERVER_PORT=$runtime_container_port passed."
		echo "        the port the binary says it bound:"
		docker logs "$runtime_cid" 2>&1 | grep -iE 'started on port|initialized with port' | tail -2
	fi
	docker logs "$runtime_cid" 2>&1 | tail -40
	failures=$((failures + 5))
fi

# --- runner ------------------------------------------------------------------
echo "== runner: accepts agents and skills"
probe_out=$(docker run --rm "$RUNNER_IMAGE" probe 2>&1)
probe_rc=$?
printf '%s\n' "$probe_out" | sed 's/^/        /'
check "probe exits 0" "$probe_rc"
packs=$(printf '%s\n' "$probe_out" | sed -n 's/^agent packs: //p' | tr -d '[:space:]')
skills=$(printf '%s\n' "$probe_out" | sed -n 's/^skill folders: //p' | tr -d '[:space:]')
if [ "${packs:-0}" -gt 0 ] 2>/dev/null; then
	check "sees $packs agent pack(s) in the source" 0
else
	check "sees at least one agent pack (reported: ${packs:-none})" 1
fi
if [ "${skills:-0}" -gt 0 ] 2>/dev/null; then
	check "sees $skills skill folder(s) in the published directory" 0
else
	check "sees at least one skill folder (reported: ${skills:-none})" 1
fi
case "$probe_out" in
*"endpoint: configured"*) printf '        note: this environment has a model endpoint\n' ;;
esac

echo
if [ "$failures" -eq 0 ]; then
	echo "smoke: all checks passed"
	exit 0
fi
echo "smoke: $failures check(s) failed"
# The EXIT trap has not run yet at this point, so the log has to be captured here rather than
# relied upon from cleanup() — otherwise this prints a previous run's log, or nothing.
capture_log
[ -s "$LOG_FILE" ] && {
	echo "--- studio log (tail) ---"
	tail -40 "$LOG_FILE"
}
[ -s "$RUNTIME_LOG_FILE" ] && {
	echo "--- runtime log (tail) ---"
	tail -40 "$RUNTIME_LOG_FILE"
}
exit 1
