/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The runtime drill-in under jsdom: the head carries the runtime name, its reach and its
 * address, the reachability transitions list shows the newest flip first, the serves section
 * chips the inventory, picking a run row opens the run, and the back link returns home.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import RuntimeDetailView from '../views/RuntimeDetailView.vue'
import type { FleetRun, ReachabilityTransition, RuntimeEntry } from '../api/types'
import { fleetRun, reachTransition, runtime } from './fixtures'

function mountView(
  entry: RuntimeEntry | null = runtime(),
  runs: FleetRun[] = [fleetRun()],
  transitions: ReachabilityTransition[] = [reachTransition()],
) {
  return mount(RuntimeDetailView, { props: { entry, runs, transitions } })
}

describe('RuntimeDetailView', () => {
  it('heads the drill-in with the runtime name, its reach and its address', () => {
    const wrapper = mountView(runtime({ runtimeId: 'runtime-a2a', reachable: true }))

    expect(wrapper.find('[data-test="runtime-head"]').text()).toContain('runtime-a2a')
    expect(wrapper.find('[data-test="runtime-reach"]').text()).toBe('reachable')
    expect(wrapper.find('[data-test="runtime-url"]').text()).toContain('localhost:18092')
  })

  it('shows a push-only runtime without an address', () => {
    const wrapper = mountView(runtime({ url: null }))

    expect(wrapper.find('[data-test="runtime-url"]').text()).toBe('push-only')
  })

  it('lists the reachability transitions with the newest flip first', () => {
    const wrapper = mountView(runtime(), [fleetRun()], [
      reachTransition({ reachable: true, at: '2026-12-21T10:00:00Z' }),
      reachTransition({ reachable: false, at: '2026-12-21T10:05:00Z' }),
    ])

    const rows = wrapper.findAll('[data-test="runtime-transitions"] .rt-transition')
    expect(rows).toHaveLength(2)
    expect(rows[0]!.text()).toContain('down')
    expect(rows[1]!.text()).toContain('up')
  })

  it('says so when no transition was recorded yet', () => {
    const wrapper = mountView(runtime(), [fleetRun()], [])

    expect(wrapper.find('[data-test="runtime-transitions-empty"]').exists()).toBe(true)
  })

  it('chips what the runtime serves', () => {
    const wrapper = mountView()

    expect(wrapper.text()).toContain('briefDone')
    expect(wrapper.find('.chip--goals').exists()).toBe(true)
  })

  it('emits open with the picked run', async () => {
    const run = fleetRun({ runId: 'run-7' })
    const wrapper = mountView(runtime(), [run])

    await wrapper.find('[data-test="runtime-run-row"][data-run-id="run-7"]').trigger('click')

    const emitted = wrapper.emitted('open')
    expect(emitted).toHaveLength(1)
    expect(emitted?.[0]).toEqual([run])
  })

  it('provides a button action for each listed run', async () => {
    const run = fleetRun({ runId: 'run-8' })
    const wrapper = mountView(runtime(), [run])

    const action = wrapper.find('[data-test="runtime-run-open"]')
    expect(action.element.tagName).toBe('BUTTON')
    await action.trigger('click')
    expect(wrapper.emitted('open')?.[0]).toEqual([run])
  })

  it('emits back from the back link', async () => {
    const wrapper = mountView()

    await wrapper.find('[data-test="runtime-back"]').trigger('click')

    expect(wrapper.emitted('back')).toHaveLength(1)
  })

  it('says so when the runtime left the registry mid-drill', () => {
    const wrapper = mountView(null)

    expect(wrapper.find('[data-test="runtime-gone"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="runtime-back"]').exists()).toBe(true)
  })
})
