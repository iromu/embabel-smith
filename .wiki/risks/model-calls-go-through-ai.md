---
title: "Every prod model call goes through Embabel's Ai"
type: "risk"
status: "active"
language: "default"
source_paths:
  - "modules/builder/builder-cli/src/test/java/org/iromu/embabel/smith/builder/BuilderArchitectureTest.java"
  - "modules/studio/src/test/java/org/iromu/embabel/smith/studio/StudioArchitectureTest.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/core/AiSpecPromptCaller.java"
  - "modules/builder/builder-common/src/main/java/org/iromu/embabel/smith/builder/eval/AiPromptRewriter.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/config/StudioConfiguration.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/remote/RemoteActionBridge.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/core/AgentSpecMcpServersAutoConfiguration.java"
  - "modules/skills/skill-scripts-js/src/main/java/org/iromu/embabel/smith/skill/script/GraalJsSkillScriptExecutionEngine.java"
  - "docs/architecture/modules.md"
  - "docs/architecture/model-layer.md"
updated_at: "2026-12-18"
---

# Production model calls go through `Ai`, never the open endpoint

**Every model call in `modules/` goes through Embabel's `Ai` service** (`com.embabel.agent.api.common.Ai`).
No production class opens its own HTTP connection to a model endpoint. The invariant's settled wording —
why it exists, what the guard covers, that it is deliberately `prod`-only, and the two behaviour changes
the migration carried — is `docs/architecture/model-layer.md`. This page records the enforcement
mechanics and the places where the rule is easy to misread.

## Why it is load-bearing

With a raw call, a class needs its own base URL, API key and **model name**, so it reads
`ModelEndpointConfig` and picks `models.split(",")[0]`. Then the endpoint env vars have two masters:
Embabel's role config (`EMBABEL_MODELS_DEFAULT_LLM`, per-provider roles) and whatever the raw caller
guessed — change the model in one place and the other keeps calling the old one. Routing through `Ai`
also buys role-based selection, retry and cost tracking for free. `grep -rn 'models.split'
modules/*/src/main/java` is empty at HEAD, which is what that claim rests on.

## How it is enforced

Two ArchUnit rules over compiled bytecode — one per module that talks to a model,
`builder/BuilderArchitectureTest.noProductionClassDependsOnTheJdkHttpClient` and
`studio/StudioArchitectureTest.noProductionClassDependsOnTheJdkHttpClient`:

```java
noClasses().should().dependOnClassesThat().resideInAnyPackage("java.net.http..").check(BUILDER);
```

Each imports its own module's production classes only (`ImportOption.Predefined.DO_NOT_INCLUDE_TESTS`),
so the check reads bytecode rather than source text — which also catches a fully-qualified
`java.net.http` use, something the import-text scan these replaced (`NoDirectModelRequestTest`, deleted
in the testing wave) missed. Neither rule carries a `@Tag`, so `make test` catches a violation with no
endpoint needed. The builder's test additionally holds a layering rule (core depends on no feature
package). A module that carries no such rule is asserting nothing. Three production classes import
`java.net.http`, and none is a model call: `runtime-common`'s `remote/RemoteActionBridge` calls a
remote-action sidecar's catalog and execute endpoints, and its
`core/AgentSpecMcpServersAutoConfiguration` brings a specification's declared MCP servers up over transports;
`skill-scripts-js`'s `GraalJsSkillScriptExecutionEngine` serves the script `fetch` tool, restricted to
the domains `embabel-smith.tools.scripts.fetch-domains` allows. No module carrying such an import has a
guard. `spec-sources`, `skill-evaluator` and the `tools` addons
likewise carry no guard because they hold no model call. The A2A surface lives inside
`modules/runtime/runtime-a2a` (the old `a2a-starter` module is gone), and its request handler
(`a2a/RunBackedA2ARequestHandler`) is a transport into `AgentSpecRunService` rather than a model caller
of its own — so that module carries no guard either, and **do not add a guard to
the A2A handler**: it is a transport, and a guard there would imply it has a model call to route.

The call sites that migrated (`LlmPromptRewriter`, `FlowPromptCaller`, `LlmFlowPromptCaller` are all
absent from the tree):

| Was (raw `HttpClient`) | Now (through `Ai`) |
| --- | --- |
| `builder/eval/LlmPromptRewriter` (deleted) | `builder/eval/AiPromptRewriter` |
| `studio/generate/FlowPromptCaller` + `LlmFlowPromptCaller` (deleted) | the builder's `core/SpecPromptCaller` → `core/AiSpecPromptCaller` |

`StudioConfiguration` builds those once as beans: `specPromptCaller(Ai)` (`LlmOptions.withDefaults()
.withTemperature(0.2).withMaxTokens(12000)` — the budget the deleted `LlmFlowPromptCaller` carried) for
generate and extract, and `promptRewriter(Ai)` for the eval refiner and the self-improvement loop.
`BuildCommand` lost its `baseUrl`/`apiKey`/`model` constructor arguments along with the env lookups that
fed them.

The two behaviour changes are stated in `docs/architecture/model-layer.md`; the locks are here: the system prompt
now goes through `PromptRunner.withSystemPrompt` and is skipped when blank, verified by
`AiSpecPromptCallerTest` (`verify(runner).withSystemPrompt(...)`, and `never()` for a blank one); and no
`prod` test asserts wire-level message text any more — `LiveBuildIntegrationIT` asserts the
caller-visible outcome.

## A second interface, still one model layer

`AiSpecPromptCaller` implements two seams: `SpecPromptCaller`, and
`core/ReferenceAwarePromptCaller` — a `@FunctionalInterface` whose one method is
`call(system, user, LlmReference)`. `skill/EvalRunner` uses it for the with-skill arm, where the reference
is the skill's `Skills` and attaching it is what puts the specification's script tools in the request beside the
prompt. The property the arrangement depends on is stated in the class javadoc: the reference attaches to
the same `PromptRunner` a plain call builds, so a reference-carrying call differs by the reference and
nothing else. That is why the seam does not weaken the rule — an `LlmReference` contributes capability
*tools*, not a choice of model, so there is still no second decision point about which model answers.
`EvalRunner` takes the seam or refuses; a caller that cannot carry a reference raises rather than
degrading to the plain call, which would leave the with-skill arm answering as though nothing were
attached.

## Do not

- Do not add a `java.net.http` (or other direct-**model**-endpoint) import under a `modules/*/src/main/java`
  that carries one of the guard tests. The ban is per-module, not repo-wide, so nothing fails the build if
  you route a *model* call through a raw client inside the runtime — that is exactly why this rule needs a
  human reviewer and not only a green reactor. Add a collaborator on `Ai` instead.
- Do not read a model name out of `ModelEndpointConfig` in `modules/`. It survives there only as the endpoint
  gate ([[model-endpoint]]) and as the configured-default readout in `rest/StatusController.java`; the
  platform chooses the model.
- The guard is deliberately **prod-only**: the POCs keep raw callers on purpose (POC 24's raw-prompt arm,
  POC 25's `RawChatCaller`, POC 23's remote embedder). Don't "fix" them.

Related: [[embabel-smith-builder]], [[embabel-smith-studio-web]], [[studio-process-workspace]], [[model-endpoint]].
