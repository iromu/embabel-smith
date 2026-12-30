---
title: "Runtime adapter: CLI + remote/MCP + remote-action invocation (POC 7, POC 13, POC 16)"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "poc/poc-7-runtime-adapter/src/main/java/org/iromu/embabel/smith/adapter/AdapterRunner.java"
  - "poc/poc-7-runtime-adapter/src/main/java/org/iromu/embabel/smith/adapter/ShellCommandTool.java"
  - "poc/poc-7-runtime-adapter/src/main/java/org/iromu/embabel/smith/adapter/ShellToolGroupFactory.java"
  - "agent-specs/shell-runner/steps/runCli.yml"
  - "poc/poc-13-remote-mcp/src/main/java/org/iromu/embabel/smith/remote/RemoteExplainerAgent.java"
  - "poc/poc-13-remote-mcp/src/main/java/org/iromu/embabel/smith/remote/RemoteMcpServerApp.java"
  - "poc/poc-16-remote-action/src/main/java/org/iromu/embabel/smith/remote/RemoteActionSidecar.java"
  - "poc/poc-16-remote-action/src/main/java/org/iromu/embabel/smith/remote/RemoteActionApp.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/remote/RemoteActionBridge.java"
  - "modules/runtime/runtime-common/src/main/java/org/iromu/embabel/smith/runtime/remote/RemoteBridges.java"
  - "modules/studio/src/main/java/org/iromu/embabel/smith/studio/remote/RemoteController.java"
  - "docs/architecture/runtime.md"
  - "docs/architecture/modules.md"
updated_at: "2026-12-21"
---

# Runtime adapter: CLI + remote/MCP + remote-action invocation (POC 7, POC 13, POC 16)

POC 7 is the **runtime adapter** claim (`docs/research/03-embabel-spec-agent-builder-design.md` §2.3): an agent spec is **not** locked to LLM-only
actions. A spec whose action declares `toolGroups: [shell]` gets the real `shell` tool injected by
the platform, so the spec can drive the host and run an actual CLI command — no orchestration
code. This is the **local-CLI bridge** of the "normal agent harness". POC 13 covers the **remote/MCP
bridge**: the same exported-goal-as-spec surface, published as an MCP tool and invoked over the
network. POC 16 covers the **remote-action bridge**: a GOAP plan plans over, and executes over
HTTP, an action running in a separate sidecar process. All three bridges are now exercised (see
[[what-the-pocs-prove]]).

**Where to launch them:** the per-POC guide is retired — `docs/guides/rerun-a-poc.md` was deleted at
`4df37ce9` and has no successor collection — and each POC module's own README carries its launch
command: POC 7 with `BUILDER_PACK_DIR=…/agent-specs/shell-runner`, POC 13 with `SERVER_PORT=` plus
`BUILDER_MCP_URL=`, POC 16 with `spring-boot:run`. Every `mvn -pl poc/…` needs `-Ppoc`, because the
POC reactor sits behind that profile and Maven can only select a module that is in the reactor — the
requirement is `docs/architecture/modules.md` §"POCs are frozen evidence", and the root Makefile adds
the flag via `POC=1` or a `MODULE` under `poc/`. The module READMEs print the commands without
`-Ppoc`, so as printed they fail. The run *evidence* for these three is `docs/research/04-poc-run-results.md` §7.2
(Runtime bridges, C11 / C16), with the per-POC entries under §Run evidence. POC 16's sidecar listens on
18090, the port the A2A surface serves, so running both at once means moving one.

## The `shell` tool group

- **`ShellCommandTool`** — the real executor behind the group. `runCommand` runs a command via
  `ProcessBuilder` (`bash -lc`) and returns a `CommandResult(exitCode, stdout, stderr)`. Pure and
  offline-testable.
- **`ShellToolGroup`** — a Spring `@Configuration` that exposes the group as a platform `ToolGroup`
  bean registered under the role `shell`.
- **`ShellToolGroupFactory`** — builds the `ToolGroup` from Java. Embabel's `ToolGroupMetadata` is
  a Kotlin interface whose only factory is a mangled companion and whose `getVersion()` is
  name-mangled, so it cannot be constructed directly from Java; the factory resolves the mangled
  companion method by signature and wraps it with `ToolGroup.Companion.ofTools`. The reflection is
  confined to this one class so the rest of the POC uses the clean `ToolGroup` API.

## The spec that uses it

`agent-specs/shell-runner/` declares `toolGroups: [shell]` on its `runCli` action (the rest is a
plain `UserInput → BackgroundMessage` spec). At run time the platform auto-registers the injected
group (`Registered tool groups: [math, shell]`), the action calls `runCommand({"command":"uname
-s"})`, and the goal returns the real output.

## How the run works

`AdapterRunner.run(packDir, input)` is POC 1's run path plus one addition: the
`StepSpecAgentScopeBuilder` is told the scope wants the `shell` group via a
`ToolGroupDescription` (so the platform injects `ShellCommandTool` for the `toolGroups: [shell]`
action). It loads and validates the specification, registers the types, assembles the flat step directory,
deploys, and runs a GOAP plan. The full run (goal achieved in ~4.5 s) is in
`docs/research/04-poc-run-results.md` §Run evidence evidence. See [[runtime-run]] for the base path and [[trust-tiers]] for how
the same `shell` group is gated behind a trust tier.

## The remote/MCP half (POC 13)

The other half of the "normal agent harness": an exported goal exposed to **external** MCP clients
over the network, not just ingested in-process. `poc/poc-13-remote-mcp` boots
`embabel-agent-starter-mcpserver`, which auto-publishes an exported goal as an MCP tool over
**Streamable HTTP** at `http://localhost:<port>/mcp`.

- **`RemoteExplainerAgent`** — a single goal `explainTopic(UserInput) → String` annotated
  `@Action` + `@AchievesGoal` + `@Export(remote = true, name = "explainTopic")`. The `@Export`
  annotation is what the MCP server picks up and publishes.
- **`RemoteMcpServerApp`** — a `@SpringBootApplication` that boots the MCP server, then connects to
  its own endpoint as an MCP client (the official Java MCP SDK): `initialize` → `listTools` →
  `callTool(explainTopic, {content, timestamp})`. It prints the published tools + input schemas and
  the remote result, then closes the context so `spring-boot:run` terminates.

Two things that only surface in the live run:

- The goal method needs **both** `@Action` and `@AchievesGoal` to register as a goal. An
  `@AchievesGoal`-only method is rejected (`MISSING_ACTION_ANNOTATION` / `MISSING_GOALS`) and no
  tool is published.
- The tool's input schema mirrors the `UserInput` type, so the call must supply **both** `content`
  and `timestamp` (a `content`-only call fails schema validation).

Endpoint-gated (the server-side action calls the model). Run with a free port (8080 may be taken by
another local service) and the client pointed at the same port — see `poc/poc-13-remote-mcp/README.md`
and `docs/research/04-poc-run-results.md` §Run evidence evidence. This is the "consume" side of [[exported-goal-as-spec]] across
processes.

## The remote-action half (POC 16)

The third bridge: a GOAP plan plans over, and executes over HTTP, an action running in a **separate
sidecar process** — the "normal agent harness" where a spec invokes an external worker. Unlike POC
13 (where the remote side *is* the Embabel agent publishing a goal), here the remote side is plain
code; `embabel-agent-remote`'s client pulls it in as a `RestAction` and the local GOAP planner drives
it.

- **`RemoteActionSidecar`** — a standalone JDK `HttpServer` (no extra deps) running deterministic
  code (digests the input text into word/char stats, no LLM). It serves the three endpoints the
  client consumes: `GET /api/v1/actions` (the catalog), `GET /api/v1/types` (empty — the action uses
  the built-in `UserInput`/`BackgroundMessage`), and `POST /api/v1/actions/execute` (body
  `{action_name, parameters}`, returns the output as a JSON object).
- **`RemoteActionApp`** — boots the `AgentPlatform`, starts the sidecar, pulls its action in as a
  `RestAction` (`RestServer.agentScope(platform)`), registers the built-in I/O types (the platform
  has no base domain types — the same `JvmType` seam POC 1 uses), adds a `BackgroundMessage` goal,
  deploys the scope + agent, and runs a GOAP plan over the remote action.

The GOAP variable-binding is the subtle part: the action's input variable is named `userInput` (to
match the `runAgentFrom` key) and its output `it` (to match the goal's output condition), and
`pre`/`post` are empty so the preconditions come from the input binding — that is what lets the plan
chain `UserInput → remoteDigest → BackgroundMessage`. The whole plan is deterministic and **LLM-free**
(the endpoint is only for platform boot). Live: the plan `remoteDigest` ran in `PT0.127S` and the
sidecar produced the result. Four offline `RemoteActionSidecarTest` tests pin the three-endpoint
contract. See `poc/poc-16-remote-action/README.md` and `docs/research/04-poc-run-results.md` §Run evidence evidence.

**In the product.** The POC's client is not what shipped. `runtime/remote/RemoteActionBridge` in
[[embabel-smith-runtime]] is the product's client for the same three-endpoint contract — plain
`java.net.http`, no remote library — and its only consumer is the studio's `remote/RemoteController`.
It lists what a sidecar advertises and runs the action a person names; it does not plan over it.
`embabel-agent-remote` is not a dependency of any `modules/` module, and the specification format has no step
kind that can name a remote action, so the `RestAction` chaining described above stays POC-only
(`docs/architecture/trust-and-lifecycle.md` §"Remote action bridges").
