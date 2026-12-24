/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The control room view under jsdom against a mocked API: the tiles carry the served
 * figures, the alarm queue mixes the served failure with the derived flapping suspicion,
 * the map draws the runtime and goal nodes, clicking a goal replaces the map with the
 * providers' step plans, and selecting a runtime opens the sidebar whose serves rows drill
 * into the agent's inventory and last plan.
 */

import { flushPromises, mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'

import ControlRoomView from '../views/ControlRoomView.vue'
import { agent, dashboard, fleetRun, flow, metrics, reachTransition, runtime, signal } from './fixtures'

const plan = flow({
  runId: 'r-ok',
  steps: [
    { name: 'readBrief', state: 'completed', startMillis: 0, endMillis: 1200 },
    { name: 'gatherEvidence', state: 'completed', startMillis: 1200, endMillis: 2600 },
    { name: 'draftBrief', state: 'completed', startMillis: 2600, endMillis: 3100 },
    { name: 'reviewDraft', state: 'running', startMillis: 3100, endMillis: null },
    { name: 'publishBrief', state: 'pending', startMillis: null, endMillis: null },
  ],
})

function json(body: unknown): Response {
  return { ok: true, status: 200, statusText: 'OK', json: async () => body } as Response
}

const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
  const url = String(input)
  if (url === '/api/admin/runtimes/rt-1/runs/r-ok/flow') return json(plan)
  return { ok: false, status: 404, statusText: 'Not Found' } as Response
})

vi.stubGlobal('fetch', fetchMock)

function mountView() {
  return mount(ControlRoomView, {
    props: {
      runtimes: [
        runtime({
          identity: 'rt-1',
          inventory: {
            name: 'control-demo',
            goals: ['briefDone'],
            actions: ['summarise'],
            models: ['gpt-5', 'claude-sonnet-5'],
            toolGroups: ['web'],
            skills: [],
          },
        }),
        runtime({
          identity: 'rt-2',
          runtimeId: null,
          url: 'http://localhost:18093',
          reachable: false,
          inventory: null,
        }),
      ],
      dashboard: dashboard([
        agent({ runtime: 'rt-1', goal: 'briefDone', running: 2, completed: 1, lastRunId: 'r-ok' }),
        agent({ runtime: 'rt-2', goal: 'briefDone', reachable: false, failed: 1 }),
      ]),
      metrics: metrics(),
      runs: [fleetRun({ runId: 'r-ok', runtime: 'rt-1' })],
      signals: [signal({ runId: 'r-failed', detail: 'the run errored: connection reset' })],
      flows: { 'rt-1/r-ok': flow({ runId: 'r-ok', steps: plan.steps }) },
      transitions: {
        'rt-1': Array.from({ length: 4 }, (_, index) =>
          reachTransition({ at: new Date(Date.now() - index * 60_000).toISOString() })),
        'rt-2': [],
      },
      degraded: false,
      stale: false,
    },
  })
}

describe('ControlRoomView', () => {
  it('renders the tiles, the sorted alarm queue, the map and the strip', async () => {
    const wrapper = mountView()

    expect(wrapper.find('[data-test="control-tiles"]').text()).toContain('14')
    const alarms = wrapper.findAll('[data-test="control-alarm"]')
    expect(alarms).toHaveLength(2)
    expect(alarms[0].attributes('data-kind')).toBe('RUN_ERROR')
    expect(alarms[0].text()).toContain('FAILURE')
    expect(alarms[1].attributes('data-kind')).toBe('FLAPPING')
    expect(wrapper.find('[data-test="topo-rt-node"][data-id="rt-1"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="topo-goal-node"][data-goal="briefDone"]').exists()).toBe(true)
    expect(wrapper.findAll('[data-test="control-rtrow"]')).toHaveLength(2)

    wrapper.unmount()
  })

  it('opens a goal as the providers step plans and comes back', async () => {
    const wrapper = mountView()

    await wrapper.find('[data-test="topo-goal-node"][data-goal="briefDone"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="control-topology"]').exists()).toBe(false)
    expect(wrapper.find('[data-test="goal-canvas"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="goal-title"]').text())
      .toBe('briefDone · 2 runtimes · 2 in flight · 1 done · 1 failed')
    // The canvas is one SVG: rt-1's five-step chain, rt-2 reading no run recorded.
    const steps = wrapper.findAll('[data-test="goal-step"]')
    expect(steps).toHaveLength(5)
    expect(wrapper.find('.cr-gcanvas__step--running').exists()).toBe(true)
    expect(wrapper.find('[data-test="goal-norun"]').text()).toBe('no run recorded')

    await wrapper.find('[data-test="goal-back"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="goal-canvas"]').exists()).toBe(false)
    expect(wrapper.find('[data-test="control-topology"]').exists()).toBe(true)

    wrapper.unmount()
  })

  it('selects a runtime and drills its serves rows into the agent detail', async () => {
    const wrapper = mountView()

    await wrapper.find('[data-test="topo-rt-node"][data-id="rt-1"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="control-detail"]').text()).toContain('RUNTIME')
    const conn = wrapper.find('[data-test="control-conn"][data-goal="briefDone"]')
    expect(conn.exists()).toBe(true)

    await conn.trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="agent-back"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="control-detail"]').text()).toContain('control-demo')
    expect(wrapper.find('[data-test="control-detail"]').text()).toContain('3/5 steps')
    expect(wrapper.findAll('[data-test="agent-step"]')).toHaveLength(5)
    expect(wrapper.find('.cr-steprow--running').exists()).toBe(true)

    await wrapper.find('[data-test="agent-back"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="agent-back"]').exists()).toBe(false)
    expect(wrapper.find('[data-test="control-conn"]').exists()).toBe(true)

    wrapper.unmount()
  })

  it('selects a runtime from its chip, marks the chip active and clears with Escape', async () => {
    const wrapper = mountView()

    const chips = wrapper.findAll('[data-test="topo-rt-chip"]')
    expect(chips).toHaveLength(2)
    await chips[1].trigger('click')
    await flushPromises()

    expect(chips[1].classes()).toContain('cr-chip--active')
    expect(wrapper.find('[data-test="control-detail"]').text()).toContain('RUNTIME')
    expect(wrapper.find('[data-test="topo-clear"]').exists()).toBe(true)

    // The sidebar's left edge drags wider or narrower.
    wrapper.find('[data-test="detail-resize"]').element.dispatchEvent(
      new MouseEvent('mousedown', { clientX: 500, bubbles: true }))
    window.dispatchEvent(new MouseEvent('mousemove', { clientX: 300 }))
    await flushPromises()
    expect(wrapper.find('.cr-layout').attributes('style')).toContain('1fr 240px')
    window.dispatchEvent(new MouseEvent('mouseup'))
    await flushPromises()

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await flushPromises()

    expect(wrapper.find('[data-test="control-detail"]').exists()).toBe(false)
    expect(wrapper.find('[data-test="topo-clear"]').exists()).toBe(false)

    wrapper.unmount()
  })

  it('resizes the main panel and the alarm split from the drag handles', async () => {
    const wrapper = mountView()

    const main = wrapper.find('[data-test="main-panel"]')
    expect(main.classes()).toContain('cr-mainpanel')
    main.find('[data-test="main-resize"]').element.dispatchEvent(
      new MouseEvent('mousedown', { clientY: 100, bubbles: true }))
    window.dispatchEvent(new MouseEvent('mousemove', { clientY: 400 }))
    await flushPromises()
    expect(main.attributes('style')).toContain('height: 300px')
    window.dispatchEvent(new MouseEvent('mouseup'))
    await flushPromises()

    wrapper.find('[data-test="split-resize"]').element.dispatchEvent(
      new MouseEvent('mousedown', { clientX: 200, bubbles: true }))
    window.dispatchEvent(new MouseEvent('mousemove', { clientX: 600 }))
    await flushPromises()
    expect(wrapper.find('.cr-main').attributes('style')).toContain('grid-template-columns: 400px 1fr')
    window.dispatchEvent(new MouseEvent('mouseup'))

    wrapper.unmount()
  })

  it('closes an open goal canvas with Escape before touching the selection', async () => {
    const wrapper = mountView()

    await wrapper.find('[data-test="topo-goal-node"][data-goal="briefDone"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-test="goal-canvas"]').exists()).toBe(true)

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await flushPromises()

    expect(wrapper.find('[data-test="goal-canvas"]').exists()).toBe(false)
    expect(wrapper.find('[data-test="control-topology"]').exists()).toBe(true)

    wrapper.unmount()
  })
})
