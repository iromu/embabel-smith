/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import { describe, expect, it } from 'vitest'

import { flowToGraph, formatElapsed, layoutSteps, stepState } from '../flow/model'
import type { RunFlowView } from '../api/types'

function view(overrides: Partial<RunFlowView> = {}): RunFlowView {
  return {
    runId: 'run-1',
    goal: 'briefDone',
    status: 'running',
    steps: [],
    completedSteps: 0,
    planStepCount: 0,
    elapsedMillis: 0,
    signals: [],
    live: true,
    eventsLastMinute: 0,
    lastEventAt: null,
    ...overrides,
  }
}

describe('layoutSteps', () => {
  it('lays the plan out left to right, one rank per step', () => {
    const at = layoutSteps(['s1', 's2', 's3'])
    expect(at['s1']!.x).toBeLessThan(at['s2']!.x)
    expect(at['s2']!.x).toBeLessThan(at['s3']!.x)
    // A linear plan is one rank per step, so every step shares the row.
    expect(at['s1']!.y).toBe(at['s2']!.y)
    expect(at['s2']!.y).toBe(at['s3']!.y)
  })

  it('lays an empty plan out as nothing', () => {
    expect(layoutSteps([])).toEqual({})
  })
})

describe('flowToGraph', () => {
  it('carries every step with its state and chains them in plan order', () => {
    const graph = flowToGraph(
      view({
        steps: [
          { name: 's1', state: 'completed' },
          { name: 's2', state: 'running' },
          { name: 's3', state: 'pending' },
        ],
      }),
    )
    expect(graph.nodes.map((node) => node.id)).toEqual(['s1', 's2', 's3'])
    expect(graph.nodes.map((node) => node.data?.state)).toEqual(['completed', 'running', 'pending'])
    expect(graph.edges).toHaveLength(2)
    expect(graph.edges[0]!.source).toBe('s1')
    expect(graph.edges[0]!.target).toBe('s2')
    expect(graph.edges[1]!.source).toBe('s2')
    expect(graph.edges[1]!.target).toBe('s3')
  })

  it('animates only the edge pouring into the running step', () => {
    const graph = flowToGraph(
      view({
        steps: [
          { name: 's1', state: 'completed' },
          { name: 's2', state: 'running' },
          { name: 's3', state: 'pending' },
        ],
      }),
    )
    expect(graph.edges[0]!.animated).toBe(true)
    expect(graph.edges[1]!.animated).toBe(false)
  })

  it('graphs a seeded refusal as an empty path', () => {
    const graph = flowToGraph(view({ status: 'refused' }))
    expect(graph.nodes).toHaveLength(0)
    expect(graph.edges).toHaveLength(0)
  })
})

describe('stepState', () => {
  it('narrows the served state, reading anything else as pending', () => {
    expect(stepState('completed')).toBe('completed')
    expect(stepState('running')).toBe('running')
    expect(stepState('failed')).toBe('failed')
    expect(stepState('pending')).toBe('pending')
    expect(stepState('something-else')).toBe('pending')
  })
})

describe('formatElapsed', () => {
  it('reads seconds below a minute and minutes above', () => {
    expect(formatElapsed(0)).toBe('0s')
    expect(formatElapsed(12_400)).toBe('12s')
    expect(formatElapsed(65_000)).toBe('1m 5s')
  })
})
