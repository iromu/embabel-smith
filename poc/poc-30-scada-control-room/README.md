# POC 30 — Can an observation-only control room assemble from what admin-server already serves?

The SCADA exploration (`docs/research/05-scada-panel-exploration.md`) mapped the control-room
model onto the fleet and left three scopes open. Scope A — an observation-only control room —
claims the served surface is enough: fleet-health tiles, an alarm queue, the reachability
strip and recent failures, with the only optional new work being a read-only loop/dwell
detector. This module tests that claim with the aggregation held *outside* the product: a
standalone Spring Boot app that reads a running admin-server over HTTP alone.

**Verdict up front: proven — offline against the served contract, and live against a real
fleet.** Fourteen unit tests and three integration tests pin the assembly, the four derived
alarms, the dashboard agent graph and the goal drill-down against fixtures field-faithful to
admin-server's records; the live leg (2026-12-22) ran the panel against the real
admin-server on port 18091 with a ten-runtime fleet — the snapshot came back undegraded
with 51 alarms (the served failure signals plus a derived `LOOP_DWELL` on a genuinely
long-running run), URL-form identities flowing through the encoder, and the topology
rendering all 72 served runtime-goal pairs. No new admin-server route, no product change,
no pin touched.

## Hypothesis

What admin-server already serves — the registry, the metric tiles, the failure signals, the
merged fleet listing, each running run's flow and each runtime's reachability transitions —
is sufficient to assemble a SCADA-style control room: one panel carrying tiles, an alarm
queue that mixes the served failures with suspicions derived from served data, a
reachability strip and a Kiali-style topology of the runtime-goal graph, reporting its own
degradation when a feed dies. The assembly needs no product module, no new server route and
no state-changing operation.

## How it works

One Spring Boot app, two parts. The static panel (`static/index.html` + `app.js`) is a dark
control-room page that polls one endpoint every two seconds and renders through `textContent`
only. The endpoint, `GET /api/control-room`, is assembled by `ControlRoomFeed`, which reads
six served endpoint families over plain HTTP (2s connect, 5s request timeouts):

| Served source | Feeds |
|---|---|
| `/api/admin/metrics` | the tiles |
| `/api/admin/runtimes` | the reachability strip and each runtime's inventory |
| `/api/admin/dashboard` | the topology's runtime-goal agent graph |
| `/api/admin/signals` | the served `FAILURE` alarms |
| `/api/admin/runs` | the running runs to suspect |
| `.../runtimes/{identity}/runs/{runId}/flow` | the loop suspicions |
| `.../runtimes/{identity}/transitions` | the flapping suspicion |

Four suspicions are derived, because the served surface carries the data but not the
judgement: `LOOP_STEPS` (a running run past 12 steps), `LOOP_REPEAT` (one step name served
three or more times), `LOOP_DWELL` (a run alive past ten minutes) and `FLAPPING` (a runtime
flipping its reachability four or more times in ten minutes). Alarms sort by severity —
`FAILURE`, then `LOOP`, then `FLAP`. Every stage degrades on its own and the snapshot carries
`degraded` plus the reason, so a dead feed reads as a dead feed and never as an empty room.

The topology is the panel's Kiali-style reading of the dashboard's agent graph: circular
nodes with health rings — server glyphs for runtimes (green up, red down), target glyphs for
goals (green with a run in flight, amber where runs have failed) — each carrying a count
badge, joined by bezier edges whose width grows with traffic volume. Edges pour into a goal
with a run in flight as a particle travelling the path; selecting a node lights its
neighbourhood, shows rate labels on its edges and opens a detail sidebar with the node's
counters and clickable connections that drill further; hovering lights the neighbourhood
transiently. The drill-down lives on the map itself: every edge carries a wide invisible hit
area, so clicking an edge — the runtime×goal pair, the agent — opens its detail: the
executing runtime's platform name, actions, tool groups, skills and model list from the
registry's served inventory, plus the last run's id, status and step plan from the flow
endpoint, with the drilled edge marked blue on the canvas. Clicking a goal replaces the map
with the studio-canvas reading of that goal: one row per serving runtime — health ring,
platform name, counters — and each row's last run drawn as a chain of step boxes joined by
arrows, coloured by state (completed green, running amber, failed red) with the step's
duration beneath its name; a runtime that never ran reads *no run recorded*. The new
`GET /api/control-room/goal?goal=` endpoint assembles the rows from the dashboard, the
registry's inventory and each provider's last flow. Escape or *← topology* returns to the
map. Selecting a node scrolls its neighbourhood into view inside the stage. Zoom controls
scale the canvas; Escape or *clear* returns to the full picture.
The graph rebuilds only when the served data changes, so the two-second poll never restarts
a particle or drops a selection mid-click.

The POC holds the enforcer's ban on product dependencies: it depends on nothing from the
reactor, runs no agent, and issues GET requests only — the read-only pin is structural, not
promised.

### What the tests pin

- `ControlRoomFeedTest` — fourteen tests in three groups: the canned fleet passes through
  (tiles, strip, served failure alarm, severity order, a healthy five-step run raises
  nothing, the dashboard's agents arrive as runtime-goal pairs, an agent detail carries the
  inventory and last plan, a goal detail carries every provider's plan and an unknown goal
  carries none); each suspicion fires at its boundary and not before it (repeated step name,
  ten-minute dwell, old flips raise nothing); and degradation behaves (an unreachable admin
  degrades the whole snapshot or an agent detail instead of failing it, a missing
  per-runtime endpoint degrades only that runtime's stage).
- `ServedFixtures` — the canned shapes are field-faithful to admin-server's records, so the
  tests pin the contract the feed parses rather than a shape of its own choosing. The stub
  answers a null body with a 404 because `HttpServer` matches contexts by longest prefix — a
  removed route would otherwise be answered by its parent path's context.
- `ControlRoomControllerIT` — the endpoints assemble from a stub server: the snapshot is
  undegraded with tiles parsed, three alarms, two runtimes and three agents; the agent
  endpoint drills one pair into inventory and plan; the goal endpoint carries every
  provider's last plan, null where the runtime never ran.
- The live leg — the panel ran against the real admin-server (2026-12-22): `degraded=false`,
  ten runtimes in the strip, 51 alarms including a derived `LOOP_DWELL` on a real run,
  URL-form identities (`runtime-a2ui:18029`) resolved through the encoder, and the topology
  rendering all 72 served runtime-goal pairs with the focus filter verified headlessly.

## How to run

```bash
# The offline suite — 14 unit tests + 3 ITs, no admin-server needed
./mvnw -Ppoc -pl poc/poc-30-scada-control-room verify

# The panel itself (port 17030 by default) against a running admin-server
./mvnw -Ppoc -pl poc/poc-30-scada-control-room spring-boot:run

# Read a different admin-server
EMBABEL_SMITH_SCADA_ADMIN_URL=http://host:port SERVER_PORT=17031 \
  ./mvnw -Ppoc -pl poc/poc-30-scada-control-room spring-boot:run
```
