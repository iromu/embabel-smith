/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The agent topology under jsdom: the runtimes and the goals they serve each get their node,
 * the edge pouring into a goal with a run in flight is animated, an unreachable runtime keeps
 * its node marked down, and picking a goal emits the agent the dashboard carries for it.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import AgentTopology from '../components/AgentTopology.vue'
import type { AgentView, DashboardView, RuntimeEntry } from '../api/types'

function runtime(overrides: Partial<RuntimeEntry> = {}): RuntimeEntry {
  return {
    identity: 'rt-1',
    runtimeId: 'rt-1',
    url: 'http://localhost:9999',
    registeredVia: ['MANUAL'],
    reachable: true,
    probedAt: new Date().toISOString(),
    inventory: null,
    pushedRuns: [],
    pushedAt: null,
    ...overrides,
  }
}

function agent(overrides: Partial<AgentView> = {}): AgentView {
  return {
    runtime: 'rt-1',
    goal: 'briefDone',
    reachable: true,
    running: 0,
    completed: 0,
    failed: 0,
    lastRunAt: null,
    lastRunId: null,
    ...overrides,
  }
}

function dashboard(agents: AgentView[]): DashboardView {
  return {
    agents,
    runtimesUp: 1,
    runtimesTotal: 1,
    activeRuns: agents.reduce((sum, a) => sum + a.running, 0),
    asOf: new Date().toISOString(),
  }
}

describe('AgentTopology', () => {
  it('shows the empty state without fleet data', () => {
    const wrapper = mount(AgentTopology, { props: { dashboard: null, runtimes: [] } })

    expect(wrapper.find('[data-test="topology-empty"]').exists()).toBe(true)
  })

  it('draws a node per runtime and per distinct goal', () => {
    const wrapper = mount(AgentTopology, {
      props: {
        dashboard: dashboard([agent({ goal: 'briefDone' }), agent({ goal: 'sumDone' })]),
        runtimes: [runtime(), runtime({ identity: 'rt-2' })],
      },
    })

    expect(wrapper.findAll('.topology__rt')).toHaveLength(2)
    const goals = wrapper.findAll('[data-test="topology-goal"]')
    expect(goals).toHaveLength(2)
    expect(goals.map((goal) => goal.attributes('data-goal'))).toEqual(['briefDone', 'sumDone'])
  })

  it('animates the edge pouring into a goal with a run in flight', () => {
    const wrapper = mount(AgentTopology, {
      props: {
        dashboard: dashboard([agent({ running: 1 }), agent({ goal: 'sumDone' })]),
        runtimes: [runtime()],
      },
    })

    const edges = wrapper.findAll('.topology__edge')
    expect(edges.some((edge) => edge.classes().includes('topology__edge--flow'))).toBe(true)
  })

  it('marks the edges of an unreachable runtime dead but keeps its node', () => {
    const wrapper = mount(AgentTopology, {
      props: {
        dashboard: dashboard([agent()]),
        runtimes: [runtime({ reachable: false })],
      },
    })

    expect(wrapper.find('.topology__rt--down').exists()).toBe(true)
    const edges = wrapper.findAll('.topology__edge')
    expect(edges).toHaveLength(1)
    expect(edges[0]!.classes()).toContain('topology__edge--dead')
  })

  it('opens a goal from the keyboard', async () => {
    const wrapper = mount(AgentTopology, {
      props: { dashboard: dashboard([agent()]), runtimes: [runtime()] },
    })

    const goal = wrapper.find('[data-test="topology-goal"]')
    expect(goal.attributes('role')).toBe('button')
    await goal.trigger('keydown', { key: 'Enter' })
    expect(wrapper.emitted('select')).toHaveLength(1)
  })

  it('emits the agent the dashboard carries for the picked goal, preferring one in flight', async () => {
    const wrapper = mount(AgentTopology, {
      props: {
        dashboard: dashboard([agent({ goal: 'briefDone', running: 0 }), agent({ goal: 'briefDone', runtime: 'rt-2', running: 2 })]),
        runtimes: [runtime(), runtime({ identity: 'rt-2' })],
      },
    })

    await wrapper.find('[data-test="topology-goal"][data-goal="briefDone"]').trigger('click')

    const emitted = wrapper.emitted('select')
    expect(emitted).toHaveLength(1)
    expect((emitted?.[0]?.[0] as AgentView).runtime).toBe('rt-2')
  })
})
