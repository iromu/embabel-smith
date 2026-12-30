/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The agents view under jsdom: one row per agent carrying its counts and status dot, the
 * goal and runtime filters narrowing the table, a column header sorting it, and picking an
 * agent emitting it for the runs view to pick up.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import AgentsView from '../views/AgentsView.vue'
import type { AgentView, RuntimeEntry } from '../api/types'
import { agent, dashboard, runtime } from './fixtures'

function mountView(agents: AgentView[] = [agent()], runtimes: RuntimeEntry[] = []) {
  return mount(AgentsView, {
    props: { dashboard: dashboard(agents), runtimes },
  })
}

describe('AgentsView', () => {
  it('renders one row per agent carrying its counts', () => {
    const wrapper = mountView([
      agent({ goal: 'briefDone', running: 2, completed: 3, failed: 1 }),
      agent({ goal: 'sumDone', runtime: 'rt-2' }),
    ])

    const rows = wrapper.findAll('[data-test="agent-row"]')
    expect(rows).toHaveLength(2)
    expect(rows[0]!.find('[data-test="agent-running"]').text()).toBe('2')
    expect(wrapper.find('[data-test="agents-count"]').text()).toBe('2 of 2 agents')
  })

  it('marks an agent with a run in flight pulsing', () => {
    const wrapper = mountView([agent({ running: 1 })])

    expect(wrapper.find('[data-test="agent-dot"]').classes()).toContain('dot--run')
  })

  it('narrows the table by the goal filter', async () => {
    const wrapper = mountView([agent({ goal: 'briefDone' }), agent({ goal: 'sumDone' })])

    await wrapper.find('[data-test="agents-search"]').setValue('sum')

    const rows = wrapper.findAll('[data-test="agent-row"]')
    expect(rows).toHaveLength(1)
    expect(rows[0]!.attributes('data-goal')).toBe('sumDone')
  })

  it('narrows the table by the runtime filter', async () => {
    const wrapper = mountView(
      [agent({ goal: 'briefDone' }), agent({ goal: 'sumDone', runtime: 'rt-2' })],
      [runtime({ identity: 'rt-1' }), runtime({ identity: 'rt-2', runtimeId: 'rt-2' })],
    )

    await wrapper.find('[data-test="agents-runtime"]').setValue('rt-2')

    const rows = wrapper.findAll('[data-test="agent-row"]')
    expect(rows).toHaveLength(1)
    expect(rows[0]!.attributes('data-goal')).toBe('sumDone')
  })

  it('sorts the table by a column when its header is clicked', async () => {
    const wrapper = mountView([agent({ goal: 'sumDone' }), agent({ goal: 'briefDone' })])

    await wrapper.find('[data-test="agents-th"][data-key="goal"]').trigger('click')

    let rows = wrapper.findAll('[data-test="agent-row"]')
    expect(rows.map((row) => row.attributes('data-goal'))).toEqual(['briefDone', 'sumDone'])

    await wrapper.find('[data-test="agents-th"][data-key="goal"]').trigger('click')

    rows = wrapper.findAll('[data-test="agent-row"]')
    expect(rows.map((row) => row.attributes('data-goal'))).toEqual(['sumDone', 'briefDone'])
  })

  it('emits the picked agent when a row is picked', async () => {
    const wrapper = mountView()

    await wrapper.find('[data-test="agent-row"]').trigger('click')

    const emitted = wrapper.emitted('inspect')
    expect(emitted).toHaveLength(1)
    expect((emitted?.[0]?.[0] as { goal: string }).goal).toBe('briefDone')
  })

  it('labels filters and sorts from the keyboard', async () => {
    const wrapper = mountView([agent({ goal: 'sumDone' }), agent({ goal: 'briefDone' })])

    expect(wrapper.find('[data-test="agents-search"]').attributes('aria-label')).toBe('Filter agents by goal')
    expect(wrapper.find('[data-test="agents-runtime"]').attributes('aria-label')).toBe('Filter agents by runtime')
    const header = wrapper.find('[data-test="agents-th"][data-key="goal"]')
    expect(header.attributes('aria-sort')).toBe('none')

    await header.trigger('keydown', { key: 'Enter' })
    expect(header.attributes('aria-sort')).toBe('ascending')
    await header.trigger('keydown', { key: ' ' })
    expect(header.attributes('aria-sort')).toBe('descending')
  })

  it('provides a button action for each agent', async () => {
    const wrapper = mountView()

    const action = wrapper.find('[data-test="agent-open"]')
    expect(action.element.tagName).toBe('BUTTON')
    await action.trigger('click')
    expect(wrapper.emitted('inspect')).toHaveLength(1)
  })

  it('says so when no agent matches the filters', async () => {
    const wrapper = mountView()

    await wrapper.find('[data-test="agents-search"]').setValue('nothing')

    expect(wrapper.find('[data-test="agents-empty"]').text()).toBe('No agents match the filters')
  })
})
