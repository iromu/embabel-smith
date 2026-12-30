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

## admin-client — the listing the web-serving runtimes expose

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
- `GET /api/admin/runs/{runId}/steps` — the steps one recorded run carries in the trace store.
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
(NAT, firewall, a remote host), so the runtime can introduce itself. Six runtime surfaces carry the
client — cli and tui joined a2a and a2ui, and copilotkit and msteams joined them — and all four
web-serving ones turn it on: the a2a and a2ui launchers and the msteams and copilotkit
`application.yml` files set the flag from `EMBABEL_SMITH_ADMIN_CLIENT_ENABLED`, default `true`;
on the cli and tui, which pin `web-application-type: none`, the servlet-conditional client never
loads. The A2UI surface's
`ServesNothingBeyondTheSurfaceIT` names the listing endpoint as part of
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
| `GET` `/api/admin/runs` | the fleet's runs: every runtime's board merged into one listing over the board cache |
| `GET` `/api/admin/runtimes/{identity}/runs` | one runtime's in-flight and recent runs, pulled and pushed merged |
| `GET` `/api/admin/runtimes/{identity}/runs/{runId}/flow` | one run's observed flow |
| `GET` `/api/admin/runtimes/{identity}/transitions` | one runtime's reachability transitions: the up/down flips the probe recorded, oldest first |
| `GET` `/api/admin/signals` | the fleet's failure signals: failed and refused listed runs, newest first |
| `GET` `/api/admin/dashboard` | the fleet's agents: every runtime's served goals with their live run counts |
| `GET` `/api/admin/metrics` | the fleet's telemetry: sampled event flow, run buckets and the headline tiles |

The five connections between the three parties — the browser SPA, this server, and one runtime
surface:

```mermaid
flowchart LR
    B("browser\nthe admin SPA")
    S("admin-server :18091\nregistry, discovery, observation, metrics")
    R("a runtime surface\nadmin-client enabled, served endpoints")
    B -->|"GET /api/admin/*"| S
    S -->|"pull: GET /api/admin/runs"| R
    R -->|"push: register + POST /api/admin/runs"| S
    S -->|"SSE: GET /events/process/{runId}, per viewed run"| R
    S -->|"probe: GET /api/v1/platform-info + the agent card"| R

    classDef viewer fill:#153236,stroke:#58cfe0,color:#e8edf6
    classDef server fill:#3d1e2a,stroke:#ff7fb0,color:#e8edf6
    classDef surface fill:#19293d,stroke:#6aa9ff,color:#e8edf6
    class B viewer
    class S server
    class R surface
```

No connection crosses A2A for statistics: the probe's read of the agent card is the one A2A touch,
for skill names only, and every run, event and metric figure travels the listing, the push and the
SSE stream.

- **The registry** merges manual and self-registered entries by runtime identity, falling back to URL,
  and records how each was registered. It lives in memory only — the server writes nothing to disk —
  so a restart starts empty and the runtimes re-register by push or by hand.
- **Probing** takes each registered runtime through its standard served surface — the agent card
  (`/a2a/.well-known/agent.json`) and `/api/v1/platform-info` — and reports reachability together with
  what the runtime serves: goals, actions, models and tool groups. The cadence defaults to 30 s
  (`EMBABEL_SMITH_ADMIN_PROBE_INTERVAL`). An unreachable runtime is marked, not dropped, and keeps its
  last successful inventory. Every up/down flip the probe sees is appended to a per-runtime
  **reachability history** — the last twenty transitions, in memory — so a flapping runtime reads as
  flapping and not only as its current verdict.
- **Discovery** pulls each reachable runtime's listing from `admin-client`. Pulled data is authoritative
  while a runtime is reachable; pushed data shows with an as-of stamp otherwise — one entry shape from
  one contract. The pulls run behind a **board cache**: every registered runtime's board is refreshed on
  a five-second schedule and served to the reads, so a browser poll costs the runtimes nothing and an
  unreachable runtime's connect timeout stays off the request path — a board the cache has not seen yet
  (a runtime registered between refreshes) pulls directly until the next refresh covers it. The fleet's
  merged listing (`GET /api/admin/runs`) is assembled server-side from the same cache; the browser no
  longer fans out one board request per runtime.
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
- **The agent dashboard** groups each runtime's listing by the goal the runs ran and joins it with
  the goals the runtime's inventory serves, so an agent that has never run still reads as served;
  agents with runs in flight head the list. The flow view carries the gauge's reading — event
  arrivals in the last minute and the most recent one — so the surface can show when information
  is flowing, not only what has happened. The per-step timings the timeline draws ride with the
  same view: live steps carry the stream's own start and end offsets, and a seeded terminal run's
  steps stack their trace durations into cumulative offsets, since a trace record has no absolute
  start time.
- **The metrics sampler** keeps a ring of the last 720 samples — an hour at the 5 s cadence —
  by reading the gauges of every in-flight run across the fleet, and buckets the listed runs by
  the minute they started with their failures. The ring lives in memory only — a restart
  starts it empty. The tiles headline the fleet: events per minute,
  active runs, runtimes up over registered, and the failures of the last hour.
- **The frontend** is Vue 3 + Quasar built by `frontend-maven-plugin` the way the studio's is: a
  topbar carrying the fleet's live reading (runtimes up, active runs, events per minute), a tab bar
  switching the workspace between six views, and — when a run is picked — the run's detail as a
  drill-in under the runs tab, or a runtime's detail as a drill-in under the fleet tab, each with a
  back link home. **Overview** stacks the sampler's tiles and
  charts over the registered runtimes as status cards counting their runs in flight. **Agents** is
  one sortable table across the fleet — the status dot, the goal, the serving runtime, the run
  counts, the last run — filtered by goal and runtime; picking an agent presets the runs table with
  it. **Runs** merges every runtime's board into one fleet-wide table, filtered by goal, runtime and
  status; the export button downloads the filtered rows as CSV. **Signals** lists the fleet's failure signals — every listed run that failed or was
  refused across the registered runtimes, newest first — with the kind, the detail that names it,
  and the tier a refusal was blocked by; picking a row opens the run's detail. **Fleet** draws the
  topology over the registry: the runtime→goal network — an edge pouring
  into a goal with a run in flight is animated, an unreachable runtime keeps its node marked down,
  picking a goal picks the agent — over one card per runtime carrying how it got here, whether it
  answers and what it serves as chips; picking a card opens the runtime's drill-in — the head with
  its reach and address, the reachability transitions newest first, the served inventory, and its
  listed runs — from which picking a run opens the run's detail. **Metrics** draws the sampler's series on its own: the
  headline tiles, the sampled event flow as an area over the ring, and the run buckets as bars with
  the failures marked on top. The run detail switches between **Timeline**, which draws one run's
  steps as Gantt bars over an adaptive time axis — completed and failed steps solid with their
  durations, the running step growing to a now cursor — and **Canvas**, the run's observed flow:
  Vue Flow over a dagre rankdir-LR layout, the plan's steps as the studio's node cards over a dot
  grid that pans with the viewport, the edge into the running step animated, heading the path with a
  progress ring and an events-per-minute flow gauge that glows while the run's stream feeds it.
- **The demo flag** (`embabel-smith.admin.demo.enabled=true`, off by default) boots the server with a scripted demo
  agent beside the real fleet: a `@ConditionalOnProperty` component set that serves a five-step plan —
  load brief, research context, draft outline, render spec, publish — over its own `/demo` surface,
  registers itself with the real registration path as its own runtime, and loops the plan forever
  with three seeded terminal runs of history, one of them failed. No LLM is touched; the flow exists
  so the visualizations have data to show without a fleet.
- **The studio's architecture rule carries over**: no raw JDK `HttpClient` in production classes,
  pinned by `AdminServerArchitectureTest`.

## What the surface does not carry

- **No cost or model gauges** — the trace record carries no model and no cost; upstream per-process
  cost is an open issue.
- **No trace store of its own** — a viewed run's steps are fetched from the runtime's served
  `/api/admin/runs/{runId}/steps`, so the trace stays with the runtime that wrote it.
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
