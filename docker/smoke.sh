#!/usr/bin/env bash
# Author: Ivan Rodriguez

set -uo pipefail

STUDIO_IMAGE="${STUDIO_IMAGE:-embabel-smith-studio:local}"
RUNTIME_IMAGE="${RUNTIME_IMAGE:-embabel-smith-runtime-a2a:local}"
A2UI_IMAGE="${A2UI_IMAGE:-embabel-smith-runtime-a2ui:local}"
ADMIN_IMAGE="${ADMIN_IMAGE:-embabel-smith-admin-server:local}"
COPILOTKIT_IMAGE="${COPILOTKIT_IMAGE:-embabel-smith-runtime-copilotkit:local}"
MSTEAMS_IMAGE="${MSTEAMS_IMAGE:-embabel-smith-runtime-msteams:local}"
STUDIO_PORT="${STUDIO_PORT:-18080}"
RUNTIME_PORT="${RUNTIME_PORT:-18091}"
A2UI_PORT="${A2UI_PORT:-18092}"
ADMIN_PORT="${ADMIN_PORT:-18093}"
COPILOTKIT_PORT="${COPILOTKIT_PORT:-18094}"
MSTEAMS_PORT="${MSTEAMS_PORT:-18095}"
# Generous for a cold container on a shared runner; a warm boot is about 5s.
WAIT_SECONDS="${WAIT_SECONDS:-180}"
# The parallel CI build matrix sets this to smoke only the image its job built; empty runs all six.
SMOKE_ONLY="${SMOKE_ONLY:-}"

# The runtime, a2ui, copilotkit and msteams legs mount the repository's specs as the spec source:
# the images carry an empty source directory, and `folder:` names a directory that CONTAINS spec
# directories. The studio and admin-server legs mount nothing: the studio browses an empty source
# inertly, and the admin surface runs no engine at all.
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SPECS_DIR="$ROOT/agent-specs"

failures=0
studio_cid=""
runtime_cid=""
a2ui_cid=""
admin_cid=""
copilotkit_cid=""
msteams_cid=""

check() {
	local label="$1" ok="$2"
	if [ "$ok" = "0" ]; then
		printf '  ok    %s\n' "$label"
	else
		printf '  FAIL  %s\n' "$label"
		failures=$((failures + 1))
	fi
}

# True when a surface's leg runs: no SMOKE_ONLY means all six, otherwise just the named one.
should_smoke() { [ -z "$SMOKE_ONLY" ] || [ "$SMOKE_ONLY" = "$1" ]; }

# Suffixed with the pid so two smoke runs on one machine cannot read each other's log.
STUDIO_LOG_FILE="${TMPDIR:-/tmp}/embabel-smith-studio-smoke-$$.log"
RUNTIME_LOG_FILE="${TMPDIR:-/tmp}/embabel-smith-runtime-smoke-$$.log"
A2UI_LOG_FILE="${TMPDIR:-/tmp}/embabel-smith-a2ui-smoke-$$.log"
ADMIN_LOG_FILE="${TMPDIR:-/tmp}/embabel-smith-admin-smoke-$$.log"
COPILOTKIT_LOG_FILE="${TMPDIR:-/tmp}/embabel-smith-copilotkit-smoke-$$.log"
MSTEAMS_LOG_FILE="${TMPDIR:-/tmp}/embabel-smith-msteams-smoke-$$.log"

capture_log() {
	[ -n "$studio_cid" ] && docker logs "$studio_cid" > "$STUDIO_LOG_FILE" 2>&1 || true
	[ -n "$runtime_cid" ] && docker logs "$runtime_cid" > "$RUNTIME_LOG_FILE" 2>&1 || true
	[ -n "$a2ui_cid" ] && docker logs "$a2ui_cid" > "$A2UI_LOG_FILE" 2>&1 || true
	[ -n "$admin_cid" ] && docker logs "$admin_cid" > "$ADMIN_LOG_FILE" 2>&1 || true
	[ -n "$copilotkit_cid" ] && docker logs "$copilotkit_cid" > "$COPILOTKIT_LOG_FILE" 2>&1 || true
	[ -n "$msteams_cid" ] && docker logs "$msteams_cid" > "$MSTEAMS_LOG_FILE" 2>&1 || true
}

cleanup() {
	for cid in "$studio_cid" "$runtime_cid" "$a2ui_cid" "$admin_cid" "$copilotkit_cid" "$msteams_cid"; do
		if [ -n "$cid" ]; then
			capture_log
			docker rm -f "$cid" >/dev/null 2>&1 || true
		fi
	done
}
trap cleanup EXIT

echo "images: studio=$STUDIO_IMAGE runtime=$RUNTIME_IMAGE a2ui=$A2UI_IMAGE admin=$ADMIN_IMAGE copilotkit=$COPILOTKIT_IMAGE msteams=$MSTEAMS_IMAGE"

# --- studio ------------------------------------------------------------------
if should_smoke studio; then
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

		# /api/sources is the spec-source seam. The image names a source (its EMBABEL_SMITH_SOURCE
		# default), so an empty list here means an empty directory, which is inert; a non-JSON answer
		# means the route is not there. A studio with no source named at all would not boot — see the
		# BuilderAgentSpecSurface note in docker/README.md.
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
fi

# --- runtime-a2a ---------------------------------------------------------------
# Both halves are asked because they are gated differently: /api/v1/platform-info comes with any
# servlet host, while /a2a is behind a condition the AOT pass settled at build time. One answering
# and the other 404ing is the signature of a build that served but did not register the surface.
if should_smoke runtime-a2a; then
	echo "== runtime-a2a: boot as a service and serve both halves"
	# The image's own ENV sets SERVER_PORT=8080 and the source default, so the container is the one
	# docker-compose.yml runs: the mount replaces the empty source directory, and the mapping's
	# container side is the port the binary binds.
	runtime_cid=$(docker run -d \
		-v "$SPECS_DIR:/opt/smith/specs:ro" \
		-p "$RUNTIME_PORT:8080" "$RUNTIME_IMAGE")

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

		# The mount supplies the repository's specs, so a card that answers 200 with a skills list is
		# the compiled surface reading a real source. An unreadable source answers 500 by design rather
		# than publishing an empty card, so a 200 here is also the statement that the mount and the
		# tier filter work in the binary.
		card=$(curl -sS -o /tmp/embabel-smith-smoke-card-"$$".json -w '%{http_code}' \
			"http://127.0.0.1:$RUNTIME_PORT/a2a/.well-known/agent.json" 2>/dev/null)
		card_code=$?
		if [ "$card_code" -ne 0 ] || [ "$card" != "200" ]; then
			check "serves its agent card at /a2a/.well-known/agent.json" 1
			printf '        got HTTP %s\n' "${card:-no answer}"
		else
			case "$(cat "/tmp/embabel-smith-smoke-card-$$.json")" in
			*'"skills"'*) check "serves an agent card that lists skills" 0 ;;
			*)
				check "serves an agent card that lists skills" 1
				printf '        got: %s\n' "$(head -c 120 "/tmp/embabel-smith-smoke-card-$$.json")"
				;;
			esac
		fi
		rm -f "/tmp/embabel-smith-smoke-card-$$.json"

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
			echo "        published $RUNTIME_PORT -> container port 8080, the SERVER_PORT the image sets."
			echo "        the port the binary says it bound:"
			docker logs "$runtime_cid" 2>&1 | grep -iE 'started on port|initialized with port' | tail -2
		fi
		docker logs "$runtime_cid" 2>&1 | tail -40
		failures=$((failures + 5))
	fi
fi

# --- runtime-a2ui --------------------------------------------------------------
# The browser surface boots and serves its page offline; /api/status names whether the mounted
# source reads, and a 404 at / means the page assets never reached the binary.
if should_smoke runtime-a2ui; then
	echo "== runtime-a2ui: boot and serve the browser surface"
	a2ui_cid=$(docker run -d \
		-v "$SPECS_DIR:/opt/smith/specs:ro" \
		-p "$A2UI_PORT:8080" "$A2UI_IMAGE")

	a2ui_ready=1
	for _ in $(seq 1 "$WAIT_SECONDS"); do
		if curl -fsS -o /dev/null "http://127.0.0.1:$A2UI_PORT/api/status" 2>/dev/null; then
			a2ui_ready=0
			break
		fi
		sleep 1
	done
	check "boots and answers /api/status within ${WAIT_SECONDS}s" "$a2ui_ready"

	if [ "$a2ui_ready" = "0" ]; then
		status=$(curl -fsS "http://127.0.0.1:$A2UI_PORT/api/status")
		printf '        /api/status -> %s\n' "${status:0:160}"
		case "$status" in
		*'"sourceReadable":true'*) check "the mounted spec source reads" 0 ;;
		*)
			check "the mounted spec source reads" 1
			printf '        got: %s\n' "${status:0:160}"
			;;
		esac
		root_body=$(curl -fsS "http://127.0.0.1:$A2UI_PORT/" 2>/dev/null | tr -d '[:space:]')
		case "$root_body" in
		*"<html"* | *"<!doctypehtml"*) check "serves the page at /" 0 ;;
		*)
			check "serves the page at /" 1
			printf '        got: %s\n' "${root_body:0:120}"
			;;
		esac
	else
		echo "        a2ui did not become ready; its log follows"
		docker logs "$a2ui_cid" 2>&1 | tail -40
		failures=$((failures + 2))
	fi
fi

# --- admin-server --------------------------------------------------------------
# The admin surface runs no engine: it boots with nothing configured and answers its registry,
# which is empty until a runtime registers. The SPA must name a bundle or the assets never
# reached the binary.
if should_smoke admin-server; then
	echo "== admin-server: boot and serve"
	admin_cid=$(docker run -d -p "$ADMIN_PORT:8080" "$ADMIN_IMAGE")

	admin_ready=1
	for _ in $(seq 1 "$WAIT_SECONDS"); do
		if curl -fsS -o /dev/null "http://127.0.0.1:$ADMIN_PORT/api/admin/runtimes" 2>/dev/null; then
			admin_ready=0
			break
		fi
		sleep 1
	done
	check "boots and answers /api/admin/runtimes within ${WAIT_SECONDS}s" "$admin_ready"

	if [ "$admin_ready" = "0" ]; then
		runtimes=$(curl -fsS "http://127.0.0.1:$ADMIN_PORT/api/admin/runtimes")
		case "$runtimes" in
		\[* | '{'*) check "answers /api/admin/runtimes with JSON" 0 ;;
		*)
			check "answers /api/admin/runtimes with JSON" 1
			printf '        got: %s\n' "${runtimes:0:120}"
			;;
		esac
		root_body=$(curl -fsS "http://127.0.0.1:$ADMIN_PORT/" 2>/dev/null | tr -d '[:space:]')
		case "$root_body" in
		*"<html"* | *"<!doctypehtml"*) check "serves the SPA bundle at /" 0 ;;
		*)
			check "serves the SPA bundle at /" 1
			printf '        got: %s\n' "${root_body:0:120}"
			;;
		esac
	else
		echo "        admin-server did not become ready; its log follows"
		docker logs "$admin_cid" 2>&1 | tail -40
		failures=$((failures + 2))
	fi
fi

# --- runtime-copilotkit ---------------------------------------------------------
# The chat surface boots and serves its page offline; the handshake answers with no model
# endpoint, and the greeting is the surface's own endpoint.
if should_smoke runtime-copilotkit; then
	echo "== runtime-copilotkit: boot and serve the chat surface"
	copilotkit_cid=$(docker run -d \
		-v "$SPECS_DIR:/opt/smith/specs:ro" \
		-p "$COPILOTKIT_PORT:8080" "$COPILOTKIT_IMAGE")

	copilotkit_ready=1
	for _ in $(seq 1 "$WAIT_SECONDS"); do
		if curl -fsS -o /dev/null "http://127.0.0.1:$COPILOTKIT_PORT/api/copilotkit/info" 2>/dev/null; then
			copilotkit_ready=0
			break
		fi
		sleep 1
	done
	check "boots and answers /api/copilotkit/info within ${WAIT_SECONDS}s" "$copilotkit_ready"

	if [ "$copilotkit_ready" = "0" ]; then
		info=$(curl -fsS "http://127.0.0.1:$COPILOTKIT_PORT/api/copilotkit/info")
		case "$info" in
		*'"mode"'*) check "the handshake answers with a mode" 0 ;;
		*)
			check "the handshake answers with a mode" 1
			printf '        got: %s\n' "${info:0:120}"
			;;
		esac
		greeting=$(curl -fsS "http://127.0.0.1:$COPILOTKIT_PORT/api/greeting" 2>/dev/null)
		[ -n "$greeting" ] && check "answers /api/greeting with text" 0 ||
			check "answers /api/greeting with text" 1
		page=$(curl -fsS "http://127.0.0.1:$COPILOTKIT_PORT/" 2>/dev/null)
		case "$page" in
		*"<html"* | *"<!doctypehtml"*) check "serves the SPA bundle at /" 0 ;;
		*)
			check "serves the SPA bundle at /" 1
			printf '        got: %s\n' "$(printf '%s' "$page" | head -c 160)"
			;;
		esac
	else
		echo "        copilotkit did not become ready; its log follows"
		docker logs "$copilotkit_cid" 2>&1 | tail -40
		failures=$((failures + 3))
	fi
fi

# --- runtime-msteams ------------------------------------------------------------
# The messaging surface has no GET route, so readiness is the POST itself: a conversationUpdate
# that added the bot earns the disclosure greeting, answered 200 with no model call. A GET on the
# path must 405 — the signature of a registered route, and the discriminator against a build that
# served but never registered the surface — and an unknown path must 404.
if should_smoke runtime-msteams; then
	echo "== runtime-msteams: boot and answer the messaging endpoint"
	msteams_cid=$(docker run -d \
		-v "$SPECS_DIR:/opt/smith/specs:ro" \
		-p "$MSTEAMS_PORT:8080" "$MSTEAMS_IMAGE")

	ACTIVITY='{"type":"conversationUpdate","recipient":{"id":"smith","name":"Smith"},"membersAdded":[{"id":"smith","name":"Smith"}]}'
	msteams_ready=1
	msteams_stalled=""
	for _ in $(seq 1 "$WAIT_SECONDS"); do
		if curl -fsS -o /dev/null -X POST -H 'Content-Type: application/json' -d "$ACTIVITY" \
			"http://127.0.0.1:$MSTEAMS_PORT/api/messages" 2>/dev/null; then
			msteams_ready=0
			break
	fi
	# A container that has already exited cannot become ready, so do not spend the remaining
	# seconds waiting for one.
	if [ "$(docker inspect -f '{{.State.Running}}' "$msteams_cid" 2>/dev/null)" != "true" ]; then
		msteams_stalled="it exited (state: $(docker inspect -f '{{.State.Status}}' "$msteams_cid" 2>/dev/null))"
		break
	fi
	sleep 1
done
check "boots and answers POST /api/messages within ${WAIT_SECONDS}s" "$msteams_ready"

if [ "$msteams_ready" = "0" ]; then
	reply=$(curl -fsS -X POST -H 'Content-Type: application/json' -d "$ACTIVITY" \
		"http://127.0.0.1:$MSTEAMS_PORT/api/messages")
	case "$reply" in
	*'"activities"'*) check "the conversationUpdate earns a greeting" 0 ;;
	*)
		check "the conversationUpdate earns a greeting" 1
		printf '        got: %s\n' "${reply:0:120}"
		;;
	esac
	get_code=$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$MSTEAMS_PORT/api/messages")
	[ "$get_code" = "405" ] && check "GET on the POST-only path is a 405, not a 404" 0 ||
		check "GET on the POST-only path is a 405, not a 404" 1
	m404=$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$MSTEAMS_PORT/not-a-route")
	[ "$m404" = "404" ] && check "unknown route is a 404, not a catch-all" 0 ||
		check "unknown route is a 404, not a catch-all" 1
else
	if [ -n "$msteams_stalled" ]; then
		echo "        msteams did not boot: $msteams_stalled; its log follows"
	else
		echo "        msteams is running but nothing answered http://127.0.0.1:$MSTEAMS_PORT in ${WAIT_SECONDS}s."
	fi
	docker logs "$msteams_cid" 2>&1 | tail -40
	failures=$((failures + 3))
fi
fi

echo
if [ "$failures" -eq 0 ]; then
	echo "smoke: all checks passed"
	exit 0
fi
echo "smoke: $failures check(s) failed"
# The EXIT trap has not run yet at this point, so the log has to be captured here rather than
# relied upon from cleanup() — otherwise this prints a previous run's log, or nothing.
capture_log
[ -s "$STUDIO_LOG_FILE" ] && {
	echo "--- studio log (tail) ---"
	tail -40 "$STUDIO_LOG_FILE"
}
[ -s "$RUNTIME_LOG_FILE" ] && {
	echo "--- runtime log (tail) ---"
	tail -40 "$RUNTIME_LOG_FILE"
}
[ -s "$A2UI_LOG_FILE" ] && {
	echo "--- a2ui log (tail) ---"
	tail -40 "$A2UI_LOG_FILE"
}
[ -s "$ADMIN_LOG_FILE" ] && {
	echo "--- admin-server log (tail) ---"
	tail -40 "$ADMIN_LOG_FILE"
}
[ -s "$COPILOTKIT_LOG_FILE" ] && {
	echo "--- copilotkit log (tail) ---"
	tail -40 "$COPILOTKIT_LOG_FILE"
}
[ -s "$MSTEAMS_LOG_FILE" ] && {
	echo "--- msteams log (tail) ---"
	tail -40 "$MSTEAMS_LOG_FILE"
}
exit 1
