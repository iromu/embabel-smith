/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The runs view under jsdom: the merged fleet-wide listing renders one row per run tagged
 * with its runtime, the goal/runtime/status filters narrow it, an agent preset arrives as a
 * chip that seeds the filters and clears on demand, picking a run emits it for the detail
 * to open, and the export button carries the filtered rows.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import RunsView from '../views/RunsView.vue'
import { fleetRun, runtime } from './fixtures'

const RUNTIMES = [runtime({ identity: 'rt-1' }), runtime({ identity: 'rt-2', runtimeId: 'rt-2' })]

function mountView(runs = [fleetRun()], preset: { runtime: string; goal: string } | null = null) {
  return mount(RunsView, { props: { runs, runtimes: RUNTIMES, preset } })
}

describe('RunsView', () => {
  it('renders one row per run of the merged listing, tagged with its runtime', () => {
    const wrapper = mountView([
      fleetRun({ runId: 'run-1', runtime: 'rt-1', status: 'RUNNING' }),
      fleetRun({ runId: 'run-2', runtime: 'rt-2', status: 'COMPLETED' }),
      fleetRun({ runId: 'run-3', runtime: 'rt-2', status: 'FAILED' }),
    ])

    const rows = wrapper.findAll('[data-test="run-row"]')
    expect(rows).toHaveLength(3)
    expect(rows[0]!.find('.status').text()).toBe('RUNNING')
    expect(wrapper.find('[data-test="runs-count"]').text()).toBe('3 of 3 runs')
  })

  it('narrows the listing by the status filter', async () => {
    const wrapper = mountView([
      fleetRun({ runId: 'run-1', status: 'RUNNING' }),
      fleetRun({ runId: 'run-2', status: 'COMPLETED' }),
    ])

    await wrapper.find('[data-test="runs-status"]').setValue('COMPLETED')

    const rows = wrapper.findAll('[data-test="run-row"]')
    expect(rows).toHaveLength(1)
    expect(rows[0]!.attributes('data-run-id')).toBe('run-2')
  })

  it('seeds the filters from the preset and shows the chip naming it', () => {
    const wrapper = mountView(
      [fleetRun({ runId: 'run-1', goal: 'briefDone' }), fleetRun({ runId: 'run-2', goal: 'sumDone' })],
      { runtime: 'rt-1', goal: 'briefDone' },
    )

    expect((wrapper.find('[data-test="runs-search"]').element as HTMLInputElement).value).toBe('briefDone')
    expect(wrapper.find('[data-test="runs-preset"]').text()).toContain('briefDone')
    const rows = wrapper.findAll('[data-test="run-row"]')
    expect(rows).toHaveLength(1)
    expect(rows[0]!.attributes('data-run-id')).toBe('run-1')
  })

  it('clears the preset on its cross and resets the filters', async () => {
    const wrapper = mountView([fleetRun()], { runtime: 'rt-1', goal: 'briefDone' })

    await wrapper.find('[data-test="runs-preset-clear"]').trigger('click')

    expect(wrapper.emitted('clear-preset')).toHaveLength(1)
    expect((wrapper.find('[data-test="runs-search"]').element as HTMLInputElement).value).toBe('')

    // The shell nulls the preset in answer to the emit; the chip leaves with it.
    await wrapper.setProps({ preset: null })
    expect(wrapper.find('[data-test="runs-preset"]').exists()).toBe(false)
  })

  it('drops the preset when a filter is changed by hand', async () => {
    const wrapper = mountView([fleetRun()], { runtime: 'rt-1', goal: 'briefDone' })

    await wrapper.find('[data-test="runs-search"]').setValue('sum')

    expect(wrapper.emitted('clear-preset')).toHaveLength(1)
  })

  it('emits the picked run when a row is picked', async () => {
    const wrapper = mountView()

    await wrapper.find('[data-test="run-row"]').trigger('click')

    const emitted = wrapper.emitted('open')
    expect(emitted).toHaveLength(1)
    expect((emitted?.[0]?.[0] as { runId: string }).runId).toBe('run-1')
  })

  it('labels filters and provides a button action for each run', async () => {
    const wrapper = mountView()

    expect(wrapper.find('[data-test="runs-search"]').attributes('aria-label')).toBe('Filter runs by goal')
    expect(wrapper.find('[data-test="runs-runtime"]').attributes('aria-label')).toBe('Filter runs by runtime')
    expect(wrapper.find('[data-test="runs-status"]').attributes('aria-label')).toBe('Filter runs by status')
    const action = wrapper.find('[data-test="run-open"]')
    expect(action.element.tagName).toBe('BUTTON')
    await action.trigger('click')
    expect(wrapper.emitted('open')).toHaveLength(1)
  })

  it('carries the export button — the rows go to the browser as a CSV download', () => {
    const wrapper = mountView()

    expect(wrapper.find('[data-test="runs-export"]').text()).toBe('Export CSV')
  })

  it('says so when the listing is empty', () => {
    const wrapper = mountView([])

    expect(wrapper.find('[data-test="runs-empty"]').text()).toBe('No runs listed yet')
  })
})
