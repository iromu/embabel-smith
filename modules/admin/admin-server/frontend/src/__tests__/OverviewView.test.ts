/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The overview under jsdom: registered runtimes appear as status cards before the fleet's
 * health tiles and charts, each card counting the runs its agents carry in flight, and a
 * picked card opens the fleet view.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import OverviewView from '../views/OverviewView.vue'
import { agent, dashboard, metrics, runtime } from './fixtures'

function mountView(runtimes = [runtime()], agents = [agent()]) {
  return mount(OverviewView, {
    props: { metrics: metrics(), runtimes, dashboard: dashboard(agents) },
  })
}

describe('OverviewView', () => {
  it('shows the runtime status cards above the fleet metrics', () => {
    const wrapper = mountView()

    expect(wrapper.find('[data-test="metrics-tiles"]').exists()).toBe(true)
    expect(wrapper.findAll('[data-test="rtcard"]')).toHaveLength(1)
    const runtimeCards = wrapper.find('[data-test="runtime-cards"]').element
    const metrics = wrapper.find('[data-test="fleet-metrics"]').element
    expect(runtimeCards.compareDocumentPosition(metrics) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  it('counts the runs in flight per runtime card', () => {
    const wrapper = mountView([runtime({ identity: 'rt-1' })], [
      agent({ runtime: 'rt-1', running: 2 }),
      agent({ runtime: 'rt-1', running: 1 }),
    ])

    expect(wrapper.find('[data-test="rtcard-active"]').text()).toBe('3 active')
    expect(wrapper.find('[data-test="rtcard-active"]').classes()).toContain('rtcard__active--on')
  })

  it('marks an unreachable runtime down on its card', () => {
    const wrapper = mountView([runtime({ reachable: false })])

    expect(wrapper.find('[data-test="rtcard-dot"]').classes()).toContain('dot--down')
  })

  it('emits open-fleet with the identity of the picked card', async () => {
    const wrapper = mountView([runtime({ identity: 'rt-2' })])

    await wrapper.find('[data-test="rtcard"]').trigger('click')

    const emitted = wrapper.emitted('open-fleet')
    expect(emitted).toHaveLength(1)
    expect(emitted?.[0]?.[0]).toBe('rt-2')
  })

  it('says so when no runtime is registered', () => {
    const wrapper = mountView([])

    expect(wrapper.find('[data-test="overview-empty"]').exists()).toBe(true)
  })
})
