/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The signals view under jsdom: the fleet's failure signals in one table with their kind,
 * the detail that names them and the tier a refusal was blocked by; an empty window says so.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import SignalsView from '../views/SignalsView.vue'
import { signal } from './fixtures'

function mountView(signals = [signal()]) {
  return mount(SignalsView, { props: { signals } })
}

describe('SignalsView', () => {
  it('lists the failure signals with their kind and tier', () => {
    const wrapper = mountView([
      signal({ runId: 'run-9', kind: 'TIER_REFUSAL', tier: 'standard', goal: 'sumDone' }),
    ])

    const row = wrapper.find('[data-test="signal-row"]')
    expect(row.exists()).toBe(true)
    expect(row.text()).toContain('run-9')
    expect(row.text()).toContain('Tier refusal')
    expect(row.text()).toContain('standard')
    expect(row.find('.sigkind--tier_refusal').exists()).toBe(true)
  })

  it('says so when the fleet carries no signals', () => {
    const wrapper = mountView([])

    expect(wrapper.find('[data-test="signals-empty"]').exists()).toBe(true)
  })

  it('provides a button action for each signal', async () => {
    const wrapper = mountView([signal({ runtime: 'rt-2', runId: 'run-5' })])

    const action = wrapper.find('[data-test="signal-open"]')
    expect(action.element.tagName).toBe('BUTTON')
    await action.trigger('click')
    expect(wrapper.emitted('open')?.[0]).toEqual(['rt-2', 'run-5'])
  })

  it('emits open with the runtime and run id of the picked row', async () => {
    const wrapper = mountView([signal({ runtime: 'rt-2', runId: 'run-5' })])

    await wrapper.find('[data-test="signal-row"]').trigger('click')

    const emitted = wrapper.emitted('open')
    expect(emitted).toHaveLength(1)
    expect(emitted?.[0]).toEqual(['rt-2', 'run-5'])
  })
})
