---
title: "Build and contribution tooling: Makefile, hooks, and the style gate"
type: "overview"
status: "active"
language: "default"
source_paths:
  - "Makefile"
  - "setup.sh"
  - ".pre-commit-config.yaml"
  - "pom.xml"
  - "checkstyle.xml"
  - "checkstyle-header.txt"
  - "checkstyle-suppressions.xml"
  - "pmd-ruleset.xml"
  - "docker/docker-compose-infra.yml"
  - ".github/workflows/offline-verification.yml"
  - ".github/workflows/binary.yml"
  - ".github/workflows/wiki-pages.yml"
  - ".github/workflows/main.yml"
  - ".github/workflows/release.yml"
  - ".github/workflows/tags.yml"
  - "docs/site/build-site.mjs"
  - ".github/dependabot.yml"
  - "scripts/native.sh"
  - "scripts/unused-exports.py"
  - "examples/parity-agentic.sh"
  - "docker/docker-compose.yml"
  - ".github/workflows/docker.yml"
  - "docs/architecture/builder.md"
  - "docs/evidence/backlog.md"
  - "docs/guides/quickstart.md"
  - "scripts/lint-comments.py"
  - "modules/studio/frontend/scripts/e2e-journey.mjs"
updated_at: "2026-12-30"
---

# Build and contribution tooling

The Maven commands in [[getting-started]] still work. The root `Makefile` exists so that neither you
nor an AI agent invents its own `mvn` invocation — its header says exactly that. Prefer the targets.

## The Makefile

`MVN` prefers the wrapper `./mvnw` and falls back to system Maven, with `-T 1C` appended so independent
modules build concurrently (`Makefile:8`) — the reactor is dependency-chain shaped (common first, then
wide siblings), so wall time is set by the longest module, not the sum. Everyone builds with the same
Maven version: the wrapper is pinned to **3.10.2**, one below 3.10.3, because IDEA 2026.3's Maven
import calls a `maven-compat` class 3.10.3 dropped (`.mvn/wrapper/maven-wrapper.properties`).

| Target | What it runs |
| --- | --- |
| `build` | `$(MVN) $(POC_FLAG) -q compile -DskipTests` |
| `test` | `$(MVN) $(POC_FLAG) verify` — surefire `*Test` units plus failsafe `*IT` integration tests, live group excluded, **after sourcing the model-endpoint env**; with `-T 1C` and the hash-gated frontend builds it settles around two minutes on an unchanged tree |
| `test-live` | `$(MVN) $(POC_FLAG) -Plive verify` — the only opt-in to the `@Tag("live")` group; the profile clears the exclusion and selects the group together |
| `test-module` | `$(MVN) $(POC_FLAG) verify -pl $(MODULE) -am` |
| `test-frontend` | runs the studio's and the admin-server's Vitest suites — `node_modules/vitest/vitest.mjs run` through the node frontend-maven-plugin installs (PATH node as fallback), one frontend after the other, failing on the first; binds no Maven phase, so `-DskipTests` cannot slip it into an image build, and never touches `package-lock.json` |
| `coverage` | `$(MVN) $(POC_FLAG) -Pcoverage verify` — JaCoCo reports per module under `target/site/jacoco`; the opt-in `coverage` profile is a sibling of `poc` and `live`, and no floor is enforced yet |
| `mutation` | `$(MVN) -pl modules/spec/spec-format,modules/model-endpoints,modules/spec/spec-sources test-compile org.pitest:pitest-maven:mutationCoverage` — PIT over the logic-dense core |
| `bugs` | `$(MVN) compile spotbugs:check` — SpotBugs over the default reactor, gated at High priority; existing Medium findings are measured, not gated |
| `dead` | `$(MVN) pmd:pmd` — PMD unused-code scan over the default reactor, report-only; no compile step (PMD reads sources), reports under each module's `target/pmd.xml` |
| `exports` | `python3 scripts/unused-exports.py` — names the public product types no other source file references and no framework reaches; report-only and heuristic, like `dead`: a hit is a candidate to inspect, not a gate |
| `lint` | `$(MVN) $(POC_FLAG) checkstyle:check`, then `python3 scripts/lint-comments.py` — SpringChecks plus the comment-hygiene gate |
| `checkstyle` | `$(MVN) $(POC_FLAG) checkstyle:check` — the pure style check; `lint` is no longer its alias |
| `checkstyle-module` | `$(MVN) $(POC_FLAG) checkstyle:check -pl $(MODULE)` |
| `module` | `$(MVN) $(POC_FLAG) $(GOAL) -pl $(MODULE) -am -DskipTests` |
| `run-a2a` | installs the served surface (`$(MVN) -q install -DskipTests -pl modules/runtime/runtime-a2a -am`), then `EMBABEL_SMITH_SOURCE=… EMBABEL_SMITH_TRUST_TIER=… SERVER_PORT=$(if $(SERVER_PORT),$(SERVER_PORT),18090) $(MVN) -q -pl modules/runtime/runtime-a2a spring-boot:run` — the `runtime-a2a` module serves the A2A surface over the engine it runs in-process; **the only target that serves a fixed product port** (18090 by default, unauthenticated; see [[a2a-endpoint]]) |
| `run-tui` | installs the TUI surface (`$(MVN) -q install -DskipTests -pl modules/runtime/runtime-tui -am`), then `java --enable-native-access=ALL-UNNAMED -jar modules/runtime/runtime-tui/target/runtime-tui-*-exec.jar` — the terminal-UI surface ([[tui-surface]]); `EMBABEL_SMITH_SOURCE` and `EMBABEL_SMITH_TRUST_TIER` pass through |
| `run-cli` | the same shape over `modules/runtime/runtime-cli` — the Spring Shell REPL ([[cli-surface]]); `EMBABEL_SMITH_SOURCE` and `EMBABEL_SMITH_TRUST_TIER` pass through |
| `native` | `$(MVN) package -Pnative -DskipTests -pl :builder-cli -am` — the builder's `embabel-smith` binary; needs a GraalVM JDK with `native-image` on `PATH` ([[native-binary]]) |
| `install` / `clean` | `$(MVN) $(POC_FLAG) install -DskipTests` / `$(MVN) $(POC_FLAG) clean` |
| `setup` | `./setup.sh` |

Six targets run no Maven at all: `docker-build`, `docker-smoke` and `docker-clean` drive
`docker/Dockerfile`, `docker/docker-compose.yml` and `docker/smoke.sh`
(`docs/architecture/containers.md`); `exports`
is the Python scan above; and two drive the studio's frontend under headless Chrome — `layout-check` through
`modules/studio/frontend/scripts/layout-contract.mjs`, and `e2e` through the sibling
`scripts/e2e-journey.mjs`, a fixture-backed click-through journey with no Spring process, no database
and no model endpoint. The journey boots the way the studio does — the splash curtain hands off to
the welcome screen, and the canvas is opened through the stored-spec door; the open is proved by the
rail appearing and the dialog settling, not by a node count the default graph would fake. Chrome is
not provisioned in CI, so both are make targets rather than workflows. Neither leaves a port open afterwards: `layout-check` starts the Vite dev server only when
nothing is listening on `BASE` and stops only the one it started (`Makefile:166-184`), while the
journey owns its fixture backend and headless Chrome as children and kills them by recorded pid
(`Makefile:190-191`).

`run-a2a`, `run-tui`, `run-cli` and `native` are the Maven-running targets that leave `$(POC_FLAG)` off: each
names one module outright rather than a slice of the reactor, so there is nothing for the profile flag to
add. Both terminal surfaces also ride `--enable-native-access=ALL-UNNAMED` on their `java` lines, because
JLine's FFM terminal provider draws the JEP 472 warning on JDK 25 without it — per-command, not via a
global `JDK_JAVA_OPTIONS`, which would add a "Picked up" note to every java and Maven call
(`Makefile:113-115`).

`$(POC_FLAG)` is what makes the POC reactor reachable from a target instead of by accident: it expands
to `-Ppoc` when you set `POC=1`, and also when `MODULE` names a `poc/...` path, so
`make test-module MODULE=poc/poc-1-no-code-runtime` needs no extra flag (`Makefile:17`). With neither,
the POCs are simply not in the run.

`make help` lists them from the `## ` comments.

**The `test` target is the reason to use the Makefile.** It sources `$HOME/.config/env/llm.env` and
exports the model variables — `OPENAI_CUSTOM_BASE_URL`, `_API_KEY`, `_MODELS`, `OPENAI_API_KEY`,
`ANTHROPIC_API_KEY` and `EMBABEL_MODELS_DEFAULT_LLM` — before running Maven (`Makefile:35`, repeated
verbatim in `test-live` and `test-module`) ([[model-endpoint]]). That is the difference between the endpoint-gated tests actually
running and silently skipping — which is exactly what happens when you launch from an IDE that did not
inherit the shell environment. `make test` and `make test-module MODULE=poc/poc-1-no-code-runtime` are
the reliable paths.

## CI calls the Makefile, not Maven

`.github/workflows/offline-verification.yml` fires on a **push only** and on manual dispatch — the
`pull_request` trigger was removed because a same-repo branch's push already runs the check for its
pull request, and a `pull_request` trigger on top would run the whole suite twice per push. Its first
step is a pin check rather than a build: it extracts `<java.version>` from
`pom.xml` and fails unless it equals the workflow's `JAVA_VERSION` (`25`, matching `pom.xml:26`), so a
Java bump that forgot the workflow fails visibly instead of building against a different JDK. Then
`actions/setup-java` (temurin, no cache of its own), two `actions/cache@v4` steps — all of `~/.m2`,
keyed on the pom hashes with a prefix fallback that restores the newest cache and downloads only the
delta (a pom-hash key alone misses on every dependency bump and re-downloads the whole reactor's
dependencies, which is what drew Maven Central's 429s; the wrapper distribution is a per-run download
too), and both frontends' node + `node_modules` keyed on their lockfiles, turning frontend-maven-plugin's
per-run download into a version check — and three steps: `make test`, `make test-frontend`,
`make lint`. There is no separate compile step: `verify` compiles the reactor as it tests it, and a
second full compile before the tests only doubles the wall time. The workflow deliberately calls the
Makefile so a red run reproduces with the command a developer runs.

The workflow's scope is stated in the file itself, not in a comment a reader has to go find: a two-line
header (`offline-verification.yml:3-4`) says the run is model-free because the root POM excludes the live
group by default (`test.excludedGroups`) rather than through an environment variable, and that the `poc`
profile is not built here — `poc/` is frozen evidence, not a gate. The `on:` block is bare: push to
any branch (the `branches: [main]` filter is gone) and manual dispatch, no path filter, and no
`pull_request` trigger — a push covers the PR it feeds. So what a green run does **not** cover is
checkable from the file: the **default reactor only** (`poc/` sits behind the `poc` profile and is not
built); **no model endpoint and no secrets** — on a runner the env file `make test` sources does not exist,
so nothing is exported, and the live group stays excluded through the root POM's `test.excludedGroups`
default regardless; the `@Tag("live")` tests therefore do not run, and green says nothing about the paths
only they exercise; **nothing is published or deployed**; and **no coverage threshold** is enforced — the
workflow contains no step that would do either. See [[getting-started]] for the offline/endpoint-gated
split this encodes.

A second workflow, `.github/workflows/binary.yml`, compiles the builder into a native binary and
smoke-tests the result — again through `make native`, never a hand-written `mvn` line, so a red run
reproduces with a command a developer can type. It is manual-only now: its one trigger is
`workflow_dispatch`, the file's comment saying the PR trigger and its path filters return when the
iteration is ready. What its green does and does not prove is on [[native-binary]].

A third workflow, `.github/workflows/docker.yml`, builds the three images — studio, runtime-a2a and
runtime-a2ui, one per image-bearing module — proves each one is usable, and scans them. Only its smoke
step runs a repo script directly — `bash docker/smoke.sh` (`.github/workflows/docker.yml:164`); the
image builds go through `docker/build-push-action@v6` with `target: studio`, `target: runtime-a2a` and
`target: runtime-a2ui` (`:106`, `:125`, `:144`), plus `docker/metadata-action` for the tags and `gha`
cache scopes. A raw `docker build` appears only in the Makefile's `docker-build` target
(`Makefile:132-135`) and in `docker/README.md`. Like binary.yml it is manual-only — one
`workflow_dispatch` trigger (`:6-8`) — and its publish job is gated on `github.event_name == 'push'`
(`:214`), so a dispatched run proves images and publishes nothing. The workflow's header says it is
images-only — the reactor is gated by offline-verification.yml, the builder binary by binary.yml — and
its smoke makes no model call. Locally the same script backs `make docker-smoke`, so a local pass and a
CI pass mean one thing; [[containers]] is the page for the images themselves.

A fourth workflow, `.github/workflows/wiki-pages.yml`, is the one that is not about the code: it
deploys the docs site to GitHub Pages — one site built from `docs/` by `docs/site/build-site.mjs`
in the studio design language, the product guide (`docs/site/guide.html`) promoted to the root
landing page — on a push to `main` whose paths touch `docs/**` or the workflow itself, plus manual
dispatch. Its own comment records the prerequisite — the repo's Pages publishing source must be set
to "GitHub Actions", not a branch — and the wiki's retirement from the site: `.wiki/` stays in the
repo as ingestion context only and is no longer published. The site builder's dependencies install
with `npm ci` from `docs/site/`, whose `package.json` and lockfile (`@mermaid-js/mermaid-cli` among
them) live beside the builder, not at the repo root.

Three more workflows carry the release path, added by the 2026-12-30 release wave — and unlike the
gates above they call the Maven wrapper directly, not the Makefile. `.github/workflows/main.yml`
("Build Main") runs on a push to `main` or on dispatch, with a `[skip-ci]` escape hatch read from
the head commit's message: `./mvnw -B -Pcoverage clean verify` under JDK 25, the JaCoCo XMLs
uploaded as an artifact, and a `publish` job that deploys SNAPSHOTs to Maven Central
(`deploy -Ppublish`) when the build passes. `.github/workflows/tags.yml` ("Build Tags") does the
same deploy on a `v*` tag push. `.github/workflows/release.yml` ("Release version") is
manual-only: it auto-increments the version and publishes under GPG signing. All three ride the
root pom's `publish` profile (`pom.xml:144`): `maven-gpg-plugin` signing at the `verify` phase plus
Sonatype's `central-publishing-maven-plugin`, publishing server id `central`.

Off the workflow list, two more pieces of machinery keep the product honest. `.github/dependabot.yml`
opens weekly maven and npm minor/patch PRs, listing every pom of the default reactor so a version added
anywhere is caught — the list follows the nested aggregators (`/modules/builder`, `/modules/runtime` and
each leaf under them, `runtime-tui` included) plus the studio frontend as an npm ecosystem entry. And the
suite carries its own invariant tests inside `make test`: **five** ArchUnit rules across four modules —
the runtime never depends on the compilation API (`RuntimeArchitectureTest`), no production class in the
builder or the studio depends on `java.net.http` (`BuilderArchitectureTest`, `StudioArchitectureTest` —
the bytecode replacements for the deleted import-text scans, which also catch a fully-qualified use),
the builder's core never depends on a feature package (a second rule in `BuilderArchitectureTest`), and
the skill evaluator's lower layers never depend on its validator layer
(`SkillEvaluatorArchitectureTest`) — beside `AgentSpecWriterGoldenTest`, which pins the spec writer's
YAML output byte-for-byte against frozen fixtures ([[agent-spec-model]]). The testing wave of 2026-12-11
extended that fixture pattern to six modules' worth of field-by-field assertions: tree-compared goldens
now pin the cli stdout, the tui screens, the builder's written specification tree, the studio REST responses and
the A2A agent card under their own module's `src/test/resources/golden/`, while the runtime trace
records live in `runtime-common` under their `trace/` and the a2ui flow renderings' goldens live in
the `a2ui` family's `a2ui-render` module under its `golden/` — the a2ui frontend's tests read the
emitter's goldens from there rather than copying them; the duplicated sidecar stubs unified into one test-jar fixture
(`SidecarStub` in the `testsupport` module); `SpecHashAgreementTest` proves the specification
identity's two hashers agree by equivalence class; and a canonical `OfferingContract` library in the
same test-jar proves cli and a2ui offer the same goal set at both trust tiers.

**What is newer than the rest of this page.** CI went from three workflows to seven —
`wiki-pages.yml` (now deploying the docs site, not the wiki) plus the release wave's `main.yml`,
`release.yml` and `tags.yml` — and the two product workflows went manual-only:
`binary.yml` and `docker.yml` each carry a single `workflow_dispatch` trigger, "manual-only while the
fixes are debugged" per their own comments. The Makefile gained `docker-build`, `docker-smoke`,
`docker-demo`, `docker-clean`, `layout-check` and `e2e`, and later `exports`, `run-tui` and `run-cli`;
`docker-demo` was removed 2026-12-13 with the runner image it drove.
`lint` gained a second command:
`scripts/lint-comments.py`, a comment-hygiene gate with four decidable rules — comment banners,
comment blocks over `MAX_COMMENT_RUN = 10` lines, and JSON `comment` fields over
`MAX_COMMENT_CHARS = 1000` characters fail the build; a dangling one-word line is advisory only,
and both caps are ratchets (`scripts/lint-comments.py:5-18`). And the
in-JVM GraalJS engine moved out of the builder into the shared `modules/skills/skill-scripts-js`
module (`modules/skills/pom.xml:21`), which the builder and the runtime both depend on — the two siblings meet
only through the engine, never through each other — and the root pom declares the engine artifacts in its
`dependencyManagement` (`pom.xml:362-371`). The restructure wave then nested the product tree:
`prod/` became `modules/` under an aggregator whose own children are nested families —
`modules/builder/` (builder-cli) and `modules/runtime/`
(runtime-common ← renamed from `embabel-smith-runtime`, plus the four served surfaces) — with the tools
addon tree and the studio as direct children; every consumer's `-pl` path and wiki citation was
repointed in the same commits. The extraction wave of 2026-12-12 then cut the spec contract into
`modules/spec/` (spec-format, spec-sources) and the skill machinery into `modules/skills/`
(skill-scripts, skill-evaluator), leaving the builder family with `builder-cli` alone.

The **frontend build gates itself**, inside the build rather than behind a flag: each of the three
frontends' (studio, a2ui, poc-28) package.json `"build"` script runs
`scripts/frontend-gate.mjs`, which asks `scripts/frontend-skip.sh` for a verdict — a tree rebuilds only
when its inputs changed since the last successful build or its output file is gone, and the stamp lives
in `frontend/target` so any source change forces a rebuild. A bare `mvn` therefore costs what `make`
costs: no `FE_FLAG`/`FE_RECORD` targets and no `frontend.skip` Maven property survive — they were
deleted when the gate moved into the build, and `make test` and a bare `mvn` expand to the same
command. Measured, an unchanged-tree `./mvnw -T 1C -Ppoc verify` settles near two minutes with all
three gates skipping.

That shifting settled the style-gate cites again: the checkstyle plugin now sits at
`pom.xml:558-590` (`includeTestSourceDirectory` false at `:578`, phase `validate`
at `:583`, goal `check` at `:586`) and `spring-javaformat-maven-plugin` at `:545-557` (phase
`process-sources` at `:551`, goal `apply` at `:553`). `pom.xml:25` and the native-plugin cites at
`:50-53` and `:137-160` are unchanged.

## The parity harness is the one instrument that is not CI

`examples/parity-agentic.sh` builds the same blueprint inputs under different `--flow` arms and prints
the columns a verdict is read from. Nothing invokes it automatically: `git grep -n parity-agentic HEAD
-- Makefile .github` returns nothing, so it is neither a CI step nor a `make` target. The arm is
`EMBABEL_SMITH_PARITY_FLOW` — `agentic` by default, `harness` the alternative, anything else a usage error that
exits 2 before anything is resolved or spent (`examples/parity-agentic.sh:106-126`). Its header gives
the reason it is a script rather than a test: it spends model calls on purpose, which is a decision a
human makes about whether an answer is worth paying for. What the arms concluded is on [[embabel-smith-builder]].

**The columns need reading before they are believed**, and the script's own header carries that
reasoning because two of the four were misread once (`examples/parity-agentic.sh:45-62,205-216`):

- `answered` = `grep -c 'received LLM response'`. The platform prints that line for an **action**'s
  response, not for each round inside a tool loop — those go out as `starting tool loop [...]` lines —
  so on a tool-loop arm the column counts landed action-level interactions and under-counts everything
  the loop did. `answered=0` beside hundreds of logged tool calls does **not** mean the model never
  answered: every one of those calls is a completion this grep never sees (`docs/architecture/builder.md`
  §Evidence records 386 and 440 calls against runs whose column read 0).
- `spent` = `grep -cE 'Retry attempt|timed out after'` is a **line** count, not an event count — about
  2.3× the events. Counted on one recorded log, its 116 matches decompose into 50
  `ChatClientLlmOperations … attempt N timed out` lines, 50 `LlmDataBindingProperties … Retry attempt N
  of 10 due to: … timed out` lines carrying the same timestamps as those 50 timeouts, and 16
  exception/summary lines. One timeout logs two lines.
- `offered` = `grep -cE 'starting tool loop \[[^]]'` counts **loops**, not calls, and the bracketed list
  is that step's own tool surface, which differs by input — so `offered>0` says a step was offered
  something, never that it declined a validator.
- `called` only became trustworthy at commit `19df658`. The pattern was `calling tool [A-Za-z]+\(`,
  which cannot match a snake_case name, and every tool a build actually reaches is snake_case
  (`read_doc`, `list_docs`, `list_specs`, `rank_specs`, `assemble_corpus`, `scan_spec`). It printed 0
  against logs holding hundreds of calls, so a zero in that column in any earlier run said nothing
  about whether the step used its tools.

**Evidence hygiene in `examples/out/`.** Each input writes `build.log`, `report.md` and `exit.txt` into
`examples/out/<blueprint>/<flow>/` (`examples/parity-agentic.sh:63,171,193-197`). Separate arms get
separate folders, so an agentic run and a harness run do not clobber each other — but a second run of
the *same* arm does, in place and at different moments: `build.log` truncates and fills continuously
while `report.md` and `exit.txt` are written only when the build ends. Two files in one folder can
therefore come from two different builds. The repo tracks none of it: `examples/out/` is gitignored
(`.gitignore:39`) and `git ls-tree -r --name-only HEAD -- examples/out` returns **0** — nothing, not even
the published YAML a build leaves there. (It used to return 27 files, all of them the TradingAgents specification's
published YAML; commit `3de6d4f` moved that specification to
`examples/blueprints/TradingAgents/single_instrument_analysis/`, where it is tracked.) The tracked half of
the example is `examples/blueprints/` — 54 files — and the split is deliberate: a blueprint is an input,
generated output is not. So a number quoted in a document came from somebody's local tree, not from the
repository, and the local tree shows how a cited run gets frozen: `examples/out/evidence-2026-11-23/`
(untracked, like everything else under `examples/out/`) carries a README recording that it was copied
`cp -a` from every `<input>/<flow>/` directory "before the 17:06 parity driver overwrote the agentic and
harness ones".

**The binding constraint on these runs is endpoint throughput, not the timeout knob**, and it is
measured rather than assumed: a 16-token completion took 16.7 s with `finish_reason=stop`, and a
600-token cap returned 294 tokens in 99.4 s ≈ 2.96 tok/s — against 8.5–30.7 tok/s at other hours with
nothing else running (`docs/architecture/builder.md` §Evidence). A spec-sized generation needs several times the
60 s Embabel allows one interaction, and ten retries do not change that. The clock also covers the
tool-loop round-trips, which is why a tool-heavy step spends part of its own timeout: in one harness run
`planWhatToReadNext` landed in 59.332 s — 0.668 s inside the ceiling — after which
`draftAgentSpecFromRoots` spent 40 timeouts across 43 tool loops (`docs/architecture/builder.md` §Evidence).

## Pre-commit hooks are opt-in per clone

`make setup` runs `setup.sh`, which: installs `pre-commit` (pipx, else `pip3 install --user`, else it
fails rather than half-installing), runs `pre-commit install`, installs the project skills from
`skills-lock.json` via `npx skills update`, installs the OpenSpec CLI if it is missing (`setup.sh:46-48`),
and finally curls six rule files — `typescript-best-practices`, `python-conventions`,
`jinja-best-practices`, `jinja-llm-prompts`, `skill-md-format` and `java-best-practices` — out of
`iromu/awesome-qwen` into `.qwen/rules/` (loop at `setup.sh:56-63`, the curl at `:64-65`). That last step is a plain
`curl -fsSL` under `set -euo pipefail`: with no network it is the failure that ends an
otherwise completed run. The OpenSpec CLI install outlived the planning trees: they were folded into
`docs/` and purged a second time on 2026-11-25, and `make setup` still installs the CLI so a new change
remains valid with `docs/` as what it edits ([[product-phase]]).

`.pre-commit-config.yaml` runs four things: **gitleaks** (secret scanning), `end-of-file-fixer`,
`trailing-whitespace`, and a local hook `make-lint` that shells out to `make lint`.

Note `core.hooksPath` is **unset** — the hooks live in `.git/hooks`, installed per clone. A fresh clone
that never ran `make setup` commits with no checks. (`setup.sh` handles one specific conflict: if the
install fails because `core.hooksPath` is set, it unsets it and retries.)

## The style gate is not optional

The checkstyle plugin is bound to Maven's **`validate` phase** and `<inherited>true</inherited>`, so
**every module build runs it** — a style violation fails the build before compilation
(`pom.xml:558-590`; phase `:583`, goal `check` `:586`). Two details that trip people up:

- `includeTestSourceDirectory` is **false** (`pom.xml:578`) — tests are not style-checked, main sources are.
- The plugin is configured at plugin level, not just in an execution, specifically so the bare
  `mvn checkstyle:check` CLI goal uses the project config instead of the plugin's `sun_checks.xml`
  default.

A sibling binding in the same block is easy to miss: `spring-javaformat-maven-plugin` is bound to
**`process-sources`** with the **`apply`** goal (`pom.xml:545-557`; phase `:551`, goal `:553`). Any
invocation that walks the lifecycle — `make build`, `make test`, `make install` — therefore
**rewrites source formatting in
place** before compiling, without reporting that it did. The checks alone do not: `make lint` runs a
direct `checkstyle:check` goal, which walks no lifecycle phase, and `scripts/lint-comments.py`, which
reads comments without touching them — both only report. A file that passes
`make lint` can still come back from `make build` with different whitespace.

`checkstyle.xml` delegates to Spring's `SpringChecks` (from `spring-javaformat-checkstyle`, Checkstyle
12.3.1) with `headerFile=${smith.root}/checkstyle-header.txt` — the `${smith.root}` prefix resolves to
the repo root so the gate holds when the goal is invoked from a module directory — and a copyright
pattern of `20\d\d`. So every main
source file must open with exactly the two lines `checkstyle-header.txt` declares — the SPDX form of
the license statement, credited to **Ivan Rodriguez** and identifying `Apache-2.0` — and carry
`@author Ivan Rodriguez`; see the team memory on author headers. Commit `7805939` replaced the
13-line Apache boilerplate with these two lines in every source file, so a new file copied from an
older snippet will fail the gate.
`checkstyle-suppressions.xml` waives `JavadocPackage`, since the repo carries no
`package-info.java` files.

Commit `a7a977a` is the commit that made this true everywhere, clearing roughly 4300 `SpringChecks`
violations: `this.` prefixes, complete `@param`/`@return` Javadoc, four-group import order,
parenthesized ternaries and lambda parameters, catch variables named `ex`, inner types moved to the
end of the outer type, unused imports removed. Expect any new file to be held to the same rules.

## Development infrastructure

`docker/docker-compose-infra.yml` is the development compose file: a `postgres:16` for the studio
([[embabel-smith-studio-storage]]) on host port **5433** with a named volume and a `pg_isready` healthcheck.
Its header comment and its `environment:` block agree on `embabel_smith`. The second file,
`docker/docker-compose.yml`, is the service stack the container leg runs — the studio, the runtime and
the a2ui surface as services, and a `storage` profile that raises postgres — and it is where port
**18090** gets published for the runtime and **18029** for the a2ui surface
(`docs/architecture/containers.md`).
