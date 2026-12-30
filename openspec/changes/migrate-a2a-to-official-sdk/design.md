# Design

## Context

See proposal.md - Why for motivation. The current state that shapes the approach:

- `runtime-a2a` and `runtime-a2ui` each declare `com.embabel.agent:embabel-agent-starter-a2a`, whose `AgentA2AAutoConfiguration` drags in `io.github.a2asdk:a2a-java-sdk-*` 0.3.x. Four classes implement Embabel's seams: `RunBackedA2ARequestHandler` + `SourceDerivedAgentCardHandler` (runtime-a2a), `A2uiA2ARequestHandler` + `A2uiAgentCardHandler` (runtime-a2ui). Roughly 110 `io.a2a.spec.*` import sites across ~20 files.
- The surface is a Spring Boot 4.2 servlet host: `A2aConfiguration` wires beans by hand, the endpoint path is `/a2a`, the card advertises `protocolVersion 0.3.0`, `streaming(true)`, `pushNotifications(false)`, empty extensions, and `AgentCardPageController` renders a human-readable card page.
- `JsonlTraceStore` is the single task registry: one run is one task, task id == trace `runId`, `tasks/get` reads the trace file. No second registry exists.
- `EmbabelSmithA2aEnvironmentPostProcessor` does two unrelated jobs: excludes the library's auto-config (two card handlers fail the boot) and contributes surface defaults (`embabel-smith.a2a.enabled=true` turns on the servlet web app and port 18090, host-configurable via addLast precedence).
- The SDK (1.6.0.Final) has no Spring integration; its reference server is Quarkus/CDI/Vert.x. But `JSONRPCHandler` (transport-jsonrpc) exposes a CDI-free basic constructor whose javadoc defines the transport contract for any HTTP framework, and `DefaultRequestHandler` has a manual `Builder`. The SDK serializes wire types with Gson; the repo uses Jackson 3.

## Goals / Non-Goals

**Goals:**

- Retire `io.github.a2asdk` from the runtime classpath entirely.
- Package the A2A adapter as a reusable Spring Boot starter so more runtime hosts can embed the surface (user ruling 2026-12-29).
- Serve the REST binding alongside JSON-RPC (user ruling 2026-12-29, folded from the separate change `add-a2a-rest-transport`).
- Serve the A2A surface on protocol 1.0 over the official `org.a2aproject.sdk` libraries, behind a hand-written Spring MVC adapter. No Quarkus, no CDI, no Vert.x at runtime.
- Keep `JsonlTraceStore` as the single task registry. Task id == trace `runId`.
- Keep the single-servlet-host runtime shape and the `embabel-smith.a2a.enabled` surface-enablement contract.
- Unblock the "A2A protocol 1.0" backlog entry and clear `docs/evidence/blockers.md` §2.

**Non-Goals:**

- No gRPC transport: serving it requires a gRPC server runtime Spring Boot does not provide. The REST binding rides in this change by the 2026-12-29 fold ruling.
- No push notifications, no auth on the surface (as today; the card keeps `pushNotifications(false)`).
- No 0.3 wire compatibility or dual-stack window (the break is intended).
- No changes to `runtime-msteams`, `runtime-copilotkit`, studio, or admin surfaces.
- No task-id mapping layer or second registry.

## Decisions

### 1. Artifacts: server-common + transport-jsonrpc, pinned at 1.6.0.Final

Root dependency management pins `org.a2aproject.sdk:a2a-java-sdk-parent:1.6.0.Final` (latest GA; `main`'s 1.6.1 is SNAPSHOT; repo rule: latest GA unless there is a reason). Both modules declare `a2a-java-sdk-server-common` + `a2a-java-sdk-transport-jsonrpc`; `a2a-java-sdk-spec` arrives transitively.

The adapter is packaged as a Spring Boot starter module, `runtime-a2a-starter` (user ruling 2026-12-29: "I want a starter, because I might need this on more runtimes"). The starter holds the SDK dependencies, the hand-rolled `RequestHandler`, the card derivation, the Spring MVC controller, and the `JSONRPCHandler` wiring, and registers its auto-configuration. `runtime-a2a` becomes a thin host (launcher application, surface-enablement post-processor, ITs, native profile) that depends on the starter; any other runtime host that wants the surface depends on the starter instead.

Alternatives considered:

- `a2a-java-sdk-reference-jsonrpc`: the Quarkus/CDI/Vert.x reference implementation. Would force a second container model into a servlet host. Rejected.
- `compat-0.3` modules: re-coordinate 0.3 under the new group. Same adapter work, no protocol gain, keeps the surface on a line upstream does not support. Rejected.
- Quarkus sidecar process: rejected; violates the single-servlet-host runtime shape the module poms state.
- In-module adapter with no starter (the original shape of this design): rejected by the 2026-12-29 ruling in favor of reuse across runtimes.
- A starter per transport (JSON-RPC and REST as separate starters): premature; by the 2026-12-29 fold ruling both bindings ride in `runtime-a2a-starter`.

### 2. SPI: hand-rolled `RequestHandler` (ruling 2026-12-29)

Implement `org.a2aproject.sdk.server.requesthandlers.RequestHandler` directly. `RunBackedA2ARequestHandler`'s run-bridging logic ports over; `JsonlTraceStore` remains the single task registry and task id == trace `runId`.

Alternative considered: `AgentExecutor` + `DefaultRequestHandler.builder()` + a `TaskStore` adapter over the trace. Rejected because the SDK generates its own task ids, which diverge from `runId`; reconciling them needs a mapping layer that acts as a second registry, violating the recorded invariant. `DefaultRequestHandler`'s queue-manager and event-kind machinery also adds machinery the hand-rolled seam does not need.

### 3. Operation set: serve the full set minus push notifications (ruling 2026-12-29)

The recorded "five operations, never six" ruling is superseded. The surface serves:

- `sendMessage`, `sendStreamingMessage`, `getTask`, `cancelTask` (ported from today's `message/send`, `message/stream`, `tasks/get`, `tasks/cancel`).
- `tasks/list`: backed by the trace store. `ListTasksRequest` filters (contextId, status, pageSize, pageToken, historyLength, statusTimestampAfter, includeArtifacts) map onto trace queries; any filter the trace cannot express exactly gets a documented degradation, not silent drift.
- `tasks/resubscribe`: replay the task's recorded events from the trace, then follow live updates via the existing per-run streaming machinery, bridged to `Flow.Publisher<SendStreamingMessageResponse>`. A completed task replays history, emits its final state, and completes.

Refuse: push notification config CRUD. The card keeps `pushNotifications(false)` and those operations return a JSON-RPC error. The ruling question covered only `tasks/list` and `tasks/resubscribe`; push notifications stay out, matching current behavior.

### 4. HTTP adapter: Spring MVC controller over `JSONRPCHandler`'s basic constructor

The base adapter auto-configuration lives in `runtime-a2a-starter`; `runtime-a2a` keeps only the launcher, the surface-enablement post-processor, and the ITs. A surface that needs a different card (runtime-a2ui's A2UI extension) overrides the card bean.

One `@Configuration` per surface constructs `JSONRPCHandler` via `JSONRPCHandler(agentCard, requestHandler, executor)` (the CDI-free constructor); one controller owns the endpoints:

- `POST /a2a`: parse the JSON-RPC 2.0 envelope, dispatch by `method` to `JSONRPCHandler`'s typed methods, serialize the response. Streaming methods return `Flow.Publisher<SendStreamingMessageResponse>` bridged to `SseEmitter`; each item is one `data:` event carrying a full JSON-RPC response object. `UnsupportedOperationError` is thrown before the stream opens, so the controller returns HTTP 4xx without opening SSE.
- `GET /.well-known/agent-card.json`: the 1.0 card JSON (discovery moves here per 1.0). The existing HTML card page (`AgentCardPageController`) stays for humans.
- The JSON-RPC endpoint path stays `/a2a` and is declared in the card's `supportedInterfaces`.

Serialization: SDK wire types serialize through the SDK's own serializer (entry point to be confirmed in transport/jsonrpc; see Risks). Never route SDK types through the repo's Jackson 3; the repo's Jackson stays for its own APIs and `stepSpecTypeCompatModule` is unaffected.

Alternative considered: reuse the reference implementation's Vert.x route registration. Rejected; drags Vert.x into the servlet host for no gain.

### 5. Card derivation from spec source

Build `org.a2aproject.sdk.spec.AgentCard` (a record) from `AgentPlatform` and `SpecSourceSkills` (ported):

- `supportedInterfaces` declares the JSON-RPC binding + the `/a2a` URL; `preferredTransport` keeps its default `"JSONRPC"`.
- No `protocolVersion` field exists in 1.0; version negotiation is structural.
- `securityRequirements` (renamed from `security`) stays empty. Capabilities: `streaming(true)`, `pushNotifications(false)`.
- The card's identity fields were copied "verbatim from the library" (provider `Embabel`, documentation URL). Once the starter is gone that justification dies; the default is the repo's own identity. See Open Questions.

### 6. A2UI extension advertisement (runtime-a2ui)

The 1.0 `AgentCard` has no `extensions` field, so `A2uiAgentCardHandler`'s `AgentExtension` advertisement cannot port as-is. Candidate mechanisms in 1.0: capabilities-level extensions, skills, or the extended-card concept (`JSONRPCHandler.onGetExtendedCardRequest` / `@ExtendedAgentCard`). A spike decides. The transport-binding ruling (A2UI rides A2A only, 2026-12-20) is unchanged by this migration.

### 7. Retire the exclusion half, keep the surface defaults

Remove `excludeLibraryAutoConfiguration` from `EmbabelSmithA2aEnvironmentPostProcessor` and retire the `com.embabel.agent.a2a` component scan in `EmbabelSmithA2aAutoConfiguration` (and its auto-registration). Keep `contributeSurfaceDefaults`: hosts enable the surface with `embabel-smith.a2a.enabled` and rely on the servlet + port 18090 defaults. That half is the module's own product contract, not library mitigation.

### 8. Native image

Add reachability metadata for the new transitive dependencies (gson, protobuf-java-util, mutiny-zero) and run the existing native build gate early in the migration order, not last. The SDK targets Java 17; the repo is Java 25 (forward compatible). The SDK carries no Spring dependency, so there is no conflict with Spring Boot 4.2.

### 9. Starter gating and web-type ownership

The starter's auto-configuration is conditional on `embabel-smith.a2a.enabled` and contributes no `spring.main.web-application-type` or `server.port` decision; hosts own those. This keeps the core of the 2026-11-30 boundary ruling (a library may not decide its host's web-application type) while enabling reuse: `runtime-a2a`'s post-processor still contributes the servlet and port 18090 defaults for its own host, and other hosts decide for themselves. An off-state test pins that with the property off the starter registers nothing (no beans, no endpoints). The engine module stays free of servlet dependencies; the starter is the only servlet-carrying library in the surface family.

### 10. REST binding rides in this change (ruling 2026-12-29)

The separate change `add-a2a-rest-transport` was folded into this change by user ruling on 2026-12-29; its folder is deleted and its content is scope here. The binding is served by `org.a2aproject.sdk:a2a-java-sdk-transport-rest`'s `RestHandler`, constructed through its plain manual constructor (`RestHandler(@Nullable AgentCard, AgentCardCacheMetadata, RequestHandler, Executor)`), documented for programmatic non-CDI usage and naming Spring as a host framework. A `@RestController` maps its methods' `HTTPRestResponse` results directly; streaming (`HTTPRestStreamingResponse` carrying a `Flow.Publisher<String>`, content type `text/event-stream`) bridges to `SseEmitter` with the same pattern as JSON-RPC. Wire: proto-JSON via protobuf-java-util, content types `application/json` for cards and `application/a2a+json` for operations, tenant-shaped paths (`/v1/tenants/{tenant}/messages`, `.../tasks/{taskId}`), Google-style error envelope. The card declares the REST binding in `supportedInterfaces`; `preferredTransport` stays `"JSONRPC"`. The single-tenant shape and a CDI-free runtime smoke of the manual constructor are pinned during implementation (see Open Questions).

## Risks / Trade-offs

- [CDI-free operation of `JSONRPCHandler` and a hand-rolled `RequestHandler` under plain Spring is unverified] → spike 1 before porting: construct both outside a CDI container and run the existing ITs against the result.
- [SDK envelope (de)serialization entry point not yet located] → spike 2: identify the SDK's JSON-RPC serializer in transport/jsonrpc and reuse it; build no second serializer for wire types.
- [A2UI extension mechanism in 1.0 unclear] → spike 3 decides extensions vs extended-card; the transport-binding ruling holds either way.
- [0.3 clients break: discovery path, method names, card shape] → intended and the point of the change; migration note in the module READMEs; contract fixtures updated in the same change.
- [`tasks/resubscribe` replay is new machinery] → reuse the existing per-run streaming; ITs pin history replay, live follow, and completion on terminal state.
- [Native-image reachability for new dependencies] → metadata plus the early native gate (Decision 8).
- [Gson and Jackson 3 coexistence invites mixing] → rule: SDK types serialize only via the SDK's mapper; repo Jackson only for repo types.
- [Starter auto-config leaks into hosts that did not ask for the surface] → gate on `embabel-smith.a2a.enabled` with an off-state test pinning "nothing happens" (no beans, no endpoints), per repo practice for contained defaults.
- [Module cycle when the starter depends on engine types and hosts depend on the starter] → the starter depends on engine types (`AgentSpecRunService`, `TraceStore`) but the engine never depends on the starter; enforce with the existing architecture tests.
- [`RestHandler`'s manual constructor is documented non-CDI but its runtime behavior under plain Spring is unverified] → spike 1's CDI-free smoke covers both handlers before porting; tenant nullability is unverified and pinned during implementation.

## Migration Plan

1. Spikes on a `feature/` branch: CDI-free wiring, serialization entry point, A2UI extension mechanism.
2. Dependency swap: root dependency management + the starter pom; drop `embabel-agent-starter-a2a`.
3. Create `runtime-a2a-starter` with the adapter: `RequestHandler` implementation, card derivation, Spring adapter controller, discovery endpoint; auto-configuration gated on the enablement property.
4. Make `runtime-a2a` a thin host (launcher, surface-enablement post-processor, ITs, native profile) depending on the starter.
5. Serve `tasks/list` and `tasks/resubscribe` (trace-backed list; replay + live subscribe).
6. Serve the REST binding: CDI-free smoke of `RestHandler`, `@RestController` over its methods, card interface entry, proto-JSON through the SDK mapper.
7. Port `runtime-a2ui`: A2UI handler and extension advertisement (overrides the card bean).
8. Retire the exclusion half and the auto-config class; keep surface defaults.
9. Update ITs and contract fixtures; run the native gate.
10. Docs: `docs/architecture/runtime.md` deviation table, `docs/evidence/blockers.md` §2, `docs/evidence/backlog.md` (1.0 entry), both module READMEs.

Rollback: per-module revert. `JsonlTraceStore`'s format is unchanged by this migration, so there is no data migration and no rollback concern.

## Open Questions

- Card identity fields (provider, documentationUrl) were "library verbatim"; repo identity or keep the old values? Default: repo identity.
- Error code for refused push-notification-config operations: JSON-RPC method-not-found (-32601) or a structured error payload.
- `tasks/list` pagination token format: opaque token or `runId`-based.
- Starter module name and path: recorded as `runtime-a2a-starter` under `modules/runtime/` (flat sibling of `runtime-a2a`); confirm or rename before implementation.
- REST single-tenant shape: null tenant or fixed tenant, and the non-tenant path form; pinned during implementation.
- REST binding gating: same `embabel-smith.a2a.enabled` gate as JSON-RPC, or its own property.
