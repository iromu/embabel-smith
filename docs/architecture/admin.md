# The admin surface

The operator's read-only window into a fleet of Embabel Smith runtimes — the way Spring Boot Admin is
for a fleet of Spring apps: register runtimes, see what they serve, and watch their runs flow as they
happen. It is two modules under `modules/admin/`: `admin-client`, a library that gives each web-served
runtime a listing of its own runs, and `admin-server`, the application that watches the fleet.

## Why the surface exists

Every rich runtime endpoint an admin could use is keyed by a process id that no endpoint lets a remote
observer discover: `AgentPlatform` exposes `getAgentProcess(String id)` and no enumeration, A2A has no
list-tasks, and the trace record's `runId` is a fresh UUID unrelated to the process id. Upstream will
not fill the gap — verified against its `main` on 2026-12-13: the observability line is export-only
(Prometheus/OTel, a snapshot repository, no query API). Upstream builds the actuator, not the admin
server.

The ruling that settled the shape: the admin connects only to the runtimes' **standard served
endpoints**, and `admin-client` is the sanctioned runtime-side addition that makes a served surface
sufficient — not an ops feed embedded inside a runtime.

## The two modules

The family aggregator `modules/admin/` holds `admin-client` (a library) and `admin-server` (an
application), GAVs `org.iromu.embabel.smith.admin:{admin-client,admin-server}`; the product names
`embabel-smith-admin-{client,server}` stay for native images and docker tags. There is no third
contract module: the listing DTOs live in `admin-client` — a single producer/consumer pair — and
`admin-server` depends on the library for the types.

Neither module carries an edge to `runtime-common`, the builder or the studio. The family observes the
platform and runs no engine, so its footprint is smaller than the studio's.

## admin-client — the listing both web-served runtimes serve

The client is opt-in per host: a conditional auto-configuration on `embabel-smith.admin-client.enabled`
with no `matchIfMissing`, servlet web applications only. A module that merely depends on the library
registers nothing; each host contributes its default at build time — the a2a flag pattern — which is
what keeps the native builds correct. The constraint that shapes the whole install: in `process-aot` a
`@ConditionalOnProperty` bean is decided **at build time** and no runtime property source can add it
back, so the push bean is unconditional inside the enabled configuration and the server URL is its
switch, not a second gate a native build could freeze out.

What an enabled host serves:

- `GET /api/admin/runs` — its in-flight and recent runs as `RunEntry` records: the run id, the goal it
  ran, its status (`RUNNING`, `COMPLETED`, `FAILED`, `TERMINATED`, `REFUSED`), its start time, and a
  refused run's reason.
- The listing is built from an `AgenticEventListener` ledger **plus a trace-store reader**: tier
  refusals and lifecycle blocks throw before `runAgentFrom` and never become processes, so an
  events-only ledger would silently miss them. The recent window seeds from the trace store at boot,
  so completed history survives a restart; seeded and refused entries carry the record's time, which
  has no start time of its own.
- When `server-url` and `runtime-id` are configured, the runtime registers itself with that server and
  POSTs a run-list snapshot to the server's `/api/admin/runs` every `push-interval` (5 s by default) —
  the same entry shape the listing serves, so an observer merging both sources sees one contract. With
  no URL configured the runtime is pull-only and initiates no outbound registration. The server refuses
  an id-less self-registration with a 400; the client warns once and skips scheduling rather than
  pushing what the server would refuse.

The push direction exists for connectivity asymmetry: the server cannot always reach the runtime
(NAT, firewall, a remote host), so the runtime can introduce itself. Both web-served runtimes enable
the client — `runtime-a2a` and `runtime-a2ui`; the `cli` and `tui` surfaces serve no HTTP and are
unreachable. The A2UI surface's `ServesNothingBeyondTheSurfaceIT` names the listing endpoint as part of
its asserted surface rather than a leak past it. The client's reachability metadata rides with its jar,
and the CI native probe asks the listing path of the compiled A2A image.

## admin-server — the read-only fleet view

A long-lived web application like the studio, declaring its own `spring-boot-starter-web`, binding port
**18091** by default (`SERVER_PORT` overrides). Its REST surface, in feature packages:

| Route | What it answers |
| --- | --- |
| `GET` / `POST` `/api/admin/runtimes` | the registry: manually added runtime URLs |
| `DELETE` `/api/admin/runtimes/{identity}` | removal — probe failures mark unreachable, they never delete |
| `POST` `/api/admin/runs` | inbound self-registration: a pushing runtime's registration and run-list snapshots |
| `GET` `/api/admin/runtimes/{identity}/runs` | one runtime's in-flight and recent runs, pulled and pushed merged |
| `GET` `/api/admin/runtimes/{identity}/runs/{runId}/flow` | one run's observed flow |

- **The registry** merges manual and self-registered entries by runtime identity, falling back to URL,
  and records how each was registered. It persists as `registry.json` under `~/.embabel-smith/admin/`
  at mode `0600` — the studio `storage.json` pattern (`EMBABEL_SMITH_ADMIN_DIR` overrides the
  directory). A registry of URLs needs no database.
- **Probing** takes each registered runtime through its standard served surface — the agent card
  (`/a2a/.well-known/agent.json`) and `/api/v1/platform-info` — and reports reachability together with
  what the runtime serves: goals, actions, models and tool groups. The cadence defaults to 30 s
  (`EMBABEL_SMITH_ADMIN_PROBE_INTERVAL`). An unreachable runtime is marked, not dropped, and keeps its
  last successful inventory.
- **Discovery** pulls each reachable runtime's listing from `admin-client`. Pulled data is authoritative
  while a runtime is reachable; pushed data shows with an as-of stamp otherwise — one entry shape from
  one contract.
- **Live observation** subscribes to the platform's existing buffered SSE stream,
  `/events/process/{id}`, for the run being viewed: subscriptions open per viewed run and close on
  completion or disconnect, and because the stream is buffered a late observer still sees the path up
  to the present. Failure signals are classified apart — a failed step, a trust-tier refusal (the tier
  named, never displayed as a failed step), a step whose declared tool group nothing registered, and a
  run error. A dead subscription self-evicts and is rebuilt lazily by the next observation; the
  listing's verdict is the convergence contract for a flow whose stream died.
- **Read-only is pinned, not promised.** `ReadOnlyRouteTableIT` asserts the served route table contains
  no kill, cancel or run-triggering operation. The runtime surface has `DELETE /api/v1/process/{id}`;
  this server never calls it.
- **The frontend** is Vue 3 + Quasar with the studio's canvas approach — Vue Flow over a dagre
  rankdir-LR layout — built by `frontend-maven-plugin` the way the studio's is.
- **The studio's architecture rule carries over**: no raw JDK `HttpClient` in production classes,
  pinned by `AdminServerArchitectureTest`.

## What the surface does not carry

- **No cost or model gauges** — the trace record carries no model and no cost; upstream per-process
  cost is an open issue.
- **No trace-read endpoint** beyond the listing.
- **No authentication** — the development posture the served surfaces already carry. An exposed port
  is therefore an unauthenticated request amplifier toward arbitrary registered URLs, so the guard is
  deployment-side: keep the port on localhost or a trusted network. `application.yml` carries the one
  line saying so.
- **No container image** — the matrix is three images; a fourth joins when an operator deployment asks
  for it ([`../evidence/backlog.md`](../evidence/backlog.md)).

The admin surface's open residuals — the missing image, the unauthenticated port, the frozen-view and
registry-pairing acceptances — are recorded row by row in
[`../evidence/backlog.md`](../evidence/backlog.md).

## Evidence

- `AdminSurfaceEndToEndIT` (in `runtime-a2a`'s tests) — the full chain against a real enabled runtime:
  register it, probe it, watch an in-flight run's flow advance with counters, and see a tier refusal
  read as a refusal. CI-safe: an in-process `HttpServer` stubs the model, no env vars read.
- `ReadOnlyRouteTableIT` — the served route table holds no state-changing operation;
  `AdminServerArchitectureTest` — the raw-`HttpClient` ban.
- `ServesNothingBeyondTheSurfaceIT` names `AdminRunsController#runs` — the listing is part of the
  A2UI surface's asserted endpoint set.
- `.github/workflows/binary.yml` — the native probe asks `GET /api/admin/runs` of the compiled A2A
  image; the proof that landed 2026-12-13 answered HTTP 200 with a JSON array seeded from the trace
  store.
- The upstream gap — no process enumeration in the platform API, observability export-only — verified
  against upstream `main` on 2026-12-13.
