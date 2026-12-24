# SCADA panel: the control-room model against the fleet
*Explored 2026-12-21 on `poc/iteration-11`. Inquiry only — no scope was chosen; the three scopes
below stay open pending an operator ruling. Every asset claim anchors to a page in
[`../architecture/`](../index.md) or to a named test; where the model demands something the tree
does not carry, the gap is named rather than smoothed over.*

---

## The model

SCADA — supervisory control and data acquisition — is the industrial pattern for watching and
operating a fleet of field devices from one control room: hardwired interlocks at the edge, live
tags in the middle, screens and alarms on top, a time-series historian underneath. Applied to an
agent fleet, the six layers map like this:

| SCADA layer | Industrial form | Agent-fleet form |
| --- | --- | --- |
| Field devices | Sensors, valves, motors | LLM calls, RAG retrievers, MCP servers, external tools |
| Local control (PLC) | Hardwired safety interlocks | Deterministic wrappers around non-deterministic models: budgets, rate limits, tool permissions, PII redaction |
| RTU and tags | Live process values | Per-run state, latency, token spend, eval scores, loop counts |
| Communications | Modbus, DNP3, OPC UA, MQTT | Event streams, webhooks, served listings, OTel |
| Supervisory HMI | Operator screens, alarms, overrides | Live dashboards, anomaly alarms, approval queues, kill switches |
| Historian | Time-series archive | Append-only trace archive for replay and audit |

The question this page answers: how much of the model does the admin surface already carry, what
would a SCADA panel add, and what does each addition cost in rulings?

## What the fleet already carries

| Layer | Existing asset | Anchor |
| --- | --- | --- |
| PLC | Trust tiers gate tool-group roles per pack, once before execution; tool-group switches (file, shell, writes) degrade without failing; lifecycle `retired` packs are excluded at ingest and their goals refused by name | [`../architecture/trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md) |
| PLC | Skill-script engine caps: statement limit, watchdog timeout, output cap, fetch allow-list | [`../concepts/skill-scripts.md`](../concepts/skill-scripts.md), `GraalJsSkillScriptExecutionEngine` |
| PLC | Builder security scanner: PII scan, secrets detection, tier recommendation — pre-publication, never on live traffic | [`../decisions/0006-security-evaluation-before-publication.md`](../decisions/0006-security-evaluation-before-publication.md) |
| RTU/tags | Metrics sampler: events/min, run buckets, headline tiles; a 720-sample hour ring persisted as NDJSON and seeded at boot | [`../architecture/admin.md`](../architecture/admin.md) |
| RTU/tags | Reachability probe every 30 s; the last twenty up/down flips per runtime, in memory | [`../architecture/admin.md`](../architecture/admin.md) |
| RTU/tags | Board cache refreshing every 5 s; one merged fleet listing; SSE live flow with per-step timings for the viewed run | [`../architecture/admin.md`](../architecture/admin.md) |
| Alarms | Failure signals classified apart — failed step, trust-tier refusal with the tier named, unregistered tool group, run error — listed newest first | [`../architecture/admin.md`](../architecture/admin.md) |
| HMI | The tabbed workspace: six views plus run and runtime drill-ins, deep-linked by hash | [`../architecture/admin.md`](../architecture/admin.md) |
| Historian | The per-runtime trace store — pluggable, steps with timings and errors — fetched on demand; the metrics ring is the only fleet-side archive | [`../architecture/admin.md`](../architecture/admin.md) |
| Communications | Bespoke REST pull plus runtime push through `admin-client`, the SSE stream, and one agent-card read for skill names | [`../architecture/admin.md`](../architecture/admin.md) |

The observation half of the model is substantially built. The control half is where the tree stops.

## The gaps the model exposes

1. **No cost, model or token gauges.** A trace record carries no model and no cost; upstream
   per-process cost is an open issue. The paste's "token spend" tag has no producer. This gap is
   already recorded in [`../architecture/admin.md`](../architecture/admin.md) §What the surface
   does not carry, and no panel scope can close it.
2. **No loop or dwell detection.** Signals classify failures, but nothing counts a run's steps or
   tool-call repetition, so the "infinite tool-calling loop" alarm has no detector. It could be
   computed server-side from the board entries and the SSE step stream — no upstream dependency —
   and it stays read-only.
3. **Alarms have no acknowledgment lifecycle.** The Signals tab is a flat newest-first list; SCADA
   alarms acknowledge, escalate and clear. An acknowledge state is new admin-server state — which
   is itself a write, so even alarm ack collides with the read-only pin (below).
4. **No kill switch or pause on admin.** The runtime surface serves `DELETE /api/v1/process/{id}`;
   admin-server never calls it, and A2A `tasks/cancel` is a no-op on a synchronous run — by the
   time the cancel is recorded the run has already finished (`A2uiA2ARequestHandler`). The control
   primitive exists upstream; the surface refuses to reach for it.
5. **No HITL approval queue on the surface.** The format ruling has landed (D4, 2026-12-23): the
   spec format now carries a step kind that names an approval gate — `form` — and the runtime wires
   the park/resume seam, a parked run checkpointing and resuming across a restart (`FormStepIT`).
   What remains is the model's supervisory half: the admin surface has no approval queue that puts
   a parked run in front of an operator, and building one is a state-changing route against the
   read-only pin (below). The gate is a `form` step, not a flag on an action step —
   `requires-approval: true` on an action step is still refused as "doing nothing"
   (`AgentSpecStepKeyTest`). The builder's `ApprovalQueue` signs off improve-loop publishes, not
   runtime actions.
6. **No fleet historian and no operator audit.** Traces stay with the runtime that wrote them; the
   admin deliberately carries no trace store of its own. There is no audit trail of operator
   actions because there are no operator actions — a chicken-and-egg with any control scope: the
   first write route is also the first thing that needs auditing.

## The two rulings that gate any panel

**The read-only pin.** `ReadOnlyRouteTableIT` asserts the served route table holds no kill, cancel
or run-triggering operation — "read-only is pinned, not promised"
([`../architecture/admin.md`](../architecture/admin.md)). Every control scope in this page — kill
switch, pause, alarm ack, approval — is a state-changing route, and the server carries no
authentication: its guard is deployment-side (localhost or a trusted network), because an exposed
port is, in the surface's own words, an unauthenticated request amplifier toward arbitrary
registered URLs. Un-latching the pin is a ruling with a security trade attached, not a refactor.

**The format decision for approval gates — landed (D4, 2026-12-23).** HITL setpoints needed the
spec format to grow an approval step kind before any runtime, admin or UI work meant anything. The
operator ruled: adopt a `form` step kind — a registered subtype with a declared output type, an
Action onto the upstream hitl layer, park/resume via the platform checkpoint policy, a
`_typeName`-tagged carrier bridging the `Class<T>` wall, and a custom `BlackboardEntrySerializer`
for the serialization seam. The runtime seam is carried: a parked run checkpoints and resumes
across a restart (`FormStepIT`), and the format carries the step kind
([`../reference/spec-format.md`](../reference/spec-format.md) §`steps/<name>.yml` — `FormStepSpec`).
This is the remote-actions pattern: a POC proved the wiring works, and the format decision made it
a product feature ([`../architecture/trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md)
§Remote action bridges). The admin approval queue — the part of scope C that touches the pin — is
out of this ruling's scope.

## What no scope can carry

- **Cost and token gauges** — blocked upstream, recorded in admin.md, not closable from this side.
- **OTel as the communications layer** — the paste's "Modbus → OTel" row contradicts a settled
  posture: no OTel, Prometheus or Micrometer exists anywhere in the modules, every figure travels
  the listing, the push and the SSE stream, and upstream observability was verified export-only
  against its `main` on 2026-12-13. Adopting OTel reopens that decision; it is not a panel feature.

## Three scopes, left open

- **A — observation-only control room.** One "Control" tab aggregating the alarm queue, fleet-health
  tiles, the reachability strip and recent failures into a single screen, deep-linking into the
  existing drill-ins. Pure frontend assembly of served endpoints; the only optional new backend work
  is the loop/dwell detector, and it stays read-only. Demo-able against the demo profile with no
  fleet. No pin change, no auth question.
- **B — control room plus kill switch.** A, plus an admin-proxy cancel route
  (`POST /api/admin/runtimes/{identity}/runs/{runId}/cancel` reaching the runtime's existing
  `DELETE /api/v1/process/{id}`), the route-table pin redefined, an audit record of control
  actions — who killed what, when — and an auth-posture review before any of it lands. The
  security trade is explicit: state-changing routes on an unauthenticated server.
- **C — full HITL setpoints.** The spec-format approval-gate extension and the runtime park/resume
  seam have landed — the `form` step kind, D4's ruling, `FormStepIT`. What remains of this scope is
  the approval queue in admin, a state-changing route against the read-only pin. It was the largest
  scope by far, and the only one whose center of gravity was upstream.

## A prerequisite note

Any panel that deep-links to runtimes or runs inherits the iteration-11 review's hash-routing
blocker: `App.vue`'s `viewFromHash` decodes the whole hash before matching `[^/]+`, so a
URL-form identity — the fallback for id-less manual registrations — can never match, and the drill-in
snaps back to overview. The review findings are a separate decision (2026-12-21) and are not
bundled with this page.

## Status

Exploration only. No scope was chosen on 2026-12-21. Of the two decision points that gated any
scope, one has since landed: the operator ruled to extend the spec format with approval gates — the
`form` step kind, carried at the runtime seam (D4, 2026-12-23). The other — whether to un-latch the
read-only pin — is still the operator's, not the code's. If a scope is chosen later, this page
becomes its design history.

## Evidence

- `ReadOnlyRouteTableIT` — the served route table holds no state-changing operation; the pin is a
  test, not a comment.
- `AgentSpecStepKeyTest.refusesAnInventedApprovalKey` — the validator refuses `requires-approval`
  as an invented key on an action step; the format now expresses an approval gate through the `form`
  step kind instead (D4).
- `A2uiA2ARequestHandler.tasksCancel` — a cancel of a synchronous run reports that by the time it
  is recorded the run has already finished; the upstream cancel path is inert for served runs.
- `RegistryService.identity` — the URL fallback for id-less manual registrations, the class the
  hash-routing blocker breaks.
- [`../architecture/admin.md`](../architecture/admin.md) — the served route table, the board cache,
  the sampler and its NDJSON ring, the signals, the demo profile, and §What the surface does not
  carry (cost gauges, no trace store, no authentication).
- [`../architecture/trust-and-lifecycle.md`](../architecture/trust-and-lifecycle.md) — the tier
  gate, the tool switches, and the remote-actions precedent: POC proves wiring, format makes it a
  feature.
