/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

// The control room's derivation, pinned at the POC's boundaries: the served failure signals
// pass through, each suspicion fires at its cap and not before it, the alarms sort by
// severity, and a stage whose feed is missing raises nothing rather than reading as health.

import { describe, expect, it } from 'vitest'

import type { FleetSignal, ReachabilityTransition, RunFlowView } from '../api/types'
import { deriveAlarms, type SuspicionFleet } from '../controlRoom'
import { fleetRun, flow, reachTransition, signal } from './fixtures'

function steps(count: number, nameAt?: (index: number) => string): RunFlowView['steps'] {
  return Array.from({ length: count }, (_, index) => ({
    name: nameAt ? nameAt(index) : `step${index}`,
    state: 'completed',
  }))
}

function fleet(overrides: Partial<SuspicionFleet> = {}): SuspicionFleet {
  return {
    signals: [],
    runs: [],
    runtimeIdentities: [],
    flowFor: () => null,
    transitionsFor: () => null,
    now: 1_000_000_000_000,
    ...overrides,
  }
}

describe('deriveAlarms', () => {
  it('passes the served failure signals through as FAILURE alarms', () => {
    const served: FleetSignal[] = [signal({ kind: 'RUN_ERROR', detail: 'the run errored' })]

    const alarms = deriveAlarms(fleet({ signals: served }))

    expect(alarms).toHaveLength(1)
    expect(alarms[0]).toMatchObject({
      severity: 'FAILURE',
      kind: 'RUN_ERROR',
      detail: 'the run errored',
      runtime: 'rt-1',
      runId: 'run-1',
    })
  })

  it('raises LOOP_STEPS past the step cap and not at it', () => {
    const atCap = fleet({
      runs: [fleetRun({ runId: 'r-loop' })],
      flowFor: () => flow({ runId: 'r-loop', steps: steps(12) }),
    })
    const pastCap = fleet({
      runs: [fleetRun({ runId: 'r-loop' })],
      flowFor: () => flow({ runId: 'r-loop', steps: steps(13) }),
    })

    expect(deriveAlarms(atCap).filter((alarm) => alarm.kind === 'LOOP_STEPS')).toHaveLength(0)
    const raised = deriveAlarms(pastCap).find((alarm) => alarm.kind === 'LOOP_STEPS')
    expect(raised?.detail).toContain('the run served 13 steps while running (cap 12)')
    expect(raised?.runId).toBe('r-loop')
  })

  it('raises LOOP_REPEAT when one step name is served three times', () => {
    const fleetWithRepeat = fleet({
      runs: [fleetRun()],
      flowFor: () => flow({ steps: steps(4, (index) => (index < 3 ? 'retry' : `step${index}`)) }),
    })

    const alarms = deriveAlarms(fleetWithRepeat).filter((alarm) => alarm.kind === 'LOOP_REPEAT')

    expect(alarms).toHaveLength(1)
    expect(alarms[0].detail).toContain("the step 'retry' was served 3 times in one run (cap 3)")
  })

  it('raises LOOP_DWELL past the ten-minute dwell and not before it', () => {
    const before = fleet({ runs: [fleetRun()], flowFor: () => flow({ elapsedMillis: 600_000 }) })
    const past = fleet({ runs: [fleetRun()], flowFor: () => flow({ elapsedMillis: 600_001 }) })

    expect(deriveAlarms(before).filter((alarm) => alarm.kind === 'LOOP_DWELL')).toHaveLength(0)
    const raised = deriveAlarms(past).find((alarm) => alarm.kind === 'LOOP_DWELL')
    expect(raised?.detail).toContain('the run has been running for 10 minutes (dwell cap 10 minutes)')
  })

  it('suspects only the running runs', () => {
    const completed = fleet({
      runs: [fleetRun({ status: 'COMPLETED' })],
      flowFor: () => flow({ steps: steps(13) }),
    })

    expect(deriveAlarms(completed)).toHaveLength(0)
  })

  it('raises FLAPPING on four recent flips and not on old ones', () => {
    const now = 1_000_000_000_000
    const recent: ReachabilityTransition[] = Array.from({ length: 4 }, (_, index) =>
      reachTransition({ at: new Date(now - index * 60_000).toISOString() }))
    const old: ReachabilityTransition[] = Array.from({ length: 6 }, () =>
      reachTransition({ at: new Date(now - 86_400_000).toISOString() }))

    const flapping = deriveAlarms(fleet({ runtimeIdentities: ['rt-1'], transitionsFor: () => recent, now }))
    const calm = deriveAlarms(fleet({ runtimeIdentities: ['rt-1'], transitionsFor: () => old, now }))

    expect(flapping).toHaveLength(1)
    expect(flapping[0]).toMatchObject({ severity: 'FLAP', kind: 'FLAPPING', runtime: 'rt-1', runId: null })
    expect(flapping[0].detail).toContain('flipped its reachability 4 times in the last 10 minutes')
    expect(calm).toHaveLength(0)
  })

  it('sorts the queue FAILURE, LOOP, FLAP', () => {
    const now = 1_000_000_000_000
    const mixed = fleet({
      signals: [signal({ kind: 'RUN_ERROR' })],
      runs: [fleetRun({ runId: 'r-dwell' })],
      runtimeIdentities: ['rt-1'],
      flowFor: () => flow({ elapsedMillis: 700_000 }),
      transitionsFor: () =>
        Array.from({ length: 4 }, (_, index) => reachTransition({ at: new Date(now - index * 60_000).toISOString() })),
      now,
    })

    expect(deriveAlarms(mixed).map((alarm) => alarm.severity)).toEqual([
      'FAILURE',
      'LOOP',
      'FLAP',
    ])
  })

  it('raises no loop alarms when the flow stage of a running run is missing', () => {
    const degraded = fleet({
      runs: [fleetRun()],
      signals: [signal()],
      flowFor: () => null,
    })

    const alarms = deriveAlarms(degraded)

    expect(alarms).toHaveLength(1)
    expect(alarms[0].severity).toBe('FAILURE')
  })

  it('raises nothing for a healthy five-step run', () => {
    const healthy = fleet({ runs: [fleetRun()], flowFor: () => flow({ steps: steps(5) }) })

    expect(deriveAlarms(healthy)).toHaveLength(0)
  })
})
