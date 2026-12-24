# Physical agent display: the control room that shows agents as equipment

*Explored 2026-12-22 on `poc/iteration-11`. Inquiry only — no code changed, no scope chosen.
Every fleet claim anchors to a named record, component or test; external pattern claims carry
their sources. This page follows [`05-scada-panel-exploration.md`](05-scada-panel-exploration.md):
that page mapped the six-layer control-room model onto the fleet and left three scopes open; this
page answers the one question Scope A left on the table — what would it mean for the panel to show
the agents **physically**?*

---

## The question

The control room POC 30 serves
([`poc-30-scada-control-room`](../../poc/poc-30-scada-control-room/README.md)) is data-rich but
agent-poor: metric tiles, an alarm queue, a reachability strip — and no agent structure at all. An
operator watching it reads the fleet's temperature, never its machines. The ruling on the table: a
SCADA panel must show the agents *physically*, the way a control room shows plant equipment — not
as tables and tiles. This page researches what "physical" means in SCADA, what the served fleet
data can carry, and where the equipment metaphor breaks.

## What "physical" means in SCADA

The word is literal. A *mimic* descends from the physical mimic panel — a wall-mounted board painted
with a plant schematic, dotted with lamps and meters mirroring real equipment state; operators
"glanced at the panel" to see which pumps ran. Screens inherit the schematic and overlay live tag
values on it ([Merobix](https://www.merobix.com/blog/what-is-a-mimic-diagram)). The practices that
make a display read as physical rather than as a dashboard:

- **Spatial layout mirrors real topology.** Equipment is drawn in roughly its real spatial
  relationship; flow reads in one direction; each screen answers *one* operating question rather
  than reproducing the whole facility ([Merobix](https://www.merobix.com/blog/what-is-a-mimic-diagram);
  [Rapid SCADA](https://rapidscada.net/docs/en/latest/configuration/mimic-diagrams)).
- **Symbology is functional, not photorealistic.** A consistent symbol library — a pump looks
  identical everywhere — and ISA-101 practice strips decorative 3D: "the graphic communicates
  function, not appearance" ([processcontrolguide](https://processcontrolguide.com/isa-101-hmi-design/)).
- **Tag binding.** Every device carries live values bound to real-time tags, with units, and alarm
  state is visible *at the value itself* ([Merobix](https://www.merobix.com/blog/what-is-a-mimic-diagram);
  [Hallam-ICS](https://www.hallam-ics.com/blog/before-you-build-the-hmi-why-tag-planning-makes-or-breaks-a-scada-project)).
- **Color discipline (ISA-101).** Calm gray during normal operation; each color means one thing —
  gray normal, amber deviation, red alarm, magenta manual/bypass; green is discouraged for "normal"
  because it desensitizes operators. Normal values muted; out-of-normal values bold and colored
  ([processcontrolguide](https://processcontrolguide.com/isa-101-hmi-design/);
  [ISA-101](https://www.isa.org/standards/isa-101-series-of-standards)).
- **A four-level display hierarchy.** L1 plant overview ("is anything abnormal anywhere?",
  assessable in ~5 s), L2 unit/area, L3 equipment detail, L4 diagnostics — with consistent
  click-through navigation ([processcontrolguide](https://processcontrolguide.com/isa-101-hmi-design/)).
- **Animation semantics.** Motion must convey a state change or an actionable condition; a spinning
  pump impeller "doesn't communicate anything useful and distracts from real alarms"
  ([processcontrolguide](https://processcontrolguide.com/isa-101-hmi-design/)).
- **Annunciation (ISA-18.2).** Which alarms exist, their priorities, rationalization and flood
  thresholds; in-context alarm indicators on the mimic plus summary banners with acknowledge —
  alarms in lists alone don't give situational awareness
  ([ISA-18.2](https://www.isa.org/standard/isa-18-2);
  [Siemens white paper](https://assets.new.siemens.com/siemens/assets/api/uuid:234f1026-298f-49dc-8961-0c5223c38588/Siemens-White-Paper-Alarm-Management.pdf)).

High-performance HMI redesigns document 30–50% faster operator response; the goal is "see what you
need without searching" ([processcontrolguide](https://processcontrolguide.com/isa-101-hmi-design/)).

## The map is rare in software

Of the tools that watch software fleets, exactly one renders a mature *map*: the
[Kiali/Istio topology graph](https://kiali.io/docs/features/topology/) — nodes are services (shape
= kind), edges are traffic, node color is health, animated shapes travel the edges (density ∝
request rate, speed ∝ latency), namespaces group nodes spatially, and a single click opens a side
panel while a double click drills into a per-node graph. It reads as a machine room because
*structure (edges), health (color) and activity (motion)* are all encoded in the picture.

Everything else stays tabular or temporal, and serves as a counterexample: the Kubernetes Dashboard
is deliberately a resource list (now deprecated for Headlamp); Backstage's catalog graph is a
static, curated relationship map; Jaeger is a trace waterfall; and the agent-observability tools —
LangSmith (run trees and trajectories), Langfuse (span trees), AgentOps (session waterfalls),
Helicone (session trees) — have no plant-floor topology at all
([LangSmith](https://docs.langchain.com/langsmith/observability-concepts),
[Langfuse](https://langfuse.com/docs/tracing),
[AgentOps](https://docs.agentops.ai/v2/introduction),
[Helicone](https://docs.helicone.ai/getting-started/platform-overview)).

A physical agent view would therefore be a first in this space; the nearest mature pattern to
borrow from is Kiali's traffic graph, not the agent tools' trees.

## The physical unit

"Agents — subagents, however you call them" names a real ambiguity. The served data carries three
candidate units, and the metaphor must pick one to be the equipment:

| Candidate | Served shape | Reads as |
| --- | --- | --- |
| Runtime | `RuntimeEntry` — identity, url, reachable, registeredVia, inventory | the machine / cabinet |
| Goal | `AgentView` — a goal×runtime pair with running/completed/failed/lastRun | the machine's production line |
| Run | `RunEntry` / `FleetRun` — one execution of a goal | the batch moving through |

`AgentView` is the only first-class "agent" the admin surface serves
([`types.ts`](../../modules/admin/admin-server/frontend/src/api/types.ts)), so the goal×runtime
pair is the natural equipment unit. The mapping, with where each metaphor breaks:

| Fleet concept | SCADA mirror | Served data | Where it breaks |
| --- | --- | --- | --- |
| Runtime | Control cabinet / powered machine | identity, url, reachable, inventory | No idle-machine convention — up-but-idle reads as stopped |
| Goal (`AgentView`) | Production line / output port | running/completed/failed, lastRun | A declared intent, not flowing material; throughput = completions |
| Action | I/O channel | `inventory.actions[]` | Callable by any host — fan-in breaks point-to-point wiring |
| Run | Batch on a conveyor | `RunFlowView.steps` | The path is planner-dynamic, not a fixed pipe route |
| Reachability transition | Power/state lamp | `ReachabilityTransition[]` | Flapping flickers the lamp — needs ISA-18.2 chatter suppression, not blinking |
| Failure signal / derived suspicion | Annunciation (in-context + banner) | `FleetSignal[]` + POC 30's derived alarms | Derived loop/dwell/flap are *inferences*, not measured tags |
| Metric tiles | Panel meters | metrics tiles | Tiles float free; on a mimic they must attach to a device |

## What the served data carries

The admin surface already serves nearly everything a physical view needs
([`types.ts`](../../modules/admin/admin-server/frontend/src/api/types.ts),
[`../architecture/admin.md`](../architecture/admin.md)):

| SCADA element | Served asset | Anchor |
| --- | --- | --- |
| Machine + nameplate | `RuntimeEntry.inventory` — name, goals, actions, models, toolGroups, skills | `RuntimeProbeService`'s platform-info probe |
| State lamp | `reachable`, `probedAt`, `ReachabilityTransition[]` | the probe + reachability histories |
| Production-line counters | `AgentView` — running/completed/failed, lastRunAt | the dashboard's agent axis |
| Process flow | `RunFlowView.steps` — name, state, startMillis, endMillis | the per-run flow endpoint |
| Annunciation | `FleetSignal[]` + POC 30's derived LOOP/FLAP suspicions | the signals endpoint + `ControlRoomFeed` |
| Historian (partial) | the hour metrics ring (NDJSON); traces stay per-runtime | page 05, gap 6 |

Two facts make the view buildable rather than aspirational. First, the per-run flow is fetchable
for *any* running run, not only a viewed one — POC 30's live leg proved it: the `LOOP_DWELL` it
raised on `runtime-a2ui:18028` came from fetching that run's flow over HTTP. A plant-floor view can
therefore animate every active run, the way Kiali animates every edge. Second, the tree already
carries a spatial precedent:
[`AgentTopology.vue`](../../modules/admin/admin-server/frontend/src/components/AgentTopology.vue)
draws the fleet as runtimes-over-goals with animated edges for runs in flight. But that is a
*relationship* map — a bipartite graph of pairs — not equipment. A physical view is a different
animal: machines with their modules in them, not a graph of connections.

Three gaps the served data forces the design to name rather than smooth over:

1. **No spec grouping.** `goals[]` and `actions[]` are flat per runtime; no runtime→spec→goal
   hierarchy is served. "Modules inserted into a cabinet" can only be drawn at the goal level, not
   per agent-spec — the nameplate can list what a machine makes, not which spec each module
   belongs to.
2. **The trust tier is not served per runtime.** It surfaces only in `TIER_REFUSAL` signal detail;
   the interlock state (the granted tier) has no producer, so a machine cannot show its interlock
   position.
3. **No fleet historian.** Only the hour metrics ring is fleet-side; traces stay with the runtime
   that wrote them (page 05, gap 6). The L4 diagnostic layer is per-runtime, not per-fleet.

## The display hierarchy

ISA-101's L1→L4 maps cleanly onto drill-ins the admin surface already has:

- **L1 — fleet overview.** The whole room in one schematic, a 5-second abnormality read. POC 30's
  tiles and alarm banner are an L1 today — but an agent-less one.
- **L2 — runtime mimic.** One machine per runtime: goal modules in slots, runs animating through,
  the state lamp, in-context alarm dots. *This is the new view the ruling demands.*
- **L3 — run/step detail.** The existing run drill-in (timeline/canvas) — `RunDetailView`.
- **L4 — diagnostic.** The per-runtime trace store, fetched on demand.

Navigation must be consistent: click a machine on L1 → its L2 mimic; click a run → L3. That is the
same click-through the tabbed workspace already carries (fleet → runtime → run), so the hierarchy
costs no new navigation model.

## Design principles for the panel

Five, distilled from the catalog and applied to this fleet:

1. **Draw the fleet's topology as space; never as rows.** Placement and edges carry identity, the
   way a mimic carries piping.
2. **Everything normal is gray; saturated color exists only for abnormal states.** Color discipline
   is what makes an alarm pop — the single strongest ISA-101 signal.
3. **Bind every piece of live data to its device on the picture.** Values, lamps and in-context
   alarm indicators sit *at* the equipment, not in a separate queue.
4. **Animate only change an operator would act on.** A run's step advancing is actionable; a
   spinning decoration is not.
5. **Show measured state and inferred suspicion in distinct visual registers.** A rack lamp is a
   fact; a flapping suspicion is advisory. POC 30's derived alarms must never read identically to
   the served `FAILURE` signals, or operators will lose trust in the panel.

## Where this lands

A physical view is a **display concern inside page 05's Scope A** (observation-only), not a new
control scope: it adds no state-changing route, touches no read-only pin, and needs no ruling. It
is pure frontend assembly of served endpoints plus the detection POC 30 already proves read-only.

It has two possible hosts. Extending POC 30's static panel keeps the evidence outside the product —
consistent with the POC series' frozen-evidence posture. Hosting it in the admin surface's Fleet
tab makes it a product feature — and the Fleet tab already carries `AgentTopology`, the closest
existing surface. The three gaps (spec grouping, tier, historian) are display limits, not blockers:
the view can ship at goal-level modules and nameplate-only interlocks, with the gaps named on the
panel itself.

## Status

Exploration only. No host was chosen on 2026-12-22, and no code changed. The physical view remains
open pending an operator ruling on host (POC panel vs. admin Fleet tab) and on whether the three
named gaps stay as panel annotations or become served data.

## Evidence

- [`types.ts`](../../modules/admin/admin-server/frontend/src/api/types.ts) — the served shapes:
  `RuntimeEntry`, `RuntimeInventory`, `AgentView`, `RunFlowView`, `ReachabilityTransition`,
  `FleetSignal`.
- `RuntimeProbeService` — the platform-info probe that fills the inventory (goals, actions, models,
  tool-groups; skill names from the agent card).
- [`AgentTopology.vue`](../../modules/admin/admin-server/frontend/src/components/AgentTopology.vue)
  — the existing spatial precedent: runtimes-over-goals with animated edges, a relationship map.
- [`ControlRoomFeed`](../../poc/poc-30-scada-control-room/src/main/java/org/iromu/embabel/smith/scada/ControlRoomFeed.java)
  and its live leg — per-run flow fetchable for any running run; derived LOOP/FLAP suspicions.
- [`05-scada-panel-exploration.md`](05-scada-panel-exploration.md) — the six-layer model, the
  read-only pin, and the three open scopes this page sits inside.
