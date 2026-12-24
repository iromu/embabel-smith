---
title: "The admin surface"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "docs/architecture/admin.md"
  - "modules/admin/README.md"
  - "modules/admin/admin-client/README.md"
  - "modules/admin/admin-server/README.md"
  - "modules/admin/pom.xml"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/AdminClientAutoConfiguration.java"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/AdminRunPusher.java"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/RunListingService.java"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/AdminRunsController.java"
  - "modules/admin/admin-client/src/main/java/org/iromu/embabel/smith/admin/client/AdminPushPayload.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/registry/RegistryController.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/registry/RegistryService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/probe/RuntimeProbeService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/probe/ReachabilityHistory.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/probe/ReachabilityController.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/discovery/RunDiscoveryService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/discovery/RunBoardCache.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/discovery/RunBoardController.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/observe/RunObservationService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/observe/RunFlow.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/observe/FailureSignalClassifier.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/dashboard/DashboardController.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/dashboard/DashboardService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/dashboard/DashboardView.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/dashboard/AgentView.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/metrics/MetricsController.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/metrics/MetricsService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/metrics/MetricsView.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/signals/FleetSignalService.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/signals/SignalController.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/demo/DemoRegistration.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/demo/DemoRunScript.java"
  - "modules/admin/admin-server/src/main/java/org/iromu/embabel/smith/admin/server/demo/DemoRuntimeController.java"
  - "modules/admin/admin-server/src/test/java/org/iromu/embabel/smith/admin/server/demo/DemoFeatureFlagIT.java"
  - "modules/admin/admin-server/frontend/src/App.vue"
  - "modules/admin/admin-server/frontend/src/views/"
  - "modules/admin/admin-server/frontend/src/export.ts"
  - "modules/admin/admin-server/src/main/resources/application.yml"
  - "modules/admin/admin-server/src/test/resources/application-local.yaml"
  - "modules/runtime/runtime-a2a/src/test/java/org/iromu/embabel/smith/a2a/AdminSurfaceEndToEndIT.java"
  - "modules/runtime/runtime-a2a/pom.xml"
  - "modules/runtime/runtime-a2ui/pom.xml"
  - ".github/workflows/binary.yml"
updated_at: "2026-12-23"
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
`admin-client` is the sanctioned runtime-side addition that makes a served surface sufficient. The
doc's connection map draws the five connections between the browser SPA, the server and one runtime —
the SPA's `GET /api/admin/*`, the listing pull, the registration push, the per-viewed-run SSE stream
and the probe — with the ruling that **no statistic crosses A2A**: the probe's read of the agent card
is the one A2A touch, for skill names only, and every run, event and metric figure travels the
listing, the push and the stream.

## The two modules

**`admin-client`** is an opt-in library: a conditional auto-configuration on
`embabel-smith.admin-client.enabled` with no `matchIfMissing`, servlet web only. An enabled runtime
serves `GET /api/admin/runs` — its in-flight and recent runs as `RunEntry` records (id, goal, status,
start time, a refusal's reason) — and `GET /api/admin/runs/{runId}/steps`, the steps one recorded run
carries in the trace store. The listing is built from an event ledger **plus a trace-store reader**,
because tier refusals and lifecycle blocks throw before a process ever exists. With `server-url`
configured it also self-registers and pushes snapshots every `push-interval` (5 s) — the push
direction exists for connectivity asymmetry, and the push carries the runtime's own address
(`selfUrl`) and an id defaulting to `spring.application.name` and the port. Five runtime surfaces
carry the dependency — cli and tui joined a2a and a2ui, and copilotkit joined them — but only the a2a
and a2ui launchers set the flag from `EMBABEL_SMITH_ADMIN_CLIENT_ENABLED`, default `"true"`, and the
beans are servlet-conditional: on the cli and tui, which pin `web-application-type: none`, the client
never loads. In `process-aot` the condition is decided at **build time**, so the server URL is the
push switch, not a second gate (`docs/architecture/admin.md` §admin-client).

**`admin-server`** is a long-lived web app like the studio, port **18091** by default, with its own
Vue 3 + Quasar frontend. It takes the `local` profile as its default like the studio and the runtimes
(264c5b52), so a plain dev run falls back to the gitignored `application-local.yaml`, and a
test-resources shadow keeps the ITs off a developer's local config. It registers runtimes (manually or
by self-registration — a pushed `selfUrl` adopts into an entry that carries no URL of its own),
probes each through its standard surface — reachability from `/api/v1/platform-info`, enriched with
goals, actions, models, tool groups and the agent card — every `embabel-smith.admin.probe-interval`
(30 s), merges pulled and pushed run listings, and follows a viewed run's buffered platform SSE
stream (`/events/process/{id}`) into a read-only flow view. Observation seeds and converges from the
**merged board listing** — pulled while the runtime answers, pushed otherwise — so a runtime that
only serves its listing flows, and a run in progress carries the goal the listing names (0a41bd47);
a run that ended before observation began gets its flow seeded with the steps its trace recorded.
Failure signals are classified apart: a failed step, a trust-tier refusal (the tier named, never
shown as a failed step — [[trust-tiers]]), an unregistered tool group, a run error. An unreachable
runtime is marked, not dropped, and keeps its last inventory — and every up/down flip the probe sees
lands in a per-runtime **reachability history**, the last twenty transitions in memory, served as
`GET /api/admin/runtimes/{identity}/transitions` (b0b3efd7), so a flapping runtime reads as flapping
and not only as its current verdict. The registry lives in memory only — the server writes nothing
to disk — so a restart starts empty and the runtimes re-register by push or by hand (865e4916).

Four packages sit beside registry, probe, discovery and observe:

- **`dashboard/`** (064351de) — `GET /api/admin/dashboard`: the agent dashboard. Every runtime's
  listing grouped by the goal each run ran, joined with the goals the runtime's inventory serves, so
  an agent that has never run still reads as served; agents with runs in flight head the list.
- **`metrics/`** (8adf2d18) — `GET /api/admin/metrics`: every 5 s one sample of the event flow — the
  summed gauge readings of every in-flight run — lands in an **hour-long ring** (720 samples) that
  lives in memory only — a restart starts it empty (0030e31b introduced the ring, 865e4916 took
  its `metrics-history.ndjson` store out); the served view buckets the listed runs by the minute
  they started with their failures over the same hour.
- **`signals/`** (868baab7) — `GET /api/admin/signals`: every listed run that failed or was refused
  across the registered runtimes, classified by the failure-signal classifier over the board cache,
  newest first, capped at the fleet's fifty most recent.
- **`demo/`** — the demo flag (`embabel-smith.admin.demo.enabled=true`, off by default; the profile
  gave way to the flag in 88253b84): a scripted demo agent loops a five-step plan at human pace with
  three seeded terminal runs of history (one failed), registers itself as its own runtime through the
  real registration path, and serves its own `/demo` surface — platform-info, agent card, listing and
  stream — so the visualizations have data without a fleet. No LLM is touched (8adf2d18).

Every registered runtime's board is refreshed on a five-second schedule behind a **board cache**
(09fb44df): dashboard, sampler, observation and the board reads serve cached boards, so a browser
poll costs the runtimes nothing and a dead runtime's connect timeout stays off the request path;
`GET /api/admin/runs` merges the fleet's listing server-side and the browser no longer fans out one
board request per runtime.

## The tabbed workspace

The frontend (90a745ff) is a topbar carrying the fleet's live reading — runtimes up, active runs,
events per minute — over a tab bar switching **six** views across a shared table language, wearing
the ruled mock's geometry and ink (25826312, 94b76468). **Overview** stacks the sampler's tiles and
charts over the registered runtimes as status cards counting their runs in flight. **Agents** is one
sortable fleet-wide table (picking an agent presets the runs table). **Runs** merges every runtime's
board into one fleet-wide table, and its export button downloads the filtered rows as CSV
(7320a928). **Signals** (868baab7) lists the fleet's failure signals with the kind, the detail that
names them and the tier a refusal was blocked by; picking a row opens the run's detail. **Fleet**
draws the runtime→goal topology over the registry, edges animating where a run is in flight and
unreachable runtimes marked down. **Metrics** draws the sampler's history charts alone — the headline
tiles were dropped here so the two views stop reading as duplicates (caa87036); overview carries the
right-now reading.

The view and the picks ride the hash (f5d9d118), so a refresh keeps its place and a run
(`#run/<identity>/<runId>`) or a runtime (`#fleet/<identity>`, 59a8c6e9) can be deep-linked; a
failed poll marks the topbar stale instead of silently keeping the last good view, and a hidden tab
polls nothing until the return to focus. Picking a run drills in under the runs tab with a back link
home: **Timeline** draws one run's steps as Gantt bars over an adaptive time axis — the running step
growing to a now cursor — and **Canvas** is the run's observed flow: Vue Flow over a dagre
rankdir-LR layout, the plan's steps as the studio's node cards, the edge into the running step
animated, heading the path with a progress ring and an events-per-minute flow gauge that glows while
the run's stream feeds it. Picking a registry card drills in under the fleet tab (59a8c6e9): the
runtime's head with its reach and address, the reachability transitions newest first, the served
inventory as chips, and its listed runs — from which picking a run opens the run's detail.
`RunBoard.vue` and `FleetRegistry.vue` are deleted at
HEAD; `AgentTopology.vue`, `FleetMetrics.vue`, `FlowGauge.vue`, `StepNodeCard.vue`, `StepTimeline.vue`,
`format.ts` and the `views/` directory carry the workspace.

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

No cost or model gauges (the trace record carries neither), **no trace store of its own** — a
viewed run's steps are fetched from the runtime that wrote them, over its served listing and its
`/api/admin/runs/{runId}/steps` endpoint — **no authentication** — an exposed port is a request
amplifier toward arbitrary registered URLs, so the guard is deployment-side — and no container
image; the matrix is three images ([[containers]]). Open residuals are rowed up in
`docs/evidence/backlog.md`.

See [[embabel-smith-runtime]], [[a2a-endpoint]], [[a2ui-surface]] and [[build-tooling]].
