// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

// The entry node's text box: the card renders it, what is typed into it is the run request, and the
// card itself stays put while the caret moves inside the box.
import { mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it } from 'vitest'

import FlowNodeCard from '../components/FlowNodeCard.vue'
import type { ComposeAgentSpec } from '../compose/model'
import { specToGraph } from '../workspace/graph'
import { state } from '../composables/useWorkspace'

const SPEC: ComposeAgentSpec = {
  manifest: { name: 'reporter', version: '1.0.0' },
  goal: { stepType: 'goal', name: 'reporter', description: '', outputTypeName: 'Report', export: true },
  steps: [
    {
      stepType: 'action',
      name: 'gather',
      description: '',
      inputTypeNames: ['UserInput'],
      outputTypeName: 'Report',
      prompt: '',
      toolGroups: [],
    },
  ],
  types: [{ name: 'Report', description: '' }],
}

function entryData() {
  const node = specToGraph(SPEC).nodes.find((n) => n.id === 'type:UserInput')
  if (!node) throw new Error('the spec drew no entry node')
  return node.data
}

// Vue Flow's Handle reads its node's dimensions from the flow's store, so the card is mounted with
// the handles stubbed out — this test is about the text box, not the ports.
const mountCard = (data: ReturnType<typeof entryData>) =>
  mount(FlowNodeCard, { props: { data }, global: { stubs: { Handle: true } } })

beforeEach(() => {
  state.request = ''
  state.dirty = false
})

describe('the entry node card', () => {
  it('renders the request text box on the card itself, not only in the inspector', () => {
    const wrapper = mountCard(entryData())

    const box = wrapper.find('textarea')
    expect(box.exists()).toBe(true)
    expect(box.attributes('placeholder')).toBe('user input')
    expect(box.element.value).toBe('')
  })

  it('writes what is typed into the request the run queue sends', async () => {
    const wrapper = mountCard(entryData())

    await wrapper.find('textarea').setValue('write a haiku about the tide')

    expect(state.request).toBe('write a haiku about the tide')
    expect(state.dirty).toBe(true)
  })

  it('shows what the request already holds when the card is drawn', () => {
    state.request = 'an earlier task'
    const wrapper = mountCard(entryData())

    expect(wrapper.find('textarea').element.value).toBe('an earlier task')
  })

  it('keeps the card out of the drag while the caret is in the box', () => {
    const wrapper = mountCard(entryData())

    expect(wrapper.find('.node__edit').classes()).toContain('nodrag')
  })
})
