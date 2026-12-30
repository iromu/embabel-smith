/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The fleet view under jsdom: the topology rides above the registry, one card per runtime
 * carrying how it got here, whether it answers and what it serves as chips, picking a goal
 * in the topology re-emits the agent for the runs view to pick up, and picking a card
 * re-emits the runtime identity for the drill-in.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import FleetView from '../views/FleetView.vue'
import { agent, dashboard, runtime } from './fixtures'

function mountView(runtimes = [runtime()], agents = [agent()]) {
  return mount(FleetView, {
    props: { runtimes, dashboard: dashboard(agents) },
  })
}

describe('FleetView', () => {
  it('draws the topology above the registry cards', () => {
    const wrapper = mountView()

    expect(wrapper.find('[data-test="agent-topology"]').exists()).toBe(true)
    expect(wrapper.findAll('[data-test="regcard"]')).toHaveLength(1)
  })

  it('carries the runtime inventory as chips', () => {
    const wrapper = mountView([
      runtime({
        inventory: {
          name: 'rt-1',
          goals: ['briefDone', 'sumDone'],
          actions: [],
          models: ['gpt-4o'],
          toolGroups: ['math'],
          skills: [],
        },
      }),
    ])

    const card = wrapper.find('[data-test="regcard"]')
    expect(card.findAll('.chip--goals').map((chip) => chip.text())).toEqual(['briefDone', 'sumDone'])
    expect(card.findAll('.chip--models')).toHaveLength(1)
    expect(card.findAll('.chipgroup__none')).toHaveLength(2)
  })

  it('marks an unreachable runtime on its card', () => {
    const wrapper = mountView([runtime({ reachable: false })])

    expect(wrapper.find('[data-test="regcard-reach"]').text()).toBe('unreachable')
    expect(wrapper.find('[data-test="regcard-dot"]').classes()).toContain('dot--down')
  })

  it('re-emits the picked agent from the topology', async () => {
    const wrapper = mountView([runtime()], [agent({ goal: 'briefDone', running: 1 })])

    await wrapper.find('[data-test="topology-goal"]').trigger('click')

    const emitted = wrapper.emitted('inspect')
    expect(emitted).toHaveLength(1)
    expect((emitted?.[0]?.[0] as { goal: string }).goal).toBe('briefDone')
  })

  it('re-emits the runtime identity from the picked registry card', async () => {
    const wrapper = mountView([runtime({ identity: 'rt-3' })])

    expect(wrapper.find('[data-test="regcard-open"]').element.tagName).toBe('BUTTON')
    await wrapper.find('[data-test="regcard"][data-identity="rt-3"]').trigger('click')

    const emitted = wrapper.emitted('open-runtime')
    expect(emitted).toHaveLength(1)
    expect(emitted?.[0]).toEqual(['rt-3'])
  })

  it('marks the registry card of the focused runtime', () => {
    const wrapper = mount(FleetView, {
      props: {
        runtimes: [runtime({ identity: 'rt-1' }), runtime({ identity: 'rt-2' })],
        dashboard: dashboard([]),
        focused: 'rt-2',
      },
    })

    expect(wrapper.find('[data-test="regcard"][data-identity="rt-2"]').classes()).toContain('regcard--focused')
    expect(wrapper.find('[data-test="regcard"][data-identity="rt-1"]').classes()).not.toContain('regcard--focused')
  })
})
