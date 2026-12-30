/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The shell under jsdom against a mocked API: the topbar carries the fleet's live reading,
 * the tab bar switches the workspace between the views, picking a run opens its detail as a
 * drill-in under the runs tab, picking a fleet card opens the runtime's drill-in under the
 * fleet tab, the back links return home, the view and the picks ride the hash, a failed poll
 * marks the topbar stale, and a hidden tab polls nothing.
 */

import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'

import App from '../App.vue'
import { agent, dashboard, fleetRun, flow, metrics, reachTransition, runtime, signal } from './fixtures'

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

let dashboardFails = false
// Set by the coalescing test to hold the runtimes response pending until it is released.
let deferredRuntimes: Promise<Response> | undefined

const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
  const url = String(input)
  if (url === '/api/admin/runtimes') {
    if (deferredRuntimes) return deferredRuntimes
    return json([runtime({ identity: 'rt-1' })])
  }
  if (url === '/api/admin/dashboard') {
    if (dashboardFails) return { ok: false, status: 500, statusText: 'Server Error' } as Response
    return json(dashboard([agent({ runtime: 'rt-1', running: 1 })]))
  }
  if (url === '/api/admin/metrics') return json(metrics())
  if (url === '/api/admin/signals') return json([signal({ runId: 'run-1' })])
  if (url === '/api/admin/runtimes/rt-1/transitions') {
    return json([reachTransition({ reachable: true }), reachTransition({ reachable: false })])
  }
  if (url === '/api/admin/runs') {
    return json([
      {
        runtime: 'rt-1',
        runs: [fleetRun({ runId: 'run-1' }), fleetRun({ runId: 'run-2', status: 'COMPLETED' })],
        pulled: true,
        asOf: null,
      },
    ])
  }
  if (url.startsWith('/api/admin/runtimes/rt-1/runs/')) return json(flow({ runId: 'run-1' }))
  return { ok: false, status: 404, statusText: 'Not Found' } as Response
})

vi.stubGlobal('fetch', fetchMock)

const mountedApps: Array<{ unmount: () => void }> = []

async function mountApp(hash = '') {
  // jsdom keeps the hash across mounts in one file; each mount starts from a clean slate.
  window.location.hash = ''
  window.location.hash = hash
  const wrapper = mount(App)
  await flushPromises()
  mountedApps.push(wrapper)
  return wrapper
}

afterEach(() => {
  // A leaked mount keeps polling on a timer, which bleeds fetch calls into the next test's
  // delta counts; every mount is torn down here so each test sees only its own requests.
  while (mountedApps.length > 0) {
    mountedApps.pop()?.unmount()
  }
})

describe('App', () => {
  it('heads the surface with the fleet reading and opens on the overview', async () => {
    const wrapper = await mountApp()

    expect(wrapper.find('[data-test="stat-runtimes"]').text()).toContain('1/1')
    expect(wrapper.find('[data-test="stat-active"]').text()).toContain('1')
    expect(wrapper.find('[data-test="stat-events"]').text()).toContain('14')
    expect(wrapper.find('[data-test="overview-view"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="view-tab"][data-tab="overview"]').classes()).toContain('viewtab--on')
    expect(wrapper.find('[data-test="view-tab"][data-tab="overview"]').attributes('aria-current')).toBe('page')
    expect(wrapper.find('[data-test="view-tab"][data-tab="agents"]').attributes('aria-current')).toBeUndefined()
    expect(wrapper.find('[data-test="topbar-stale"]').exists()).toBe(false)

    wrapper.unmount()
  })

  it('switches the workspace between the views and writes the picked view to the hash', async () => {
    const wrapper = await mountApp()

    // The POC theme rides the Control Room tab alone.
    expect(wrapper.classes()).not.toContain('app--control')

    await wrapper.find('[data-test="view-tab"][data-tab="agents"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-test="agents-view"]').exists()).toBe(true)
    expect(window.location.hash).toBe('#agents')

    await wrapper.find('[data-test="view-tab"][data-tab="runs"]').trigger('click')
    await flushPromises()
    expect(wrapper.findAll('[data-test="run-row"]')).toHaveLength(2)

    await wrapper.find('[data-test="view-tab"][data-tab="signals"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-test="signals-view"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="signal-row"]').exists()).toBe(true)

    await wrapper.find('[data-test="view-tab"][data-tab="fleet"]').trigger('click')
    await flushPromises()
    expect(wrapper.findAll('[data-test="regcard"]')).toHaveLength(1)

    await wrapper.find('[data-test="view-tab"][data-tab="metrics"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-test="fleet-metrics"]').exists()).toBe(true)

    await wrapper.find('[data-test="view-tab"][data-tab="control"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-test="control-room-view"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="control-topology"]').exists()).toBe(true)
    expect(wrapper.classes()).toContain('app--control')

    await wrapper.find('[data-test="view-tab"][data-tab="overview"]').trigger('click')
    await flushPromises()
    expect(wrapper.classes()).not.toContain('app--control')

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
    expect(wrapper.findAll('[data-test="view-tab"]')).toHaveLength(7)
    expect(window.location.hash).toBe('#run/rt-1/run-1')

    await wrapper.find('[data-test="run-back"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="runs-view"]').exists()).toBe(true)

    wrapper.unmount()
  })

  it('opens a runtime drill-in from a fleet card and follows a run into its detail', async () => {
    const wrapper = await mountApp()

    await wrapper.find('[data-test="view-tab"][data-tab="fleet"]').trigger('click')
    await flushPromises()
    await wrapper.find('[data-test="regcard"][data-identity="rt-1"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="runtime-detail"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="runtime-head"]').text()).toContain('runtime-a2a')
    expect(wrapper.findAll('[data-test="runtime-transitions"] .rt-transition')).toHaveLength(2)
    // The drill-in lights the fleet tab, not a tab of its own.
    expect(wrapper.find('[data-test="view-tab"][data-tab="fleet"]').classes()).toContain('viewtab--on')
    expect(window.location.hash).toBe('#fleet/rt-1')

    await wrapper.find('[data-test="runtime-run-row"][data-run-id="run-1"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="run-detail"]').exists()).toBe(true)
    expect(window.location.hash).toBe('#run/rt-1/run-1')

    await wrapper.find('[data-test="run-back"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="runs-view"]').exists()).toBe(true)

    wrapper.unmount()
  })

  it('opens on the view the hash names and deep-links a picked run', async () => {
    const wrapper = await mountApp('#runs')

    expect(wrapper.find('[data-test="runs-view"]').exists()).toBe(true)
    wrapper.unmount()

    const runWrapper = await mountApp('#run/rt-1/run-1')

    expect(runWrapper.find('[data-test="run-detail"]').exists()).toBe(true)
    expect(runWrapper.find('[data-test="run-head"]').text()).toContain('run-1')
    runWrapper.unmount()

    const fleetWrapper = await mountApp('#fleet/rt-1')

    expect(fleetWrapper.find('[data-test="runtime-detail"]').exists()).toBe(true)
    fleetWrapper.unmount()
  })

  it('round-trips a runtime identity carrying an encoded slash through the hash', async () => {
    // A URL-form identity encodes its slashes; decoding the whole hash before matching would
    // turn them into literal separators and snap the drill-in back to the overview.
    const wrapper = await mountApp('#fleet/http%3A%2F%2Fruntime-a2a%3A18029')

    expect(wrapper.find('[data-test="view-tab"][data-tab="fleet"]').classes()).toContain('viewtab--on')
    // writeHash re-encodes, so the hash keeps the encoded form; the point is that the drill-in
    // stayed lit instead of snapping back to the overview.
    expect(window.location.hash).toBe('#fleet/http%3A%2F%2Fruntime-a2a%3A18029')

    wrapper.unmount()
  })

  it('falls back to the overview on a malformed escape instead of aborting the mount', async () => {
    const wrapper = await mountApp('#%E0%A4%A')

    expect(wrapper.find('[data-test="overview-view"]').exists()).toBe(true)
    expect(wrapper.findAll('[data-test="view-tab"]')).toHaveLength(7)

    wrapper.unmount()
  })

  it('marks the topbar stale when a poll fails', async () => {
    dashboardFails = true
    const wrapper = await mountApp()

    expect(wrapper.find('[data-test="topbar-stale"]').exists()).toBe(true)

    dashboardFails = false
    wrapper.unmount()
  })

  it('runs one refresh cycle at a time and coalesces the refresh that lands mid-cycle', async () => {
    // The fetch mock outlives the tests in this file, so every count is a delta.
    const callsBefore = fetchMock.mock.calls.length
    let release!: (body: unknown) => void
    deferredRuntimes = new Promise<Response>((resolve) => {
      release = (body: unknown) => resolve(json(body))
    })
    const wrapper = mount(App)
    await flushPromises()

    // The mount's cycle is in flight: the runtimes response hangs, the dashboard landed,
    // and the cycle's second batch has not started because the first has not settled.
    const callsInFlight = fetchMock.mock.calls.length - callsBefore
    expect(callsInFlight).toBe(2)

    // A tab switch lands mid-cycle: it coalesces into a trailing cycle instead of
    // starting a second one alongside the first — the request count is frozen.
    await wrapper.find('[data-test="view-tab"][data-tab="runs"]').trigger('click')
    await flushPromises()
    expect(fetchMock.mock.calls.length - callsBefore).toBe(callsInFlight)

    // The hang releases: the first cycle finishes and the coalesced refresh runs one
    // trailing cycle, so the runtimes endpoint was asked exactly twice.
    release([runtime({ identity: 'rt-2' })])
    await flushPromises()
    const runtimesCalls = fetchMock.mock.calls
      .slice(callsBefore)
      .filter((call) => String(call[0]) === '/api/admin/runtimes')
    expect(runtimesCalls).toHaveLength(2)

    deferredRuntimes = undefined
    wrapper.unmount()
  })

  it('pauses polling while the tab is hidden and resumes on the return to focus', async () => {
    vi.useFakeTimers()
    try {
      const wrapper = mount(App)
      await vi.advanceTimersByTimeAsync(0)
      const callsAtMount = fetchMock.mock.calls.length

      Object.defineProperty(document, 'visibilityState', { value: 'hidden', configurable: true })
      document.dispatchEvent(new Event('visibilitychange'))
      await vi.advanceTimersByTimeAsync(4000)
      expect(fetchMock.mock.calls.length).toBe(callsAtMount)

      Object.defineProperty(document, 'visibilityState', { value: 'visible', configurable: true })
      document.dispatchEvent(new Event('visibilitychange'))
      await vi.advanceTimersByTimeAsync(0)
      expect(fetchMock.mock.calls.length).toBeGreaterThan(callsAtMount)

      wrapper.unmount()
    } finally {
      vi.useRealTimers()
    }
  })
})
