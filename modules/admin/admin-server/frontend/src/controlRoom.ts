/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

// The control room's suspicions, derived in the browser from what the fleet already serves:
// the served surface carries the run and transition data but not the judgement. The caps and
// windows are the POC's constants — poc/poc-30-scada-control-room measured them against a
// real fleet before they landed here. Pure over the served shapes, so the view stays a
// renderer and the derivation stays unit-testable.

import type { FleetRun, FleetSignal, ReachabilityTransition, RunFlowView } from './api/types'

export type AlarmSeverity = 'FAILURE' | 'LOOP' | 'FLAP'

export interface ControlRoomAlarm {
  severity: AlarmSeverity
  kind: string
  detail: string
  runtime: string | null
  runId: string | null
}

export const LOOP_STEP_CAP = 12

export const LOOP_REPEAT_CAP = 3

export const LOOP_DWELL_MILLIS = 600_000

export const FLAP_COUNT = 4

export const FLAP_WINDOW_MILLIS = 600_000

const SEVERITY_ORDER: AlarmSeverity[] = ['FAILURE', 'LOOP', 'FLAP']

export interface SuspicionFleet {
  signals: FleetSignal[]
  runs: FleetRun[]
  runtimeIdentities: string[]
  /** The flow of a running run, or null when its stage failed — a dead stage raises nothing. */
  flowFor: (runtime: string, runId: string) => RunFlowView | null
  transitionsFor: (identity: string) => ReachabilityTransition[] | null
  now?: number
}

export function deriveAlarms(fleet: SuspicionFleet): ControlRoomAlarm[] {
  const alarms: ControlRoomAlarm[] = []
  for (const signal of fleet.signals) {
    alarms.push({
      severity: 'FAILURE',
      kind: signal.kind,
      detail: signal.detail ?? '',
      runtime: signal.runtime,
      runId: signal.runId,
    })
  }
  for (const run of fleet.runs) {
    if (run.status !== 'RUNNING') continue
    const flow = fleet.flowFor(run.runtime, run.runId)
    if (flow) {
      alarms.push(...loopAlarms(run.runtime, run.runId, flow))
    }
  }
  for (const identity of fleet.runtimeIdentities) {
    const transitions = fleet.transitionsFor(identity)
    if (transitions) {
      const flap = flapAlarm(identity, transitions, fleet.now ?? Date.now())
      if (flap) {
        alarms.push(flap)
      }
    }
  }
  return alarms.sort(
    (left, right) => SEVERITY_ORDER.indexOf(left.severity) - SEVERITY_ORDER.indexOf(right.severity),
  )
}

function loopAlarms(runtime: string, runId: string, flow: RunFlowView): ControlRoomAlarm[] {
  const alarms: ControlRoomAlarm[] = []
  if (flow.steps.length > LOOP_STEP_CAP) {
    alarms.push({
      severity: 'LOOP',
      kind: 'LOOP_STEPS',
      detail: `the run served ${flow.steps.length} steps while running (cap ${LOOP_STEP_CAP})`,
      runtime,
      runId,
    })
  }
  const names = new Map<string, number>()
  for (const step of flow.steps) {
    names.set(step.name, (names.get(step.name) ?? 0) + 1)
  }
  for (const [name, count] of names) {
    if (count >= LOOP_REPEAT_CAP) {
      alarms.push({
        severity: 'LOOP',
        kind: 'LOOP_REPEAT',
        detail: `the step '${name}' was served ${count} times in one run (cap ${LOOP_REPEAT_CAP})`,
        runtime,
        runId,
      })
      break
    }
  }
  if (flow.elapsedMillis > LOOP_DWELL_MILLIS) {
    alarms.push({
      severity: 'LOOP',
      kind: 'LOOP_DWELL',
      detail: `the run has been running for ${Math.floor(flow.elapsedMillis / 60_000)} minutes`
        + ` (dwell cap ${LOOP_DWELL_MILLIS / 60_000} minutes)`,
      runtime,
      runId,
    })
  }
  return alarms
}

function flapAlarm(
  identity: string,
  transitions: ReachabilityTransition[],
  now: number,
): ControlRoomAlarm | null {
  const cutoff = now - FLAP_WINDOW_MILLIS
  const recent = transitions.filter((transition) => new Date(transition.at).getTime() > cutoff).length
  if (recent < FLAP_COUNT) {
    return null
  }
  return {
    severity: 'FLAP',
    kind: 'FLAPPING',
    detail: `the runtime flipped its reachability ${recent} times in the last`
      + ` ${FLAP_WINDOW_MILLIS / 60_000} minutes`,
    runtime: identity,
    runId: null,
  }
}
