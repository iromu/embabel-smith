/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

// The control room's map component: the nodes and edges the dashboard carries, the three
// drill-down clicks it emits, and the dimming a standing selection applies.

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import ControlRoomTopology from '../components/ControlRoomTopology.vue'
import { agent, runtime } from './fixtures'

function mountTopo(overrides: { selected?: { kind: 'rt'; id: string } | null; activeAgent?: { runtime: string; goal: string } | null } = {}) {
  return mount(ControlRoomTopology, {
    props: {
      agents: [
        agent({ runtime: 'rt-1', goal: 'briefDone', running: 1 }),
        agent({ runtime: 'rt-2', goal: 'topicBrief', reachable: false, failed: 1 }),
      ],
      runtimes: [runtime({ identity: 'rt-1' }), runtime({ identity: 'rt-2', reachable: false })],
      selected: overrides.selected ?? null,
      activeAgent: overrides.activeAgent ?? null,
    },
  })
}

describe('ControlRoomTopology', () => {
  it('draws a node per runtime and goal and an edge per agent', () => {
    const wrapper = mountTopo()

    expect(wrapper.findAll('[data-test="topo-rt-node"]')).toHaveLength(2)
    expect(wrapper.findAll('[data-test="topo-goal-node"]')).toHaveLength(2)
    expect(wrapper.findAll('.cr-topo__edge')).toHaveLength(2)
    // Every edge carries its wide invisible twin for the click.
    expect(wrapper.findAll('.cr-topo__hit')).toHaveLength(2)
    // The edge with a run in flight pours a particle.
    expect(wrapper.findAll('.cr-topo__particle')).toHaveLength(1)

    wrapper.unmount()
  })

  it('emits the three drill-down clicks', async () => {
    const wrapper = mountTopo()

    await wrapper.find('[data-test="topo-goal-node"][data-goal="briefDone"]').trigger('click')
    expect(wrapper.emitted('openGoal')?.[0]).toEqual(['briefDone'])

    await wrapper.find('[data-test="topo-rt-node"][data-id="rt-1"]').trigger('click')
    expect(wrapper.emitted('select')?.[0]).toEqual(['rt', 'rt-1'])

    await wrapper.findAll('.cr-topo__hit')[0].trigger('click')
    expect(wrapper.emitted('openAgent')).toHaveLength(1)

    wrapper.unmount()
  })

  it('opens goals and focuses runtimes from the keyboard', async () => {
    const wrapper = mountTopo()

    const goal = wrapper.find('[data-test="topo-goal-node"][data-goal="briefDone"]')
    expect(goal.attributes('role')).toBe('button')
    await goal.trigger('keydown', { key: 'Enter' })
    expect(wrapper.emitted('openGoal')?.[0]).toEqual(['briefDone'])

    const runtime = wrapper.find('[data-test="topo-rt-node"][data-id="rt-1"]')
    await runtime.trigger('keydown', { key: ' ' })
    expect(wrapper.emitted('select')?.[0]).toEqual(['rt', 'rt-1'])

    wrapper.unmount()
  })

  it('dims the nodes a standing selection does not touch', () => {
    const wrapper = mountTopo({ selected: { kind: 'rt', id: 'rt-1' } })

    const briefDone = wrapper.find('[data-test="topo-goal-node"][data-goal="briefDone"]')
    const topicBrief = wrapper.find('[data-test="topo-goal-node"][data-goal="topicBrief"]')
    expect(briefDone.classes()).not.toContain('cr-topo__node--dim')
    expect(topicBrief.classes()).toContain('cr-topo__node--dim')

    wrapper.unmount()
  })

  it('marks the drilled agent edge blue', () => {
    const wrapper = mountTopo({ activeAgent: { runtime: 'rt-1', goal: 'briefDone' } })

    const selected = wrapper.findAll('.cr-topo__edge--selected')
    expect(selected).toHaveLength(1)

    wrapper.unmount()
  })
})
