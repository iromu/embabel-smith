# Author: Ivan Rodriguez
# Stable entry points for building and checking this repo.
# Agents: use these targets instead of inventing mvn invocations.

# Prefer the Maven wrapper if present, fall back to the system Maven.
MVN ?= $(shell test -x ./mvnw && echo ./mvnw || echo mvn)
MODULE ?=
GOAL ?= compile

# The POC reactor sits behind the `poc` Maven profile and is OFF by default.
# Set POC=1 to include it (`make test POC=1`); a poc/ MODULE implies it.
POC_FLAG := $(if $(filter poc/%,$(MODULE)),-Ppoc,$(if $(POC),-Ppoc,))

.PHONY: help build test test-live test-module checkstyle checkstyle-module module run-a2a native docker-build docker-smoke docker-demo docker-clean clean install setup layout-check e2e

help: ## List targets
	@grep -E '^[a-zA-Z0-9_-]+:.*?## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "  %-18s %s\n", $$1, $$2}'

build: ## Compile the default reactor (POCs: POC=1), skip tests
	$(MVN) $(POC_FLAG) -q compile -DskipTests

test: ## Run all tests, live group excluded (POCs: POC=1)
	@[ -f "$$HOME/.config/env/llm.env" ] && . "$$HOME/.config/env/llm.env" && export OPENAI_CUSTOM_BASE_URL OPENAI_CUSTOM_API_KEY OPENAI_CUSTOM_MODELS OPENAI_API_KEY ANTHROPIC_API_KEY EMBABEL_MODELS_DEFAULT_LLM; \
	$(MVN) $(POC_FLAG) test

# Tests that need a real model endpoint carry @Tag("live"), and the root pom excludes that group
# through the overridable `test.excludedGroups` property (default `live`), so `make test` is green
# with no endpoint configured.
#
# TRAP: `mvn test -Dgroups=live` alone selects NOTHING. Surefire applies the selection and the
# exclusion together, and the default exclusion still says "exclude live". Opting in therefore has
# to clear the exclusion as well as ask for the group — the two flags below, in that pair, are the
# only supported invocation. `make test-live` is the documented entry point; the identical pair on a
# bare `./mvnw test` works the same way.
test-live: ## Run ONLY the live, endpoint-driven tests (needs ~/.config/env/llm.env)
	@[ -f "$$HOME/.config/env/llm.env" ] && . "$$HOME/.config/env/llm.env" && export OPENAI_CUSTOM_BASE_URL OPENAI_CUSTOM_API_KEY OPENAI_CUSTOM_MODELS OPENAI_API_KEY ANTHROPIC_API_KEY EMBABEL_MODELS_DEFAULT_LLM; \
	$(MVN) $(POC_FLAG) test -Dtest.excludedGroups= -Dgroups=live

test-module: ## Test one module + its upstream deps (MODULE=prod/embabel-smith-studio)
	@[ -f "$$HOME/.config/env/llm.env" ] && . "$$HOME/.config/env/llm.env" && export OPENAI_CUSTOM_BASE_URL OPENAI_CUSTOM_API_KEY OPENAI_CUSTOM_MODELS OPENAI_API_KEY ANTHROPIC_API_KEY EMBABEL_MODELS_DEFAULT_LLM; \
	$(MVN) $(POC_FLAG) test -pl $(MODULE) -am

lint: ## Style checks on the default reactor: SpringChecks + comment hygiene
	$(MVN) $(POC_FLAG) checkstyle:check
	python3 scripts/lint-comments.py

checkstyle: ## Project SpringChecks on the default reactor (0 violations expected)
	$(MVN) $(POC_FLAG) checkstyle:check

checkstyle-module: ## Project SpringChecks on one module (MODULE=poc/poc-1-no-code-runtime)
	$(MVN) $(POC_FLAG) checkstyle:check -pl $(MODULE)

module: ## Run a goal on one module + upstream deps (MODULE=... GOAL=compile|test|install)
	$(MVN) $(POC_FLAG) $(GOAL) -pl $(MODULE) -am -DskipTests

# The runtime is the A2A host now, so this boots the runtime rather than the studio, and it needs no
# opt-in flag: the surface belongs to what the runtime product is, so its launcher serves it instead
# of waiting to be asked (the studio, by contrast, still needs SMITH_A2A_ENABLED — its own
# application.yml never sets the flag, and a library must not open a port on a host that did not ask).
# The install line is what makes the runtime's dependencies resolvable to a single-module
# spring-boot:run; spring-boot:run cannot be given -am because Maven would then run the goal on the
# aggregator and every library too. SERVER_PORT defaults to 18090, the port docker-compose.yml
# publishes for this service, because 8080 belongs to an unrelated long-running service on this
# machine. The source defaults to this checkout's agent-specs; SMITH_TRUST_TIER is the deployment's
# answer, not a field of the request.
run-a2a: ## Serve the A2A surface from the runtime (SERVER_PORT=, SMITH_AGENT_SOURCE=, SMITH_TRUST_TIER=)
	$(MVN) -q install -DskipTests -pl prod/embabel-smith-runtime -am
	SMITH_AGENT_SOURCE=$(if $(SMITH_AGENT_SOURCE),$(SMITH_AGENT_SOURCE),folder:$(CURDIR)/agent-specs) \
	SMITH_TRUST_TIER=$(if $(SMITH_TRUST_TIER),$(SMITH_TRUST_TIER),standard) \
	SERVER_PORT=$(if $(SERVER_PORT),$(SERVER_PORT),18090) $(MVN) -q -pl prod/embabel-smith-runtime spring-boot:run

# Needs a GraalVM JDK with native-image on PATH — scripts/native.sh selects one with sdkman.
native: ## Build the builder's native `smith` binary (GraalVM JDK + native-image required)
	$(MVN) package -Pnative -DskipTests -pl :embabel-smith-builder -am

# Both images come from one Dockerfile and one Maven build, so `docker build` for the second
# target is mostly cache hits on the first. The build is a container build, not `$(MVN)`: the
# reactor compiles inside the image, which is the point — it proves a clean checkout with no
# host ~/.m2 and no host Node produces a working artifact.
docker-build: ## Build the studio and runner images (docker/Dockerfile, both targets)
	docker build -f docker/Dockerfile --target studio -t embabel-smith-studio:local .
	docker build -f docker/Dockerfile --target runner -t embabel-smith-runner:local .

# The same script .github/workflows/docker.yml runs, so a local pass and a CI pass mean one
# thing. It makes no model call: the studio is checked to the point where it serves with no
# endpoint, the runtime binary is booted as a service and asked both halves of its surface, and the
# runner with `probe`. STUDIO_PORT and RUNTIME_PORT move the two off busy ports.
docker-smoke: ## Boot both images and check they serve (no model endpoint needed)
	STUDIO_IMAGE=embabel-smith-studio:local RUNNER_IMAGE=embabel-smith-runner:local \
		STUDIO_PORT=$(if $(STUDIO_PORT),$(STUDIO_PORT),18080) \
		RUNTIME_PORT=$(if $(RUNTIME_PORT),$(RUNTIME_PORT),18091) docker/smoke.sh

# The end-to-end demonstration: the studio and the runtime as services, then the runner as a one-shot
# job that asks the runtime to run a goal over the repo's agent packs and answers with the shipped
# skill attached. It needs a model endpoint in the environment, so the endpoint variables pass
# through from the caller's shell rather than being sourced here — this target starts no model call
# of its own.
docker-demo: ## Studio on :8080, runtime on :18090, then the runner's prove verdict (needs a model endpoint)
	docker compose -f docker/docker-compose.yml --profile demo up --abort-on-container-exit

docker-clean: ## Remove the local images
	docker rmi embabel-smith-studio:local embabel-smith-runner:local 2>/dev/null || true

# The layout contract is a headless-Chrome check over five studio routes; Chrome is
# not provisioned in CI, so this is a make target, not a workflow. The script prints
# `skipped: <reason>` and exits non-zero when Chrome is absent or the base is
# unreachable, so it can never report a quiet pass it did not actually run.
#
# The base must be the Vite dev server (5173), which reads source directly. Port 8080
# serves a stale prebuilt bundle from Spring Boot and yields confident false
# contradictions, so it is not an acceptable BASE. If nothing is listening on BASE,
# this target starts the dev server and stops only the one it started — a server the
# user launched is left running.
layout-check: ## Run the browser layout contract over the five studio routes (BASE=, W=, H=)
	@base="$(if $(BASE),$(BASE),http://localhost:5173)"; \
	dir="prod/embabel-smith-studio/frontend"; \
	port="$${base##*:}"; port="$${port%%/*}"; \
	started=0; \
	if ! curl -s -o /dev/null --max-time 2 "$$base"; then \
		echo "layout-check: nothing listening on $$base — starting the Vite dev server"; \
		(cd "$$dir" && npm run dev) >/tmp/layout-check.$$$$.log 2>&1 & \
		started=1; \
		for i in $$(seq 1 90); do curl -s -o /dev/null --max-time 1 "$$base" && break; sleep 1; done; \
		curl -s -o /dev/null --max-time 1 "$$base" || echo "layout-check: dev server did not come up; see /tmp/layout-check.$$$$.log"; \
	fi; \
	(cd "$$dir" && BASE="$$base" node scripts/layout-contract.mjs); rc=$$?; \
	if [ "$$started" = 1 ]; then \
		fuser -k "$${port}/tcp" >/dev/null 2>&1; \
		echo "layout-check: stopped the dev server this target started"; \
	fi; \
	rm -f /tmp/layout-check.$$$$.log; \
	exit $$rc

# The journey owns both of its children — the fixture backend on a free port and headless Chrome —
# and kills them by recorded pid, so unlike layout-check this target starts and stops nothing
# itself: no dev server, no Spring port. Env passes through: W=/H= for the viewport, KEEP=1 to
# leave the mock backend running after the run.
e2e: ## Run the fixture-backed Chrome click-through journey (W=, H=, KEEP=)
	@cd prod/embabel-smith-studio/frontend && node scripts/e2e-journey.mjs

clean: ## Remove build output
	$(MVN) $(POC_FLAG) clean

install: ## Install all modules to the local repo, skip tests
	$(MVN) $(POC_FLAG) install -DskipTests

setup: ## Developer setup: pre-commit hooks, project skills, OpenSpec CLI
	./setup.sh
