// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it } from 'vitest'
import { Quasar } from 'quasar'

import FlowInspector from '../components/FlowInspector.vue'
import { state } from '../composables/useWorkspace'

function mountInspector() {
  return mount(FlowInspector, { global: { plugins: [Quasar] } })
}

beforeEach(() => {
  state.agent = 'change'
  state.running = false
  state.selected = 'agent:change'
})

describe('flow inspector', () => {
  it('names the plan for an agent as step names, not node ids', () => {
    const wrapper = mountInspector()

    expect(wrapper.text()).toContain('locate → patch')
    expect(wrapper.text()).not.toContain('step:locate')
  })

  it('names the node behind each port rather than leaving the port blank', () => {
    state.selected = 'step:patch'
    const wiring = mountInspector()
      .findAll('.kv--link')
      .map((row) => row.text())
      .join(' ')

    expect(wiring).toContain('UserInput')
    expect(wiring).not.toContain('type:UserInput')
  })

  it('pins the selected agent and asks for the run when its Run button is used', async () => {
    state.agent = 'survey'
    const wrapper = mountInspector()

    await wrapper.find('button.cbtn--go').trigger('click')

    expect(state.agent).toBe('change')
    expect(wrapper.emitted('run')).toHaveLength(1)
  })
})
