// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it } from 'vitest'
import { QSelect, QSlider, Quasar } from 'quasar'
import { nextTick } from 'vue'

import FlowInspector from '../components/FlowInspector.vue'
import { edges, nodes, state } from '../composables/useWorkspace'
import { link } from '../workspace/model'
import type { NodeData, EmbabelSmithEdge, EmbabelSmithNode } from '../workspace/model'

function node(id: string, kind: NodeData['kind'], title: string, over: Partial<NodeData> = {}): EmbabelSmithNode {
  const data: NodeData = {
    kind,
    title,
    desc: '',
    meta: [],
    in: [],
    out: [],
    fields: [],
    state: 'idle',
    prog: 0,
    chips: [],
    ...over,
  }
  return { id, type: 'embabel-smith', position: { x: 0, y: 0 }, data }
}

/**
 * A two-step agent the way a loaded multi-agent-spec draws it: the agent's PLAN edges name its steps,
 * and the steps' handles carry the type names the graph wires through.
 */
function surveyAgentGraph(): void {
  nodes.value.push(
    node('agent:survey', 'agent', 'survey', { out: [{ id: 'out:plan', label: 'plan', kind: 'PLAN' }] }),
    node('step:survey:locate', 'step', 'locate', {
      in: [{ id: 'in:plan', label: 'plan', kind: 'PLAN' }],
      out: [{ id: 'out:RepoMap', label: 'RepoMap', kind: 'TYPE' }],
    }),
    node('step:survey:patch', 'step', 'patch', {
      in: [{ id: 'in:plan', label: 'plan', kind: 'PLAN' }, { id: 'in:RepoMap', label: 'RepoMap', kind: 'TYPE' }],
      out: [{ id: 'out:ChangeSet', label: 'ChangeSet', kind: 'TYPE' }],
    }),
  )
  edges.value.push(
    link('agent:survey', 'out:plan', 'step:survey:locate', 'in:plan', 'PLAN', true),
    link('agent:survey', 'out:plan', 'step:survey:patch', 'in:plan', 'PLAN', true),
    link('type:RepoMap', 'out:RepoMap', 'step:survey:patch', 'in:RepoMap', 'TYPE'),
  )
}

function mountInspector() {
  return mount(FlowInspector, { global: { plugins: [Quasar] } })
}

beforeEach(() => {
  nodes.value.splice(0, nodes.value.length)
  edges.value.splice(0, edges.value.length)
  state.agent = ''
  state.running = false
  state.selected = null
})

describe('flow inspector', () => {
  it('names the plan for an agent as step names, not node ids', () => {
    surveyAgentGraph()
    state.selected = 'agent:survey'
    const wrapper = mountInspector()

    expect(wrapper.text()).toContain('locate → patch')
    expect(wrapper.text()).not.toContain('step:survey:locate')
  })

  it('names the node behind each port rather than leaving the port blank', () => {
    surveyAgentGraph()
    state.selected = 'step:survey:patch'
    const wiring = mountInspector()
      .findAll('.kv--link')
      .map((row) => row.text())
      .join(' ')

    expect(wiring).toContain('RepoMap')
    expect(wiring).not.toContain('type:RepoMap')
  })

  it('pins the selected agent and asks for the run when its Run button is used', async () => {
    nodes.value.push(node('agent:survey', 'agent', 'survey'), node('agent:change', 'agent', 'change'))
    state.selected = 'agent:change'
    state.agent = 'survey'
    const wrapper = mountInspector()

    await wrapper.find('button.cbtn--go').trigger('click')

    expect(state.agent).toBe('change')
    expect(wrapper.emitted('run')).toHaveLength(1)
  })

  it('writes the planner chosen on the agent node onto its field', async () => {
    nodes.value.push(
      node('agent:survey', 'agent', 'survey', {
        fields: [{ key: 'planner', label: 'planner', kind: 'select', options: ['GOAP', 'UTILITY', 'HYBRID', 'SUPERVISOR'], value: 'GOAP' }],
      }),
    )
    state.selected = 'agent:survey'
    const wrapper = mountInspector()
    const select = wrapper.findComponent(QSelect)
    // The select displays the planner the node carries.
    expect(select.props('modelValue')).toBe('GOAP')
    // Choosing a planner emits it; the inspector lands it on the node's field — the edit the save
    // later carries into the spec. The camelCase name is what QSelect's v-model actually emits.
    select.vm.$emit('update:modelValue', 'UTILITY')
    await nextTick()
    expect(nodes.value[0].data.fields[0].value).toBe('UTILITY')
  })

  function tempStep(value: string | boolean | undefined): void {
    nodes.value.push(
      node('step:gather', 'step', 'gather', {
        fields: [{ key: 'temperature', label: 'temperature', kind: 'slider', value }],
      }),
    )
    state.selected = 'step:gather'
  }

  it('writes the temperature the slider moves to onto the step field', async () => {
    tempStep('0.4')
    const wrapper = mountInspector()
    wrapper.findComponent(QSlider).vm.$emit('update:modelValue', 0.45)
    await nextTick()
    expect(nodes.value[0].data.fields[0].value).toBe('0.45')
    expect(state.dirty).toBe(true)
  })

  it('shows the guidance band the current temperature falls in', async () => {
    tempStep('0.2')
    let wrapper = mountInspector()
    expect(wrapper.text()).toContain('extraction, classification, rigid formatting')
    expect(wrapper.findComponent(QSlider).props('modelValue')).toBe(0.2)

    nodes.value.splice(0, nodes.value.length)
    tempStep('0.8')
    wrapper = mountInspector()
    expect(wrapper.text()).toContain('everyday chat, drafting, and balanced brainstorming')

    nodes.value.splice(0, nodes.value.length)
    tempStep('1.5')
    wrapper = mountInspector()
    expect(wrapper.text()).toContain('experimental creative writing or divergent ideation')
  })

  it('marks an unset temperature as the deployment default, not a pinned value', () => {
    tempStep(undefined)
    const wrapper = mountInspector()
    expect(wrapper.text()).toContain('default')
    expect(wrapper.text()).toContain('Not set')
    // The clear button only appears once a value is pinned.
    expect(wrapper.find('button[aria-label="Clear temperature"]').exists()).toBe(false)
  })

  it('clears a pinned temperature back to the deployment default', async () => {
    tempStep('0.9')
    const wrapper = mountInspector()
    await wrapper.find('button[aria-label="Clear temperature"]').trigger('click')
    expect(nodes.value[0].data.fields[0].value).toBe('')
  })

  it('moves the agent node planner badge when the planner field is edited', async () => {
    nodes.value.push(
      node('agent:survey', 'agent', 'survey', {
        chips: ['GOAP'],
        fields: [{ key: 'planner', label: 'planner', kind: 'select', options: ['GOAP', 'UTILITY', 'HYBRID', 'SUPERVISOR'], value: 'GOAP' }],
      }),
    )
    state.selected = 'agent:survey'
    const wrapper = mountInspector()
    wrapper.findComponent(QSelect).vm.$emit('update:modelValue', 'UTILITY')
    await nextTick()
    // The badge on the canvas node follows the field, so the edit is visible on the node itself.
    expect(nodes.value[0].data.chips).toEqual(['UTILITY'])
  })
})
