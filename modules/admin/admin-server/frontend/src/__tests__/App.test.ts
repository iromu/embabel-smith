/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The shell under jsdom against a mocked API: the topbar carries the fleet's live reading,
 * the tab bar switches the workspace between the views, picking a run opens its detail as a
 * drill-in under the runs tab, and the back link returns to the runs table.
 */

import { flushPromises, mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'

import App from '../App.vue'
import { agent, dashboard, fleetRun, flow, metrics, runtime } from './fixtures'

// jsdom has no ResizeObserver; Vue Flow needs it to render.
vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

function json(body: unknown): Response {
  return { ok: true, status: 200, statusText: 'OK', json: async () => body } as Response
}

vi.stubGlobal(
  'fetch',
  vi.fn(async (input: RequestInfo | URL) => {
    const url = String(input)
    if (url === '/api/admin/runtimes') return json([runtime({ identity: 'rt-1' })])
    if (url === '/api/admin/dashboard') return json(dashboard([agent({ runtime: 'rt-1', running: 1 })]))
    if (url === '/api/admin/metrics') return json(metrics())
    if (url === '/api/admin/runtimes/rt-1/runs') {
      return json({
        runtime: 'rt-1',
        runs: [fleetRun({ runId: 'run-1' }), fleetRun({ runId: 'run-2', status: 'COMPLETED' })],
        pulled: true,
        asOf: null,
      })
    }
    if (url.startsWith('/api/admin/runtimes/rt-1/runs/')) return json(flow({ runId: 'run-1' }))
    return { ok: false, status: 404, statusText: 'Not Found' } as Response
  }),
)

async function mountApp() {
  const wrapper = mount(App)
  await flushPromises()
  return wrapper
}

describe('App', () => {
  it('heads the surface with the fleet reading and opens on the overview', async () => {
    const wrapper = await mountApp()

    expect(wrapper.find('[data-test="stat-runtimes"]').text()).toContain('1/1')
    expect(wrapper.find('[data-test="stat-active"]').text()).toContain('1')
    expect(wrapper.find('[data-test="stat-events"]').text()).toContain('14')
    expect(wrapper.find('[data-test="overview-view"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="view-tab"][data-tab="overview"]').classes()).toContain('viewtab--on')

    wrapper.unmount()
  })

  it('switches the workspace between the views', async () => {
    const wrapper = await mountApp()

    await wrapper.find('[data-test="view-tab"][data-tab="agents"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-test="agents-view"]').exists()).toBe(true)

    await wrapper.find('[data-test="view-tab"][data-tab="runs"]').trigger('click')
    await flushPromises()
    expect(wrapper.findAll('[data-test="run-row"]')).toHaveLength(2)

    await wrapper.find('[data-test="view-tab"][data-tab="fleet"]').trigger('click')
    await flushPromises()
    expect(wrapper.findAll('[data-test="regcard"]')).toHaveLength(1)

    await wrapper.find('[data-test="view-tab"][data-tab="metrics"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-test="fleet-metrics"]').exists()).toBe(true)

    wrapper.unmount()
  })

  it('opens a run detail under the runs tab and comes back', async () => {
    const wrapper = await mountApp()

    await wrapper.find('[data-test="view-tab"][data-tab="runs"]').trigger('click')
    await flushPromises()
    await wrapper.find('[data-test="run-row"][data-run-id="run-1"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="run-detail"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="run-head"]').text()).toContain('run-1')
    // The drill-in lights the runs tab, not a tab of its own.
    expect(wrapper.find('[data-test="view-tab"][data-tab="runs"]').classes()).toContain('viewtab--on')
    expect(wrapper.findAll('[data-test="view-tab"]')).toHaveLength(5)

    await wrapper.find('[data-test="run-back"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="runs-view"]').exists()).toBe(true)

    wrapper.unmount()
  })
})
