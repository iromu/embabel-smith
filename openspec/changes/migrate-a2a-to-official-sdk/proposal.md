# Proposal

## Why

The runtime's A2A surface rides on `com.embabel.agent:embabel-agent-starter-a2a`, which transitively pulls in the deprecated `io.github.a2asdk:a2a-java-sdk-*` 0.3.x line. That project moved to `a2aproject/a2a-java` (`org.a2aproject.sdk`): the old repo 404s, the 0.3.x line is explicitly "not actively supported", and 1.x is the released, maintained line (`v1.6.0.Final`, 2026-12-17). Embabel's latest release (1.5.6) has not migrated, so the starter will keep dragging in dead coordinates. The standing blocker in `docs/evidence/blockers.md` §2 ("A2A protocol 1.0 BLOCKED waiting for io.github.a2asdk 1.0.0 to leave Alpha") waits for a release that will never come under the old coordinates. Migrating to the official SDK retires the deprecated dependency, removes the auto-config exclusion hack, and unblocks protocol 1.0.

## What Changes

- Replace `embabel-agent-starter-a2a` with `org.a2aproject.sdk:a2a-java-sdk-server-common` + `org.a2aproject.sdk:a2a-java-sdk-transport-jsonrpc` in `runtime-a2a` and `runtime-a2ui`.
- Package the adapter as a new Spring Boot starter module `runtime-a2a-starter` (user ruling 2026-12-29: more runtimes may need the surface); `runtime-a2a` becomes a thin host (launcher, surface-enablement defaults, ITs) that depends on it.
- Serve the REST binding alongside JSON-RPC by the 2026-12-29 fold ruling (folded from the separate change `add-a2a-rest-transport`, whose folder is deleted): declare `org.a2aproject.sdk:a2a-java-sdk-transport-rest`, map its paths and operations through `RestHandler`'s manual constructor behind a `@RestController`, bridge its `Flow.Publisher<String>` streaming to SSE, and declare the binding in the card's `supportedInterfaces` with `preferredTransport` staying `"JSONRPC"`.
- **BREAKING** (wire contract): move the A2A surface from protocol 0.3 to 1.0. Discovery path `/a2a/.well-known/agent.json` becomes `/.well-known/agent-card.json`; JSON-RPC method names change (`message/send` becomes `sendMessage`, and so on); the AgentCard shape changes (`supportedInterfaces` becomes the primary interface declaration, there is no `protocolVersion` field, `security` is renamed `securityRequirements`).
- Reimplement both surfaces' request handling and card derivation against the new SDK's `RequestHandler` SPI, with `JSONRPCHandler` constructed via its CDI-free constructor, behind a hand-written Spring MVC adapter: JSON-RPC dispatch plus SSE bridging of `Flow.Publisher`. No Quarkus, no CDI.
- Retire the library-auto-config exclusion half of `EmbabelSmithA2aEnvironmentPostProcessor` and the `com.embabel.agent.a2a` scan in `EmbabelSmithA2aAutoConfiguration`: the excluded library auto-config is no longer on the classpath. Keep the post-processor's surface-default contribution (`embabel-smith.a2a.enabled` turning on the servlet web app and port 18090), which hosts depend on.
- Revise the recorded "five operations, never six" ruling. 1.0 introduces `tasks/list` and `tasks/resubscribe`; the change must decide whether to serve or refuse them (design decision).
- Decide the task registry shape: keep the JSONL TraceStore as the single source of truth (task id == trace `runId`) behind a hand-rolled `RequestHandler`, or adopt the SDK's `DefaultRequestHandler` + `TaskStore` model (design decision).
- Re-derive the A2UI extension advertisement for `runtime-a2ui` against the 1.0 card shape.
- Add native-image reachability metadata for the new transitive dependencies (gson, protobuf-java-util, mutiny-zero).
- Update docs: `docs/architecture/runtime.md` deviation table, `docs/evidence/blockers.md` §2, `docs/evidence/backlog.md` (the 1.0 entry), and both module READMEs.

## Capabilities

### New Capabilities

- `a2a-agent-surface`: the runtime's A2A wire contract: agent card discovery, the JSON-RPC and REST bindings' operation set and dispatch, task lifecycle semantics (one run is one task, task id == trace `runId`, the trace store is the single registry), SSE streaming, and extension advertisement (A2UI), all re-expressed against A2A protocol 1.0 via the official `org.a2aproject.sdk` libraries. (The separate `a2a-rest-transport` capability idea from the folded change was merged into this one by the 2026-12-29 ruling.)

### Modified Capabilities

- None. `openspec list --specs` is empty: the project has no durable specs yet, so there is nothing to modify.

## Impact

- **Code**: `runtime-a2a` (4 main classes plus ITs) and `runtime-a2ui` (3 main classes plus tests): roughly 110 `io.a2a.*` import sites across ~20 files; a new Spring adapter; four Embabel SPI implementations replaced.
- **Modules**: new `runtime-a2a-starter` under `modules/runtime/` holding the adapter and SDK dependencies; `runtime-a2a` shrinks to launcher, surface defaults, and ITs.
- **Dependencies**: root `pom.xml` dependency management loses `embabel-agent-starter-a2a` and gains the `org.a2aproject.sdk` artifacts; both module poms change. The SDK targets Java 17, the repo is Java 25 (forward compatible); the SDK carries no Spring dependency, so there is no version conflict with Spring Boot 4.2.
- **External consumers**: existing 0.3 A2A clients break (discovery path, method names, card shape). That is intended and is the point of the change.
- **Docs**: `docs/architecture/runtime.md`, `docs/evidence/blockers.md` §2, `docs/evidence/backlog.md`, both module READMEs.
- **Wire (REST binding)**: proto-JSON via protobuf-java-util (`mergeIgnoringUnknownFields` parsing, `JsonFormat.printer` output), content types `application/json` for cards and `application/a2a+json` for operations, tenant-shaped paths (`/v1/tenants/{tenant}/messages`, `.../tasks/{taskId}`), Google-style error envelope. The JSON-RPC binding is unchanged.
- **Out of scope**: `runtime-msteams` (Adaptive Cards, not A2A), `runtime-copilotkit`, and the studio/admin surfaces (they gather stats via REST, not A2A; no A2A types outside the two runtime modules); the gRPC transport (serving it requires a gRPC server runtime Spring Boot does not provide).
