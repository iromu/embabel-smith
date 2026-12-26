# Codebase review: embabel-smith, 2026-12-26

A point-in-time static assessment of the shipped modules tree at branch `poc/iteration-12`, HEAD `7799dfd1`. No builds and no tests were run; every statement below is static evidence read from the working tree, and every finding carries its file and line.

## Scope and method

The review covers the `../../modules` tree (22 Maven modules carrying sources, 526 main and 367 test Java files, 65 frontend Vitest suites), the root build configuration, the four CI workflows, the gate scripts, and the docs map. `poc/` is excluded: it is frozen evidence behind the `poc` Maven profile and off the default reactor.

Provenance: three parallel reviewers were dispatched, one per workstream (builder side, runtime side, studio). Two died during a session suspend and left nothing; the one interim report (studio scope) was re-verified independently, and its corrections are recorded in section 7. All findings below were verified against the tree by the reviewer who assembled this report.

## Module map

| Module | Main | Test | Role |
|---|---|---|---|
| a2ui/a2ui-render | 2 | 2 | The shared A2UI presentation contract: the emitter, flow templates, built-in layout, golden fixtures pinning the wire shape |
| admin/admin-client | 9 | 5 | The library a runtime host installs to expose its own runs: pusher, ledger, run-entry types |
| admin/admin-server | 38 | 21 | The operator server: runtime registration, run watching, dashboard |
| builder/builder-common | 134 | 84 | The builder machinery as a library: blueprint, core, eval, improve, lifecycle, publish, retrieval, security, skill, tools packages |
| builder/builder-cli | 5 | 20 | The CLI surface over that library, and the native binary |
| model-endpoints | 1 | 1 | `ModelEndpointConfig`, the one endpoint-config contract consumed by studio and the runtime surfaces |
| runtime/runtime-common | 56 | 61 | The no-code execution engine: run service, trust tiers, lifecycle sidecar, form steps, remote bridges, script engines, platform-endpoints gate, trace recording, streaming |
| runtime/runtime-a2a | 8 | 24 | The A2A surface: JSON-RPC request handlers, agent card, source-derived skills |
| runtime/runtime-a2ui | 10 | 16 | The A2UI surface over the engine: A2A handlers, layout and status controllers, run progress events |
| runtime/runtime-cli | 5 | 5 | The Spring Shell REPL surface |
| runtime/runtime-tui | 8 | 5 | The terminal-UI surface |
| runtime/runtime-copilotkit | 7 | 5 | The CopilotKit chat surface: the `/api/copilotkit` endpoint family, engine in-process |
| runtime/runtime-msteams | 10 | 7 | The MS Teams surface: Bot Framework activities, JWT validation, Adaptive Card emitter |
| skills/skill-evaluator | 36 | 15 | The static Tier 1 skill evaluator the builder gates on |
| skills/skill-scripts-js | 2 | 1 | The in-JVM GraalJS engine that runs skill scripts |
| skills/skill-scripts-py | 3 | 2 | The in-JVM GraalPy engine that runs skill scripts |
| spec/spec-format | 32 | 19 | The spec format contract: AgentSpec and AgentsPack, step specs, readers, writers, validators, MCP and tool-group declarations |
| spec/spec-sources | 7 | 7 | Where specs live: resolution and publication |
| studio | 138 | 44 | The authoring and operating surface: 26 REST controllers, JPA storage with an H2 fallback, the Vue 3 + Quasar frontend under `frontend/` with 47 Vitest suites |
| testsupport | 0 | 2 | The test-support artifact: `OfferingContract`, `SidecarStub`, test-scoped by design |
| tools/tools-coding | 13 | 21 | A tool addon publishing an Embabel tool group under a named role; depends on neither runtime, studio nor builder |
| trace | 2 | 0 | The `TraceRecord` and `TraceStore` contract; the implementation is tested inside runtime-common |

## Enforced boundaries

Three Maven enforcer bans carry the architecture:

- The builder tree bans `org.iromu.embabel.smith.runtime:*` (`../../modules/builder/pom.xml`, the ADR 0002 sibling rule).
- The runtime tree bans `org.iromu.embabel.smith.builder:*` (`../../modules/runtime/pom.xml`, the same rule in the other direction).
- runtime-common bans `org.iromu.embabel.smith.a2ui:*` (`modules/runtime/runtime-common/pom.xml:161-174`), keeping the engine flow-agnostic; the surfaces that render (runtime-a2ui, runtime-copilotkit) consume a2ui-render instead.

Five ArchUnit test classes enforce layering at the bytecode level:

- `RuntimeArchitectureTest.java:22-30`: runtime never depends on `javax.tools` or `java.compiler`, the no-compilation promise.
- `BuilderArchitectureTest.java:28-42`: builder core depends on no feature package, and no production class depends on `java.net.http`; every model call goes through the Embabel layer.
- `StudioArchitectureTest.java:20-23` and `AdminServerArchitectureTest.java:20-23`: the same `java.net.http` ban.
- `SkillEvaluatorArchitectureTest.java:16-24`: the model, spi and util packages never depend on the validator package.

The `java.net.http` ban exists in three copies (builder, studio, admin-server). The studio test's comment acknowledges this: it replaced the byte-identical builder test.

## Findings

**F1 (Medium). RunController's trust-tier fallback silently picks the most permissive tier.**
`modules/studio/src/main/java/org/iromu/embabel/smith/studio/run/RunController.java:51-59`: `parseTier` returns `TrustTier.HIGH` for a blank tier and for an unparseable one alike. A typo in a client's tier string silently widens permissions instead of failing the request. The Makefile run targets treat the tier as a deployment answer (`EMBABEL_SMITH_TRUST_TIER`), which argues for an explicit value rather than a silent default.

**F2 (Medium-low). LoopService swallows auto-publish failures without a log line.**
`../../modules/studio/src/main/java/org/iromu/embabel/smith/studio/improve/LoopService.java`, `trigger()`: the `catch (LoopPushDisabledException)` path is reported (queued plus the `PUSH_DISABLED` code), but the `catch (RuntimeException)` path re-queues the candidate with no log and no user-facing reason. An operator watching a candidate sit pending cannot tell why auto-publish failed.

**F3 (Low). The two upload controllers duplicate the safe-materialization plumbing.**
`../../modules/studio/src/main/java/org/iromu/embabel/smith/studio/docs/DocsUploadController.java` and `.../store/PackUploadController.java` each carry their own copy of `MAX_FILES`, `ROOT_DISPLAY`, `materialize()` with the same escape guard, `withoutTempRoot()`, `messageOf()`, `deleteTree()`, `display()`, and an identical `MultipartException` handler with identical comments. Roughly six near-identical helpers per file. The lifecycles genuinely differ (docs keep the tree alive for later requests, packs delete it in `finally`), so the duplicated part is exactly the extractable helper set.

**F4 (Low-medium, process). The docker workflow's publish job is unreachable.**
`../../.github/workflows/docker.yml` triggers on `workflow_dispatch` only, while its `publish` job is conditioned on `github.event_name == 'push'`. The trigger can never produce a push event, so image publishing never runs from CI. The manual-only posture is a documented choice ("while the fixes are debugged"), but the publish job's condition is dead code under the current trigger.

**F5 (Low). Docker builds and the native binary have no push gate.**
`offline-verification.yml` is the only workflow gating push and PR (build, test, test-frontend, lint). `docker.yml` and `binary.yml` are manual. A push that breaks the container build or the native-image compilation is not caught until someone runs those workflows. `../../docker/smoke.sh` is shared between the Makefile and CI, so a local pass and a CI pass mean one thing, but only when someone runs them.

**F6 (Informational). The trace module ships two classes with zero tests.**
`../../modules/trace` holds `TraceRecord` and `TraceStore` with no test files. The implementation (`JsonlTraceStore`, `TraceRecorder`) is tested inside runtime-common, so the contract is exercised indirectly; the module itself has no direct coverage.

**F7 (Low). Studio's backend carries the thinnest test ratio of the large modules.**
138 main files against 44 test files (0.32), versus builder-common at 0.63 and runtime-common at 1.09. The frontend is well covered (47 Vitest suites, 18 in admin-server), but the backend's 26 REST controllers are covered only in part by 44 test files.

**F8 (Low). The root README's platform version is stale.**
`README.md:10` says "Built on Embabel 1.5.5" while `pom.xml:22` pins `<embabel-agent.version>1.5.6</embabel-agent.version>`; the bump landed as `2f5b13f9` during this review window. `modules/runtime/runtime-a2a/README.md:35` also cites 1.5.5 for the A2A starter, though that sentence is historical about what 1.5.5 implements and may still read true.

**F9 (Informational). Output-channel hygiene is mostly clean.**
Main-code `System.out` use is confined to builder-cli commands (`BuildCommand.java:249,266`, `BlueprintCommand.java:80`, `SkillRunCommand.java:55,63`), which is a legitimate CLI output channel. Thirteen test files print diagnostics through `System.out`; acceptable for integration tests, noisy in CI logs.

Clean signals, recorded because they shape how much the findings above matter: zero TODO/FIXME debt markers across `../../modules`; every file carries an SPDX header; comments state the non-obvious why rather than narrating; the feature-package organisation is real in both large modules; and the gate taxonomy is deliberate (SpotBugs gates High findings only, PMD dead-code and the unused-exports scan are report-only, mutation and coverage are opt-in).

## Tests and gates

- Physical split: surefire runs the `*Test` units, failsafe runs the `*IT` integration tests, `mvn verify` runs both. Tests needing a real model endpoint carry `@Tag("live")` and are excluded by default; the `live` Maven profile is the only opt-in, so `make test` is green with no endpoint configured.
- Frontend: Vitest runs through node against `node_modules` (studio 47 suites, admin-server 18), gated by `make test-frontend` and by CI.
- Pre-commit: gitleaks, end-of-file-fixer, trailing-whitespace, and `make lint` (spring-javaformat validate, checkstyle, `../../scripts/lint-comments.py`). Lint only, no tests: drift that passes pre-commit is caught by CI, which is how the stored-pack golden drift sat undetected until commit `3577bf3e`.
- CI: `offline-verification.yml` gates push and PR with build, test, test-frontend, lint. `docker.yml` and `binary.yml` are manual (F4, F5). `wiki-pages.yml` publishes the docs site on main.
- Local-only contracts: `layout-check` (headless Chrome over five studio routes) and the `e2e` journey (fixture backend plus Chrome click-through). Chrome is not provisioned in CI, so neither runs there.
- Mutation: PIT over spec-format, model-endpoints and spec-sources (`make mutation`), opt-in.

## Docs map

`../index.md` is the durable reference; `docs/architecture/` carries eleven pages (admin, builder, containers, engineering_principles, model-layer, modules, runtime, self-improvement-loop, studio-ui-design-language, studio, trust-and-lifecycle). `.wiki/` is machine-ingested project context and is tracked separately. A systematic docs-vs-code audit was not performed this round; the one verified divergence is F8, and the a2ui family ban matches the documented transport-binding ruling, enforced at `modules/runtime/runtime-common/pom.xml:161-174`.

## Corrections to the interim review claim

The studio-scope interim report stated: 22 REST controllers (actual: 26, verified by grep for `@RestController` under `../../modules/studio`); 47 frontend `client.ts` endpoints all matching backend handlers (`client.ts` carries 45 unique `/api/` string literals; the matching claim was not independently re-verified); programmatic JPA storage with an H2 fallback (verified: four `@Entity` classes under `studio/storage/entity`, and `StorageContext.java:82` builds the `jdbc:h2:` fallback); 138 main and 44 test files (verified).

## Working tree at review time

Branch `poc/iteration-12`, HEAD `7799dfd1`, one commit ahead of origin (`45ae82c0`). Dirty at review end: six `.wiki` files and `backlog.md`, all belonging to a parallel wiki-ingest session; they were left untouched. The two builder-common files dirty at review start (`SkillBuilderService.java`, `SkillFileReferences.java`) were committed as `2ccfc5aa` during the review. Five commits landed mid-review (`2ccfc5aa` through `7799dfd1`), including the Embabel 1.5.6 pin bump (`2f5b13f9`); the Java tree matched HEAD when this report was written.

## Not covered

- No build or test run; every statement is static.
- The 526 main classes were inventoried and structurally read (poms, package layout, class names, ArchUnit rules), and roughly forty files were read in full. Findings are evidence-backed but not exhaustive.
- `../../poc` is excluded by design. The frontends were reviewed structurally (test counts, the `client.ts` surface), not component by component.
- No runtime behaviour was verified: no live runs, no endpoint calls, no container boots.
