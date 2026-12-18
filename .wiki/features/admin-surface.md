---
title: "The admin surface"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "docs/architecture/admin.md"
  - "modules/admin/pom.xml"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/AdminClientAutoConfiguration.java"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/AdminRunPusher.java"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/RunListingService.java"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/AdminRunsController.java"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/AdminPushPayload.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/registry/RegistryController.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/registry/RegistryService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/probe/RuntimeProbeService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/discovery/RunDiscoveryService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/observe/RunObservationService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/observe/RunFlow.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/observe/FailureSignalClassifier.java"
  - "modules/admin/admin-server/src/main/resources/application.yml"
  - "modules/runtime/runtime-a2a/src/test/java/org/iromu/embabel/smith/a2a/AdminSurfaceEndToEndIT.java"
  - "modules/runtime/runtime-a2a/pom.xml"
  - "modules/runtime/runtime-a2ui/pom.xml"
  - ".github/workflows/binary.yml"
updated_at: "2026-12-18"
---

# The admin surface

`modules/admin/` is the operator's read-only window into a fleet of Embabel Smith runtimes — the way
Spring Boot Admin is for a fleet of Spring apps: register runtimes, see what they serve, and watch
their runs flow as they happen. The durable statement is
[`docs/architecture/admin.md`](../../docs/architecture/admin.md).

It exists because every rich endpoint an admin could use is keyed by a process id that no remote
observer can discover, and upstream will not fill the gap — its observability line is export-only
(Prometheus/OTel, no query API; verified against upstream `main` on 2026-12-13). The ruling that
settled the shape: the admin connects only to the runtimes' **standard served endpoints**;
`admin-client` is the sanctioned runtime-side addition that makes a served surface sufficient.

## The two modules

**`admin-client`** is an opt-in library: a conditional auto-configuration on
`embabel-smith.admin-client.enabled` with no `matchIfMissing`, servlet web only. An enabled runtime
serves `GET /api/admin/runs` — its in-flight and recent runs as `RunEntry` records (id, goal, status,
start time, a refusal's reason) — and `GET /api/admin/runs/{runId}/steps`, the steps one recorded run
carries in the trace store, in execution order (empty when the run never reached a record, or the
host carries no trace store). The listing is built from an event ledger **plus a trace-store
reader**, because tier refusals and lifecycle blocks throw before a process ever exists and an
events-only ledger would miss them. With `server-url` configured it also self-registers
and pushes snapshots every `push-interval` (5 s) — the push direction exists for connectivity
asymmetry: the server cannot always reach the runtime, so the runtime introduces itself. The push
carries the runtime's own address (`selfUrl`, built from the server port) and an id that defaults to
`spring.application.name` and the port — `name:port`, the port defaulting to 8080 — so the registry
can pull a listing and follow an event stream at an address it holds; a host with no application
name stays id-less and its pushes stay disabled, an id-less registration being refused anyway. All
four runtime surfaces carry the dependency — cli and tui joined a2a and a2ui on it — and each
declares `spring.application.name`, but the beans are servlet-conditional: on the cli and tui, which
pin `web-application-type: none`, the client never loads. The a2a and a2ui launchers set the flag
from `EMBABEL_SMITH_ADMIN_CLIENT_ENABLED`, default `"true"`. In `process-aot` the condition is
decided at **build time**, so the server URL is the push switch, not a second gate a native build
could freeze out (`docs/architecture/admin.md` §admin-client).

**`admin-server`** is a long-lived web app like the studio, port **18091** by default, with its own
Vue 3 + Quasar frontend. It registers runtimes (manually or by self-registration — a pushed
`selfUrl` adopts into an entry that carries no URL of its own), probes each
through its standard surface — reachability from `/api/v1/platform-info`, enriched with goals, actions,
models, tool groups and the agent card — every `embabel-smith.admin.probe-interval` (30 s), merges
pulled and pushed run listings, and follows a viewed run's buffered platform SSE stream
(`/events/process/{id}`) into a read-only flow view. A run that ended before observation began gets
its flow seeded with the steps its trace recorded — pulled from the runtime's steps endpoint — so the
canvas carries the plan that ran instead of an empty stage. Failure signals are classified apart: a failed
step, a trust-tier refusal (the tier named, never shown as a failed step —
[[trust-tiers]]), an unregistered tool group, a run error. An unreachable runtime is marked, not
dropped, and keeps its last inventory. The registry persists as `registry.json` at mode `0600` under
`~/.embabel-smith/admin` (`EMBABEL_SMITH_ADMIN_DIR` overrides) — a registry of URLs needs no database.

## Read-only is pinned, not promised

`ReadOnlyRouteTableIT` asserts the served route table holds no kill, cancel or run-triggering
operation — the runtime surface has `DELETE /api/v1/process/{id}`; this server never calls it.
`AdminServerArchitectureTest` pins the raw-`HttpClient` ban ([[model-calls-go-through-ai]]'s sibling
rule, applied to the admin's own outbound calls). The native A2A binary proves the listing:
`binary.yml`'s smoke curls `GET /api/admin/runs` of the compiled image and requires a JSON array
([[native-binary]]). The end-to-end chain is `AdminSurfaceEndToEndIT` in runtime-a2a's tests: a real
enabled runtime, a stubbed model, registration merged, probe answered, a tier refusal read as a
refusal, an in-flight flow advancing then converging.

## What it does not carry

No cost or model gauges (the trace record carries neither), no trace-read endpoint beyond the
listing and the steps one run recorded, **no authentication** — an exposed port is a request amplifier toward arbitrary registered
URLs, so the guard is deployment-side — and no container image; the matrix is three images
([[containers]]). Open residuals are rowed up in `docs/evidence/backlog.md`.

See [[embabel-smith-runtime]], [[a2a-endpoint]], [[a2ui-surface]] and [[build-tooling]].
