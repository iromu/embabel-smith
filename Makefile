# Author: Ivan Rodriguez
# Stable entry points for building and checking this repo.
# Agents: use these targets instead of inventing mvn invocations.

# Prefer the Maven wrapper if present, fall back to the system Maven. -T 1C runs
# independent modules concurrently; the 43-module reactor is dependency-chain shaped
# (runtime-common first, then wide siblings), so wall time is set by the longest module.
# -DskipTests does not reach failsafe — its 3.x skip parameter binds to -DskipITs, not
# to the skipTests user property — so every install-based target passes both.
MVN ?= $(shell test -x ./mvnw && echo ./mvnw || echo mvn) -T 1C
MODULE ?=
GOAL ?= compile

# The frontend build gates itself: scripts/frontend-gate.mjs rebuilds a tree only when
# its inputs changed or its output is gone, so no flag reaches Maven from here.

# The POC reactor sits behind the `poc` Maven profile and is OFF by default.
# Set POC=1 to include it (`make test POC=1`); a poc/ MODULE implies it.
POC_FLAG := $(if $(filter poc/%,$(MODULE)),-Ppoc,$(if $(POC),-Ppoc,))

.PHONY: help build test test-live test-module test-frontend test-frontend-coverage coverage mutation bugs dead exports checkstyle checkstyle-module module run-a2a run-tui run-cli run-msteams native docker-build docker-smoke docker-clean docker-native docker-wolfi docker-buildpacks docker-all clean install setup layout-check e2e

help: ## List targets
	@grep -E '^[a-zA-Z0-9_-]+:.*?## ' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "  %-18s %s\n", $$1, $$2}'

build: ## Compile the default reactor (POCs: POC=1), skip tests
	$(MVN) $(POC_FLAG) -q compile -DskipTests

# The split is physical, not nominal: surefire runs the *Test units (no endpoint, no model),
# failsafe runs the *IT integration tests at the integration-test phase, and `mvn verify` runs
# both. Tests that need a real model endpoint carry @Tag("live") and are *IT integration tests;
# the root pom excludes the group by default, so `make test` is green with no endpoint
# configured. The group is enabled only through the `live` Maven profile, which clears the
# exclusion and selects the group together — activating the profile alone is the opt-in, so a
# bare `mvn -Plive verify` behaves exactly like `make test-live`.
test: ## Run all offline tests — units + integration, live group excluded (POCs: POC=1)
	@[ -f "$$HOME/.config/env/llm.env" ] && . "$$HOME/.config/env/llm.env" && export OPENAI_CUSTOM_BASE_URL OPENAI_CUSTOM_API_KEY OPENAI_CUSTOM_MODELS OPENAI_API_KEY ANTHROPIC_API_KEY EMBABEL_MODELS_DEFAULT_LLM; \
	$(MVN) $(POC_FLAG) verify

test-live: ## Run ONLY the live, endpoint-driven tests (needs ~/.config/env/llm.env)
	@[ -f "$$HOME/.config/env/llm.env" ] && . "$$HOME/.config/env/llm.env" && export OPENAI_CUSTOM_BASE_URL OPENAI_CUSTOM_API_KEY OPENAI_CUSTOM_MODELS OPENAI_API_KEY ANTHROPIC_API_KEY EMBABEL_MODELS_DEFAULT_LLM; \
	$(MVN) $(POC_FLAG) -Plive verify

test-module: ## Test one module + its upstream deps (MODULE=modules/studio)
	@[ -f "$$HOME/.config/env/llm.env" ] && . "$$HOME/.config/env/llm.env" && export OPENAI_CUSTOM_BASE_URL OPENAI_CUSTOM_API_KEY OPENAI_CUSTOM_MODELS OPENAI_API_KEY ANTHROPIC_API_KEY EMBABEL_MODELS_DEFAULT_LLM; \
	$(MVN) $(POC_FLAG) verify -pl $(MODULE) -am

# Vitest is not bound to a Maven phase: -DskipTests does not skip phase-bound npm executions,
# so a binding would run these suites inside every hermetic image build. Invoking vitest.mjs
# through node runs no npm, so package-lock.json is never touched; the node
# frontend-maven-plugin installs into frontend/node is preferred, falling back to PATH.
test-frontend: ## Run the studio and admin-server frontends' Vitest suites offline
	@for frontend in modules/studio/frontend modules/admin/admin-server/frontend; do \
		( cd $$frontend && \
		node_bin=$$( [ -x node/node ] && echo node/node || echo node ) && \
		"$$node_bin" node_modules/vitest/vitest.mjs run ) || exit 1; \
	done

# Same invocation with --coverage; the lcov lands at <frontend>/coverage/lcov.info, which is
# where the Coveralls reporter's auto-detection looks for it (**/*/lcov.info).
test-frontend-coverage: ## Run the frontends' Vitest suites with lcov coverage for Coveralls
	@for frontend in modules/studio/frontend modules/admin/admin-server/frontend; do \
		( cd $$frontend && \
		node_bin=$$( [ -x node/node ] && echo node/node || echo node ) && \
		"$$node_bin" node_modules/vitest/vitest.mjs run --coverage ) || exit 1; \
	done

coverage: ## Measure per-module coverage (POCs: POC=1; reports under target/site/jacoco)
	$(MVN) $(POC_FLAG) -Pcoverage verify

# PIT re-runs every test against mutated bytecode — far too slow to sit in `make test`. The
# version and the JUnit 5 platform support come from the root pom's pluginManagement.
mutation: ## Mutation analysis (PIT) of the logic-dense core modules (spec-format, model-endpoints, spec-sources)
	$(MVN) -pl modules/spec/spec-format,modules/model-endpoints,modules/spec/spec-sources test-compile org.pitest:pitest-maven:mutationCoverage

# The gate fires on High-priority findings only (failThreshold in the root pom); the
# product's Medium findings are measured, not gated. compile comes first on purpose: a
# module without compiled classes is silently skipped, and a skipped analysis would be
# a quiet pass that never ran.
bugs: ## SpotBugs over the product modules (default reactor; POCs never gated)
	$(MVN) compile spotbugs:check

# PMD reads SOURCES, so unlike `bugs` there is no compile step and no module is skipped for
# want of classes. Report-only, the posture SpotBugs takes for Medium: the unused-code
# findings are measured, not gated.
dead: ## PMD unused-code scan over the product modules (default reactor; report-only)
	$(MVN) pmd:pmd
	@echo "dead-code findings per module (target/pmd.xml):"
	@find . -path ./poc -prune -o -name pmd.xml -print | sort | xargs -r grep -c '<violation ' || true
	@echo "dead-code findings per rule:"
	@find . -path ./poc -prune -o -name pmd.xml -print | sort | xargs -r cat | grep -o 'rule="[^"]*"' | sort | uniq -c || true

# PMD sees only private unused code; this names the public product types no other
# source file references and no framework reaches. Report-only, like `dead`: the
# scan is heuristic, so a hit is a candidate to inspect rather than a gate.
exports: ## Scan product modules for public types no other source names (report-only)
	python3 scripts/unused-exports.py

lint: ## Style checks on the default reactor: SpringChecks + comment hygiene
	$(MVN) $(POC_FLAG) spring-javaformat:validate
	$(MVN) $(POC_FLAG) checkstyle:check
	python3 scripts/lint-comments.py

checkstyle: ## Project SpringChecks on the default reactor (0 violations expected)
	$(MVN) $(POC_FLAG) checkstyle:check

checkstyle-module: ## Project SpringChecks on one module (MODULE=poc/poc-1-no-code-runtime)
	$(MVN) $(POC_FLAG) checkstyle:check -pl $(MODULE)

module: ## Run a goal on one module + upstream deps (MODULE=... GOAL=compile|test|install)
	$(MVN) $(POC_FLAG) $(GOAL) -pl $(MODULE) -am -DskipTests

# The A2A surface is the runtime-a2a module's product shape, so this boots that module, and it needs no opt-in
# flag: EmbabelSmithA2aApplication.main sets embabel-smith.a2a.enabled itself. The install line is what
# makes the runtime-a2a module's dependencies resolvable to a single-module spring-boot:run; spring-boot:run
# cannot be given -am because Maven would then run the goal on the aggregator and every library
# too. SERVER_PORT defaults to 18090, the port docker-compose.yml publishes for this service,
# because 8080 belongs to an unrelated long-running service on this machine. The source defaults
# to this checkout's agent-specs; EMBABEL_SMITH_TRUST_TIER is the deployment's answer, not a field
# of the request.
run-a2a: ## Serve the A2A surface from the runtime-a2a module (SERVER_PORT=, EMBABEL_SMITH_SOURCE=, EMBABEL_SMITH_TRUST_TIER=)
	$(MVN) -q install -DskipTests -DskipITs -pl modules/runtime/runtime-a2a -am
	EMBABEL_SMITH_SOURCE=$(if $(EMBABEL_SMITH_SOURCE),$(EMBABEL_SMITH_SOURCE),folder:$(CURDIR)/agent-specs) \
	EMBABEL_SMITH_TRUST_TIER=$(if $(EMBABEL_SMITH_TRUST_TIER),$(EMBABEL_SMITH_TRUST_TIER),standard) \
	SERVER_PORT=$(if $(SERVER_PORT),$(SERVER_PORT),18090) $(MVN) -q -pl modules/runtime/runtime-a2a spring-boot:run

# Both surfaces drive JLine, so on JDK 25 both need --enable-native-access=ALL-UNNAMED or JLine's
# FFM terminal provider draws the JEP 472 warning. The flag rides on these command lines, not a
# global JDK_JAVA_OPTIONS env var, which would add a "Picked up" note to every java and maven call.
run-tui: ## Run the terminal-UI surface in a real terminal (EMBABEL_SMITH_SOURCE=, EMBABEL_SMITH_TRUST_TIER= pass through)
	$(MVN) -q install -DskipTests -DskipITs -pl modules/runtime/runtime-tui -am
	java --enable-native-access=ALL-UNNAMED -jar modules/runtime/runtime-tui/target/runtime-tui-*-exec.jar

run-cli: ## Run the Spring Shell REPL in a real terminal (EMBABEL_SMITH_SOURCE=, EMBABEL_SMITH_TRUST_TIER= pass through)
	$(MVN) -q install -DskipTests -DskipITs -pl modules/runtime/runtime-cli -am
	java --enable-native-access=ALL-UNNAMED -jar modules/runtime/runtime-cli/target/runtime-cli-*-exec.jar

# The MS Teams surface is the runtime-msteams module's product shape, so this boots that
# module. SERVER_PORT defaults to 18031, the port the module's application.yml binds; the
# Teams-side knobs (EMBABEL_SMITH_MSTEAMS_*) pass through the environment. The source
# defaults to this checkout's agent-specs.
run-msteams: ## Serve the MS Teams surface from the runtime-msteams module (SERVER_PORT=, EMBABEL_SMITH_SOURCE=, EMBABEL_SMITH_TRUST_TIER=)
	$(MVN) -q install -DskipTests -DskipITs -pl modules/runtime/runtime-msteams -am
	EMBABEL_SMITH_SOURCE=$(if $(EMBABEL_SMITH_SOURCE),$(EMBABEL_SMITH_SOURCE),folder:$(CURDIR)/agent-specs) \
	EMBABEL_SMITH_TRUST_TIER=$(if $(EMBABEL_SMITH_TRUST_TIER),$(EMBABEL_SMITH_TRUST_TIER),standard) \
	SERVER_PORT=$(if $(SERVER_PORT),$(SERVER_PORT),18031) $(MVN) -q -pl modules/runtime/runtime-msteams spring-boot:run

# Needs a GraalVM JDK with native-image on PATH — scripts/native.sh selects one with sdkman.
native: ## Build the builder's native `embabel-smith` binary (GraalVM JDK + native-image required)
	$(MVN) package -Pnative -DskipTests -pl :builder-cli -am

# The six images each come from their own thin Dockerfile, which starts FROM the shared toolchain
# base — build the base once (docker-base), then each module image compiles only its own module:
# the reactor's -am pulls that module's dependencies and nothing else, never the other five
# images' modules. The build is a container build, not `$(MVN)`: the module compiles inside the
# image, which is the point — it proves a clean checkout with no host ~/.m2 and no host Node
# produces a working artifact.
docker-base: ## Build the shared GraalVM toolchain base the six module images start FROM
	docker build -f docker/build-base.Dockerfile -t ghcr.io/iromu/embabel-smith-build-base:latest .

docker-build: docker-base ## Build the six images (one thin Dockerfile per module)
	docker build -f docker/studio.Dockerfile -t embabel-smith-studio:local .
	docker build -f docker/runtime-a2a.Dockerfile -t embabel-smith-runtime-a2a:local .
	docker build -f docker/runtime-a2ui.Dockerfile -t embabel-smith-runtime-a2ui:local .
	docker build -f docker/admin-server.Dockerfile -t embabel-smith-admin-server:local .
	docker build -f docker/runtime-copilotkit.Dockerfile -t embabel-smith-runtime-copilotkit:local .
	docker build -f docker/runtime-msteams.Dockerfile -t embabel-smith-runtime-msteams:local .

# The same script .github/workflows/docker.yml runs, so a local pass and a CI pass mean one
# thing. It makes no model call: the studio is checked to the point where it serves with no
# endpoint, the runtime binary is booted as a service and asked both halves of its surface, the
# a2ui surface is booted and asked for its status and its page, the admin surface for its
# registry and its page, the chat surface for its handshake and its page, and the messaging
# surface for the greeting its messaging endpoint earns. STUDIO_PORT, RUNTIME_PORT, A2UI_PORT,
# ADMIN_PORT, COPILOTKIT_PORT and MSTEAMS_PORT move the six off busy ports.
docker-smoke: ## Boot the six images and check they serve (no model endpoint needed)
	STUDIO_IMAGE=embabel-smith-studio:local \
		RUNTIME_IMAGE=embabel-smith-runtime-a2a:local \
		A2UI_IMAGE=embabel-smith-runtime-a2ui:local \
		ADMIN_IMAGE=embabel-smith-admin-server:local \
		COPILOTKIT_IMAGE=embabel-smith-runtime-copilotkit:local \
		MSTEAMS_IMAGE=embabel-smith-runtime-msteams:local \
		STUDIO_PORT=$(if $(STUDIO_PORT),$(STUDIO_PORT),18080) \
		RUNTIME_PORT=$(if $(RUNTIME_PORT),$(RUNTIME_PORT),18091) \
		A2UI_PORT=$(if $(A2UI_PORT),$(A2UI_PORT),18092) \
		ADMIN_PORT=$(if $(ADMIN_PORT),$(ADMIN_PORT),18093) \
		COPILOTKIT_PORT=$(if $(COPILOTKIT_PORT),$(COPILOTKIT_PORT),18094) \
		MSTEAMS_PORT=$(if $(MSTEAMS_PORT),$(MSTEAMS_PORT),18095) docker/smoke.sh

docker-clean: ## Remove the local images
	docker rmi embabel-smith-studio:local embabel-smith-runtime-a2a:local embabel-smith-runtime-a2ui:local embabel-smith-admin-server:local embabel-smith-runtime-copilotkit:local embabel-smith-runtime-msteams:local 2>/dev/null || true

# The three image groups, built by docker/build-images.sh — the one script a workstation runs and
# .github/workflows/docker.yml mirrors. native builds the GraalVM images here, because the heaviest
# module peaks near 28 GiB of compiler RAM and no hosted runner carries that, which is why native is
# not a CI job; wolfi and buildpacks build the two JVM groups. docker-build above stays the plain
# native `:local` build docker-compose.yml reads. Pass through: PUSH=1 to tag and push to GHCR and
# Docker Hub (needs DOCKERHUB_USERNAME), SMOKE=1 to smoke the built images, VERSION=, NATIVE_HEAP=,
# BUILDER=.
docker-native: ## Build the six native images on this machine (PUSH=1 SMOKE=1 pass through)
	docker/build-images.sh native $(if $(PUSH),--push) $(if $(SMOKE),--smoke)

docker-wolfi: ## Build the six wolfi JVM images (PUSH=1 SMOKE=1 pass through)
	docker/build-images.sh wolfi $(if $(PUSH),--push) $(if $(SMOKE),--smoke)

docker-buildpacks: ## Build the six buildpacks JVM images (PUSH=1 passes through)
	docker/build-images.sh buildpacks $(if $(PUSH),--push)

docker-all: ## Build all three groups (PUSH=1 SMOKE=1 pass through)
	docker/build-images.sh all $(if $(PUSH),--push) $(if $(SMOKE),--smoke)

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
	dir="modules/studio/frontend"; \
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
	@cd modules/studio/frontend && node scripts/e2e-journey.mjs

clean: ## Remove build output
	$(MVN) $(POC_FLAG) clean

install: ## Install all modules to the local repo, skip tests
	$(MVN) $(POC_FLAG) install -DskipTests -DskipITs

setup: ## Developer setup: pre-commit hooks, project skills, OpenSpec CLI
	./setup.sh
