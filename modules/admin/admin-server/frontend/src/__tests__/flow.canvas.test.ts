/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The canvas under jsdom: a populated run's path renders as nodes and edges carrying its
 * states, the counters read off the view, and a tier refusal reads as a refusal — its own
 * kind, the tier named — never as a failed step.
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
      { name: 's2', state: 'completed' },
      { name: 's3', state: 'pending' },
    ],
    completedSteps: 2,
    planStepCount: 3,
    elapsedMillis: 6000,
    signals: [
      {
        kind: 'TIER_REFUSAL',
        detail:
          "Run blocked by trust tier: pack 'arithmetic' declares tool group(s) [math] that require a higher trust tier (granted: standard).",
        tier: 'standard',
      },
    ],
    live: true,
  }
}

describe('RunFlowCanvas', () => {
  it('renders the executed path with its states', async () => {
    const wrapper = mount(RunFlowCanvas, { props: { view: populatedRun() } })
    await flushPromises()

    const nodes = wrapper.findAll('.vue-flow__node')
    expect(nodes).toHaveLength(3)
    expect(nodes[0]!.attributes('data-id')).toBe('s1')
    expect(nodes[0]!.find('.step').classes()).toContain('step--completed')
    expect(nodes[2]!.find('.step').classes()).toContain('step--pending')

    const edges = wrapper.findAll('.vue-flow__edge')
    expect(edges).toHaveLength(2)
    expect(wrapper.findAll('path.vue-flow__edge-path').length).toBeGreaterThan(0)
  })

  it('shows the progress counters off the view', async () => {
    const wrapper = mount(RunFlowCanvas, { props: { view: populatedRun() } })
    await flushPromises()

    expect(wrapper.find('[data-test="counter-steps"]').text()).toBe('2 / 3 steps')
    expect(wrapper.find('[data-test="counter-elapsed"]').text()).toBe('6s')
    expect(wrapper.find('[data-test="flow-live"]').exists()).toBe(true)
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
