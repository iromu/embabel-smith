/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The hash routing under URL-form run identities (BH-05): an identity carrying scheme, port,
 * path, query, percent and Unicode characters rides the hash as one percent-encoded segment,
 * so the route matches on the raw text and each captured segment decodes on its own. Covered
 * through the initial deep link, a click navigation and back/forward hash changes; a malformed
 * percent escape must not throw — an undecodable segment is kept verbatim and the route still
 * matches, and a hash naming no route falls back to the overview.
 */

import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'

import App from '../App.vue'
import { dashboard, fleetRun, flow, metrics, reachTransition, runtime } from './fixtures'

// jsdom has no ResizeObserver; Vue Flow needs it to render.
vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

// One identity carrying every shape a URL-form runtime can put in its key: scheme, host,
// port, path, a query with a percent-encoded value, a literal percent and Unicode.
const IDENTITY = 'http://localhost:18092/admin?goal=brief%20done&tag=ünïcode&x=100%'
const ENCODED = encodeURIComponent(IDENTITY)
const RUN_HASH = `#run/${ENCODED}/run-1`
const FLEET_HASH = `#fleet/${ENCODED}`
// The client re-encodes the decoded identity into its fetch URLs, so these prove the round
// trip: a whole-hash decode that shredded the %2F separators would fetch something else.
const FLOW_URL = `/api/admin/runtimes/${ENCODED}/runs/run-1/flow`
const TRANSITIONS_URL = `/api/admin/runtimes/${ENCODED}/transitions`

function json(body: unknown): Response {
  return { ok: true, status: 200, statusText: 'OK', json: async () => body } as Response
}

const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
  const url = String(input)
  if (url === '/api/admin/runtimes') return json([runtime({ identity: IDENTITY })])
  if (url === '/api/admin/dashboard') return json(dashboard([]))
  if (url === '/api/admin/metrics') return json(metrics())
  if (url === '/api/admin/runs') {
    return json([
      {
        runtime: IDENTITY,
        runs: [
          fleetRun({ runId: 'run-1', runtime: IDENTITY }),
          fleetRun({ runId: 'run-2', status: 'COMPLETED', runtime: IDENTITY }),
        ],
        pulled: true,
        asOf: null,
      },
    ])
  }
  if (url === FLOW_URL) return json(flow({ runId: 'run-1' }))
  if (url === TRANSITIONS_URL) return json([reachTransition({ reachable: true })])
  return { ok: false, status: 404, statusText: 'Not Found' } as Response
})

vi.stubGlobal('fetch', fetchMock)

function callsFor(url: string): number {
  return fetchMock.mock.calls.filter((call) => String(call[0]) === url).length
}

const mountedApps: Array<{ unmount: () => void }> = []

async function mountApp(hash = '') {
  // jsdom keeps the hash across mounts in one file; each mount starts from a clean slate.
  // The fetch counter is cleared with it: a later test's strict call count must not see an
  // earlier test's calls.
  fetchMock.mockClear()
  window.location.hash = ''
  window.location.hash = hash
  const wrapper = mount(App)
  await flushPromises()
  mountedApps.push(wrapper)
  return wrapper
}

afterEach(() => {
  // A leaked mount keeps polling on a timer, which bleeds fetch calls into the next test's
  // counts; every mount is torn down here so each test sees only its own requests.
  while (mountedApps.length > 0) {
    mountedApps.pop()?.unmount()
  }
})

describe('App hash routing', () => {
  it('deep-links a run whose identity carries scheme, port, path, query, percent and Unicode', async () => {
    const wrapper = await mountApp(RUN_HASH)

    expect(wrapper.find('[data-test="run-detail"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="run-head"]').text()).toContain('run-1')
    // The drill-in lights the runs tab, not a tab of its own.
    expect(wrapper.find('[data-test="view-tab"][data-tab="runs"]').classes()).toContain('viewtab--on')
    // The mount reads the hash and never rewrites it: the encoded form stays on the address.
    expect(window.location.hash).toBe(RUN_HASH)
    // The decoded identity reaches the API re-encoded whole — the route matched on the raw
    // text, so the %2F separators never became route breaks.
    expect(callsFor(FLOW_URL)).toBe(1)

    wrapper.unmount()
  })

  it('deep-links a runtime whose identity carries the same URL shape', async () => {
    const wrapper = await mountApp(FLEET_HASH)

    expect(wrapper.find('[data-test="runtime-detail"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="view-tab"][data-tab="fleet"]').classes()).toContain('viewtab--on')
    expect(wrapper.find('[data-test="runtime-head"]').text()).toContain('runtime-a2a')
    expect(window.location.hash).toBe(FLEET_HASH)
    expect(callsFor(TRANSITIONS_URL)).toBe(1)

    wrapper.unmount()
  })

  it('writes the encoded identity to the hash when a run of a URL-identity runtime is picked', async () => {
    const wrapper = await mountApp('#runs')

    await wrapper.find('[data-test="run-row"][data-run-id="run-1"]').trigger('click')
    await flushPromises()

    expect(window.location.hash).toBe(RUN_HASH)
    expect(wrapper.find('[data-test="run-detail"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="view-tab"][data-tab="runs"]').classes()).toContain('viewtab--on')
    expect(callsFor(FLOW_URL)).toBe(1)

    wrapper.unmount()
  })

  it('follows back and forward hash changes between the runs table and the run detail', async () => {
    const wrapper = await mountApp(RUN_HASH)
    expect(wrapper.find('[data-test="run-detail"]').exists()).toBe(true)
    const flowCallsBefore = callsFor(FLOW_URL)

    // Back: the hash returns to the runs table; the drill-in closes.
    window.location.hash = '#runs'
    window.dispatchEvent(new Event('hashchange'))
    await flushPromises()
    expect(wrapper.find('[data-test="runs-view"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="run-detail"]').exists()).toBe(false)

    // Forward: the hash returns to the encoded run route; the identity decodes again and the
    // flow is re-fetched with it whole.
    window.location.hash = RUN_HASH
    window.dispatchEvent(new Event('hashchange'))
    await flushPromises()
    expect(wrapper.find('[data-test="run-detail"]').exists()).toBe(true)
    expect(callsFor(FLOW_URL)).toBe(flowCallsBefore + 1)

    wrapper.unmount()
  })

  it('keeps a malformed identity escape verbatim and still opens the run route', async () => {
    // A bad escape in the identity segment must not abort the mount: the raw route still
    // matches, the undecodable segment is kept verbatim, and the drill-in opens degraded
    // (its flow poll fails) instead of snapping to the overview.
    const badEscape = await mountApp('#run/http%3A%2F%2Flocalhost%3A18092%ZZ/run-1')
    expect(badEscape.find('[data-test="run-detail"]').exists()).toBe(true)
    expect(badEscape.find('[data-test="overview-view"]').exists()).toBe(false)
    badEscape.unmount()

    const lonePercent = await mountApp('#run/50%/run-1')
    expect(lonePercent.find('[data-test="run-detail"]').exists()).toBe(true)
    expect(lonePercent.find('[data-test="overview-view"]').exists()).toBe(false)
    lonePercent.unmount()
  })

  it('falls back to the overview on a hash naming no route', async () => {
    const wrapper = await mountApp('#%')

    expect(wrapper.find('[data-test="overview-view"]').exists()).toBe(true)
    expect(wrapper.findAll('[data-test="view-tab"]')).toHaveLength(7)

    wrapper.unmount()
  })
})
