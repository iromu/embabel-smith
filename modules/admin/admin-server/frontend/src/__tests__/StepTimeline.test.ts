/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The step timeline under jsdom: a completed step draws its bar with the duration label, the
 * running step grows to the now cursor while a live run shows the now mark, a pending step
 * waits without a bar, and the axis keeps its tick count adaptive to the run's span.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import StepTimeline from '../components/StepTimeline.vue'
import type { RunFlowView, StepView } from '../api/types'

function step(overrides: Partial<StepView> = {}): StepView {
  return { name: 'loadBrief', state: 'pending', startMillis: null, endMillis: null, ...overrides }
}

function flow(overrides: Partial<RunFlowView> = {}): RunFlowView {
  return {
    runId: 'run-1',
    goal: 'briefDone',
    status: 'RUNNING',
    steps: [],
    completedSteps: 0,
    planStepCount: 0,
    elapsedMillis: 0,
    signals: [],
    live: false,
    eventsLastMinute: 0,
    lastEventAt: null,
    ...overrides,
  }
}

describe('StepTimeline', () => {
  it('shows the empty state while no plan steps are observed', () => {
    const wrapper = mount(StepTimeline, { props: { view: flow() } })

    expect(wrapper.find('[data-test="timeline-empty"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="timeline-bar"]').exists()).toBe(false)
  })

  it('draws a completed step as a bar with its duration label', () => {
    const wrapper = mount(StepTimeline, {
      props: { view: flow({ steps: [step({ state: 'completed', startMillis: 0, endMillis: 2000 })], elapsedMillis: 5000 }) },
    })

    const bar = wrapper.find('[data-test="timeline-bar"]')
    expect(bar.exists()).toBe(true)
    expect(bar.classes()).toContain('timeline__bar--completed')
    expect(wrapper.find('.timeline__dur').text()).toBe('2s')
  })

  it('grows the running step to the now cursor', () => {
    const wrapper = mount(StepTimeline, {
      props: {
        view: flow({
          steps: [step({ state: 'running', startMillis: 1000, endMillis: null })],
          elapsedMillis: 4000,
          live: true,
        }),
      },
    })

    const bar = wrapper.find('[data-test="timeline-bar"]')
    expect(bar.exists()).toBe(true)
    expect(bar.classes()).toContain('timeline__bar--running')
    // The bar reaches the now cursor at 4000ms; the axis scales to 5000ms (4000 * 1.15 rounds
    // up on the 500ms tick step).
    const style = bar.attributes('style') ?? ''
    const left = parseFloat(style.match(/left: ([\d.]+)%/)?.[1] ?? '0')
    const width = parseFloat(style.match(/width: ([\d.]+)%/)?.[1] ?? '0')
    expect(left).toBeCloseTo((1000 / 5000) * 100, 1)
    expect(width).toBeCloseTo((3000 / 5000) * 100, 1)
  })

  it('shows the now mark and its tag on the running row while the run is live', () => {
    const wrapper = mount(StepTimeline, {
      props: { view: flow({ steps: [step({ state: 'running', startMillis: 0, endMillis: null })], elapsedMillis: 2500, live: true }) },
    })

    expect(wrapper.find('.timeline__nowmark').exists()).toBe(true)
    expect(wrapper.find('.timeline__nowtag').text()).toContain('now')
    expect(wrapper.find('.timeline__legend').text()).toContain('now')
  })

  it('leaves a pending step without a bar until the stream gives it a start', () => {
    const wrapper = mount(StepTimeline, {
      props: { view: flow({ steps: [step({ state: 'pending' })] }) },
    })

    const row = wrapper.find('[data-test="timeline-row"]')
    expect(row.attributes('data-state')).toBe('pending')
    expect(row.find('[data-test="timeline-bar"]').exists()).toBe(false)
  })

  it('keeps the axis ticks adaptive to the run span', () => {
    const wrapper = mount(StepTimeline, {
      props: { view: flow({ steps: [step({ state: 'completed', startMillis: 0, endMillis: 30000 })], elapsedMillis: 30000 }) },
    })

    const ticks = wrapper.findAll('.timeline__tick')
    expect(ticks.length).toBeGreaterThan(0)
    expect(ticks.length).toBeLessThanOrEqual(10)
    expect(ticks[0]!.text()).toBe('0s')
  })
})
