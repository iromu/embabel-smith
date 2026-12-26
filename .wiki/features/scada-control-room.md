---
title: "The SCADA control room (POC 30)"
type: "feature"
status: "active"
language: "default"
source_paths:
  - "poc/poc-30-scada-control-room/README.md"
  - "poc/poc-30-scada-control-room/pom.xml"
  - "poc/poc-30-scada-control-room/src/main/java/org/iromu/embabel/smith/scada/ScadaControlRoomApplication.java"
  - "poc/poc-30-scada-control-room/src/main/java/org/iromu/embabel/smith/scada/ControlRoomFeed.java"
  - "poc/poc-30-scada-control-room/src/main/java/org/iromu/embabel/smith/scada/ControlRoomController.java"
  - "poc/poc-30-scada-control-room/src/main/java/org/iromu/embabel/smith/scada/ControlRoomView.java"
  - "poc/poc-30-scada-control-room/src/main/resources/static/app.js"
  - "poc/poc-30-scada-control-room/src/test/java/org/iromu/embabel/smith/scada/ControlRoomFeedTest.java"
  - "poc/poc-30-scada-control-room/src/test/java/org/iromu/embabel/smith/scada/ServedFixtures.java"
updated_at: "2026-12-25"
---

# The SCADA control room (POC 30)

`poc/poc-30-scada-control-room` answers the question the SCADA exploration
(`docs/research/05-scada-panel-exploration.md`, scope A) left open: **can an observation-only control
room assemble from what [[admin-surface]] already serves?** Verdict up front: **proven** — offline
against the served contract, and live against a real fleet. One standalone Spring Boot app reads a
running admin-server over HTTP alone: no product module, no new server route, no state-changing
operation, no reactor dependency (the enforcer's ban holds structurally — GET requests only).

## What it assembles

`ControlRoomFeed` reads six served endpoint families every two seconds — metrics for the tiles,
runtimes for the reachability strip and inventories, dashboard for the topology's runtime-goal agent
graph, signals for the served `FAILURE` alarms, runs for the running runs to suspect, and each
runtime's flow and transitions endpoints for the loop and flapping suspicions. Four **derived**
alarms carry the judgement the served surface does not: `LOOP_STEPS` (a running run past 12 steps),
`LOOP_REPEAT` (one step name served three or more times), `LOOP_DWELL` (a run alive past ten minutes)
and `FLAPPING` (a runtime flipping its reachability four or more times in ten minutes). Every stage
degrades on its own and the snapshot carries `degraded` plus the reason, so a dead feed reads as a
dead feed and never as an empty room.

The panel (`static/index.html` + `app.js`) is a dark control-room page rendering through
`textContent` only: fleet-health tiles, an alarm queue sorted `FAILURE` → `LOOP` → `FLAP`, the
reachability strip, and a Kiali-style topology of the runtime-goal graph — health-ringed nodes,
bezier edges widening with traffic, particles pouring into a goal with a run in flight, edge-click
drill-downs into inventory and last plan, and a studio-canvas reading of a selected goal with each
provider's last run drawn as coloured step boxes. The graph rebuilds only when the served data
changes, so the poll never restarts a particle mid-click.

## What the tests pin

Fourteen unit tests and three ITs: the canned fleet passes through field-faithfully
(`ServedFixtures` mirrors admin-server's records, so the tests pin the contract the feed parses);
each suspicion fires at its boundary and not before it; degradation behaves per stage. The live leg
(2026-12-22) ran the panel against the real admin-server on port 18091 with a ten-runtime fleet:
undegraded snapshot, 51 alarms including a derived `LOOP_DWELL` on a genuinely long-running run,
URL-form identities through the encoder, and all 72 served runtime-goal pairs rendered. Run book:
`./mvnw -Ppoc -pl poc/poc-30-scada-control-room verify` offline; `spring-boot:run` on the module for
the panel (port 17030, `EMBABEL_SMITH_SCADA_ADMIN_URL` points it elsewhere).

See [[admin-surface]] and [[product-phase]]; the POC census row lives on
[[what-the-pocs-prove]].
