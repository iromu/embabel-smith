/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The canvas under jsdom: a populated run's path renders as studio-style node cards carrying
 * its states, the counters and the ring read off the view, the flow gauge carries the event
 * reading, and a tier refusal reads as a refusal — its own kind, the tier named — never as a
 * failed step.
 */

import { flushPromises, mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'

import RunFlowCanvas from '../components/RunFlowCanvas.vue'
import type { RunFlowView } from '../api/types'

// jsdom has no ResizeObserver; Vue Flow needs it to render.
vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

function populatedRun(): RunFlowView {
  return {
    runId: 'run-1',
    goal: 'briefDone',
    status: 'running',
    steps: [
      { name: 's1', state: 'completed' },
      { name: 's2', state: 'running' },
      { name: 's3', state: 'pending' },
    ],
    completedSteps: 1,
    planStepCount: 3,
    elapsedMillis: 6000,
    signals: [
      {
        kind: 'TIER_REFUSAL',
        detail:
          "Run blocked by trust tier: agent specification 'arithmetic' declares tool group(s) [math] that require a higher trust tier (granted: standard).",
        tier: 'standard',
      },
    ],
    live: true,
    eventsLastMinute: 12,
    lastEventAt: new Date().toISOString(),
  }
}

describe('RunFlowCanvas', () => {
  it('renders the executed path as node cards carrying its states', async () => {
    const wrapper = mount(RunFlowCanvas, { props: { view: populatedRun() } })
    await flushPromises()

    const nodes = wrapper.findAll('.vue-flow__node')
    expect(nodes).toHaveLength(3)
    expect(nodes[0]!.attributes('data-id')).toBe('s1')
    expect(nodes[0]!.find('.node').attributes('data-state')).toBe('completed')
    expect(nodes[1]!.find('.node').attributes('data-state')).toBe('running')
    expect(nodes[2]!.find('.node').attributes('data-state')).toBe('pending')

    const edges = wrapper.findAll('.vue-flow__edge')
    expect(edges).toHaveLength(2)
    expect(wrapper.findAll('path.vue-flow__edge-path').length).toBeGreaterThan(0)
  })

  it('shows the progress counters, the ring and the flow gauge off the view', async () => {
    const wrapper = mount(RunFlowCanvas, { props: { view: populatedRun() } })
    await flushPromises()

    expect(wrapper.find('[data-test="counter-steps"]').text()).toBe('1 / 3 steps')
    expect(wrapper.find('[data-test="counter-elapsed"]').text()).toBe('6s')
    // The run's identity lives in the global run head above the panels, not in the canvas.
    expect(wrapper.find('[data-test="viz-cap"]').exists()).toBe(true)
    // The ring reads the step completion off the view.
    expect(wrapper.find('[data-test="flow-ring"]').attributes('data-pct')).toBe('33')
    // The gauge carries the event reading and glows while the stream feeds the run.
    const gauge = wrapper.find('[data-test="flow-gauge"]')
    expect(gauge.attributes('data-value')).toBe('12')
    expect(gauge.classes()).toContain('gauge--flowing')
  })

  it('reads a tier refusal as a refusal, its own kind with the tier named', async () => {
    const wrapper = mount(RunFlowCanvas, { props: { view: populatedRun() } })
    await flushPromises()

    const signal = wrapper.find('[data-test="flow-signals"] .signal')
    expect(signal.exists()).toBe(true)
    expect(signal.text()).toContain('Trust-tier refusal')
    expect(signal.text()).toContain('tier: standard')
    expect(signal.classes('signal--TIER_REFUSAL')).toBe(true)
    // A refusal is never rendered as a failed step.
    expect(signal.classes('signal--FAILED_STEP')).toBe(false)
  })

  it('says so when a run has no plan steps yet', async () => {
    const wrapper = mount(RunFlowCanvas, {
      props: { view: { ...populatedRun(), steps: [], completedSteps: 0, planStepCount: 0 } },
    })
    await flushPromises()

    expect(wrapper.find('[data-test="flow-empty"]').exists()).toBe(true)
    expect(wrapper.findAll('.vue-flow__node')).toHaveLength(0)
  })
})
