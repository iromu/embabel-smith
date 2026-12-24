# admin-server

The operator's read-only window into a fleet of Embabel Smith runtimes. A long-lived web
application like the studio: it declares `spring-boot-starter-web` to put itself on a servlet
host, plus `spring-boot-restclient` because Boot 4 moved the `RestClient` auto-configuration out
of the starter — without it the probes and the listing pull have no `RestClient.Builder` bean. It
depends on `admin-client` for the run-entry types and the push contract it accepts, and carries no
engine, builder or studio edge: it observes the platform and runs nothing itself.

```bash
mvn -pl modules/admin/admin-server spring-boot:run
```

The same build produces an executable jar beside the plain one (classifier `exec`). The server
binds port **18091** by default (`SERVER_PORT` overrides — 8080 is held locally, 18090 the A2A
surface, 18029 the A2UI surface). Its default profile is `local`, like the studio's and the
runtimes', so a plain dev run picks up the gitignored `application-local.yaml`; a packaged run
sets its own profile, so that file never applies there.

## REST surface

| Route | What it answers |
| --- | --- |
| `GET` / `POST` `/api/admin/runtimes` | the registry — list it, or add a runtime by URL (a blank URL is a 400) |
| `DELETE` `/api/admin/runtimes/{identity}` | removal — probe failures mark unreachable, they never delete |
| `POST` `/api/admin/runs` | inbound self-registration: a pushing runtime's registration and run-list snapshots; an id-less push is refused with a 400 |
| `GET` `/api/admin/runtimes/{identity}/runs` | one runtime's in-flight and recent runs, pulled and pushed merged; an unknown identity is a 404 |
| `GET` `/api/admin/runtimes/{identity}/runs/{runId}/flow` | one run's observed flow — opening it follows the run over the runtime's buffered event stream |
| `GET` `/api/admin/dashboard` | the fleet's agents: every runtime's served goals with their live run counts |
| `GET` `/api/admin/metrics` | the fleet's telemetry: sampled event flow, run buckets and the headline tiles |

## How it observes

No connection crosses A2A for statistics: the probe's read of the agent card is the one A2A
touch, for skill names only, and every run, event and metric figure travels the listing, the push
and the SSE stream.

- **The registry** merges manual and self-registered entries by runtime identity, falling back to
  URL, and records how each was registered. It lives in memory only — the server writes nothing
  to disk — so a restart starts empty and the runtimes re-register by push or by hand.
- **Probing** takes each registered runtime through its standard served surface — the agent card
  and `/api/v1/platform-info` — and reports reachability together with what the runtime serves:
  goals, actions, models and tool groups. An unreachable runtime is marked, not dropped, and keeps
  its last successful inventory.
- **Discovery** pulls each reachable runtime's `admin-client` listing. Pulled data is authoritative
  while a runtime is reachable; pushed data shows with an as-of stamp otherwise — one entry shape
  from one contract.
- **Live observation** subscribes to the platform's buffered SSE stream, `/events/process/{id}`,
  for the run being viewed: subscriptions open per viewed run and close on completion or
  disconnect, and a late observer still sees the path up to the present. Failure signals are
  classified apart — a failed step, a trust-tier refusal, a step whose declared tool group nothing
  registered, a run error.
- **The metrics sampler** keeps a ring of the last 720 samples — one hour at the 5 s cadence —
  by reading the gauges of every in-flight run across the fleet, and buckets the listed runs by
  the minute they started with their failures. Dashboard and sampler pull every runtime's board
  **concurrently**, so one dead runtime's connect timeout no longer stalls the whole view.
- **The agent dashboard** groups each runtime's listing by the goal the runs ran and joins it with
  the goals the runtime's inventory serves, so an agent that has never run still reads as served;
  agents with runs in flight head the list.

## Configuration

| Variable | Property | Default | Purpose |
| --- | --- | --- | --- |
| `SERVER_PORT` | `server.port` | `18091` | the served port |
| `EMBABEL_SMITH_ADMIN_PROBE_INTERVAL` | `embabel-smith.admin.probe-interval` | `30s` | the fleet probe's cadence |
| `EMBABEL_SMITH_ADMIN_DEMO_ENABLED` | `embabel-smith.admin.demo.enabled` | `false` | the scripted demo runtime beside the fleet |

## The demo mode

`--embabel-smith.admin.demo.enabled=true` (or `EMBABEL_SMITH_ADMIN_DEMO_ENABLED=true`) boots the
server with a scripted demo agent beside the real fleet: a five-step plan — load brief, research
context, draft outline, render spec, publish — served over its own `/demo` surface, registered
through the real registration path as its own runtime, and looped forever with three seeded
terminal runs of history, one of them failed. No LLM is touched; the flow exists so the
visualizations have data to show without a fleet. The flag is off by default.

## Frontend

The SPA lives in `frontend/` (Vue 3 + Quasar + Vite + TypeScript) and is built by
`frontend-maven-plugin` the way the studio's is: `npm run build` binds to `generate-resources` and
emits into `src/main/resources/static`, so a Maven build produces the served UI and `package-lock.json`
is the source of truth — no update step runs on every build. A topbar carries the fleet's live
reading (runtimes up, active runs, events per minute) over a tab bar switching seven views:
**Overview** stacks the sampler's tiles and charts over the registered runtimes as status cards;
**Agents** is one sortable fleet-wide table; **Runs** merges every runtime's board into one
fleet-wide table; **Signals** lists the fleet's failure signals newest first, each drilling into
its run; **Fleet** draws the runtime→goal topology over one card per runtime; **Metrics** draws
the sampler's history charts alone; **Control Room** is the SCADA panel — a Kiali-style
runtime→goal topology map, a derived alarm queue (served failures, loop suspicions, flapping)
and a per-goal step-plan canvas. Picking a run drills in under the runs tab with a back
link home: **Timeline** draws one run's steps as Gantt bars over an adaptive time axis, and
**Canvas** is the run's observed flow — Vue Flow over a dagre rankdir-LR layout.

```bash
cd modules/admin/admin-server/frontend
npm install
npm run typecheck   # vue-tsc --noEmit
npm test            # vitest
npm run dev         # vite dev server on 5174, proxying /api to the app
```

The dev server proxies `/api` to `http://localhost:$SERVER_PORT` (default 18091), so the SPA needs
no CORS handling.

## Read-only is pinned, not promised

`ReadOnlyRouteTableIT` asserts the served route table holds no kill, cancel or run-triggering
operation — the runtime surface has `DELETE /api/v1/process/{id}`; this server never calls it.
`AdminServerArchitectureTest` pins the raw-`HttpClient` ban on the server's own outbound calls.

## What the server deliberately is not

It carries **no authentication** — the development posture the served surfaces already carry. An
exposed port is an unauthenticated request amplifier toward arbitrary registered URLs, so the
guard is deployment-side: keep the port on localhost or a trusted network. It ships **no container
image** — the matrix is three images; a fourth joins when an operator deployment asks for it. It
carries **no cost or model gauges** — the trace record carries neither — and no trace-read beyond
the listings the runtimes serve.

The full page is [`docs/architecture/admin.md`](../../../docs/architecture/admin.md); the feature
page is [`.wiki/features/admin-surface.md`](../../../.wiki/features/admin-surface.md); the open
residuals are rowed up in
[`docs/evidence/backlog.md`](../../../docs/evidence/backlog.md).
