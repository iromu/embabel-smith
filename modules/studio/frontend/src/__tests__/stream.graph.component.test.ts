// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { flushPromises, mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'

import StreamGraph from '../components/StreamGraph.vue'
import { draftToGraph } from '../build/streamGraph'
import { extractDrafts } from '../build/streamDraft'

// jsdom has no ResizeObserver; Vue Flow needs it to render.
vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

// A two-step spec wired through a domain type, and a two-member spec handing off through one.
const SPEC = JSON.stringify({
  manifest: { name: 'greeting_agent', version: '1.0.0' },
  goal: { stepType: 'goal', name: 'produce_greeting', outputTypeName: 'GreetingMessage', export: true },
  steps: [
    {
      stepType: 'action',
      name: 'read',
      description: 'Reads the input.',
      inputTypeNames: ['UserInput'],
      outputTypeName: 'Request',
    },
    {
      stepType: 'action',
      name: 'compose',
      description: 'Composes the greeting.',
      inputTypeNames: ['Request'],
      outputTypeName: 'GreetingMessage',
      toolGroups: ['chat'],
    },
  ],
})

const MULTI_AGENT_SPEC = JSON.stringify({
  process: 'greeting_flow',
  agents: [
    {
      manifest: { name: 'greeter', version: '1.0.0' },
      goal: { stepType: 'goal', name: 'deliver', outputTypeName: 'GreetingMessage', export: true },
      steps: [
        {
          stepType: 'action',
          name: 'compose',
          description: 'Composes.',
          inputTypeNames: ['UserInput'],
          outputTypeName: 'GreetingMessage',
        },
      ],
    },
    {
      manifest: { name: 'reviewer', version: '1.0.0' },
      goal: { stepType: 'goal', name: 'approve', outputTypeName: 'String', export: true },
      steps: [
        {
          stepType: 'action',
          name: 'review',
          description: 'Reviews.',
          inputTypeNames: ['GreetingMessage'],
          outputTypeName: 'String',
        },
      ],
    },
  ],
})

// A spec mid-write: the manifest, the goal and the first step have closed; the second step's name
// has closed and it is filling in — the piece in flight, the one the views pulse.
const WRITING_PARTIAL =
  '{"manifest":{"name":"greeting_agent","version":"1.0.0"},"goal":{"stepType":"goal","name":"produce_greeting","outputTypeName":"GreetingMessage","export":true},"steps":[{"stepType":"action","name":"read","description":"Reads.","inputTypeNames":["UserInput"],"outputTypeName":"Request"},{"stepType":"action","name":"compose","description":"Composes the greeting."';

describe('draftToGraph', () => {
  it('draws a spec the way the canvas draws it: agent, steps, entry, types and goal', () => {
    const graph = draftToGraph(extractDrafts(SPEC)[0])
    const kinds = graph.nodes.map((n) => n.data.kind)
    expect(kinds.filter((k) => k === 'agent')).toHaveLength(1)
    expect(kinds.filter((k) => k === 'step')).toHaveLength(2)
    // UserInput is consumed and never produced — the canvas draws it as the entry point.
    expect(graph.nodes.some((n) => n.data.kind === 'entry' && n.data.title === 'UserInput')).toBe(true)
    expect(graph.nodes.some((n) => n.data.kind === 'type' && n.data.title === 'Request')).toBe(true)
    expect(graph.nodes.some((n) => n.data.kind === 'goal')).toBe(true)
    // The agent plans both steps (the dashed PLAN edges); the types wire read → compose → goal.
    expect(graph.edges.filter((e) => e.dashed)).toHaveLength(2)
    expect(graph.edges.filter((e) => !e.dashed)).toHaveLength(5)
    // The dagre layout places the nodes; none is left at the origin the builders start from.
    expect(graph.nodes.some((n) => n.position.x !== 0 || n.position.y !== 0)).toBe(true)
  })

  it('draws a multi-agent-spec with its members and their shared hand-off type', () => {
    const graph = draftToGraph(extractDrafts(MULTI_AGENT_SPEC)[0])
    const agents = graph.nodes.filter((n) => n.data.kind === 'agent').map((n) => n.data.title)
    expect(agents).toEqual(['greeter', 'reviewer'])
    // GreetingMessage crosses the member boundary — the canvas draws it as one shared node.
    expect(graph.nodes.filter((n) => n.data.kind === 'type' && n.data.title === 'GreetingMessage')).toHaveLength(1)
    expect(graph.nodes.filter((n) => n.data.kind === 'goal')).toHaveLength(2)
    // Each member's agent plans its own step; the hand-off wires compose → GreetingMessage → review.
    expect(graph.edges.filter((e) => e.dashed)).toHaveLength(2)
  })
})

describe('StreamGraph', () => {
  it('draws each draft as the canvas would, with the node cards and the edges between them', async () => {
    const wrapper = mount(StreamGraph, { props: { drafts: extractDrafts(SPEC) } })
    await flushPromises()
    // agent + read + compose + the UserInput entry + the Request and GreetingMessage types + the goal.
    expect(wrapper.findAll('.vue-flow__node')).toHaveLength(7)
    expect(wrapper.findAll('.vue-flow__edge')).toHaveLength(7)
    expect(wrapper.text()).toContain('greeting_agent')
    expect(wrapper.text()).toContain('read')
    expect(wrapper.text()).toContain('compose')
    expect(wrapper.text()).toContain('produce_greeting')
  })

  it('marks the draft still being written and draws the piece in flight as it fills in', async () => {
    const drafts = extractDrafts(WRITING_PARTIAL)
    expect(drafts[0].complete).toBe(false)
    const wrapper = mount(StreamGraph, { props: { drafts } })
    await flushPromises()
    expect(wrapper.text()).toContain('writing…')
    expect(wrapper.text()).toContain('read')
    // The second step is being written: its name has closed, so it is drawn and filling in.
    expect(wrapper.text()).toContain('compose')
  })

  it('pulses only the node the model is writing and leaves the settled nodes resting', async () => {
    const wrapper = mount(StreamGraph, { props: { drafts: extractDrafts(WRITING_PARTIAL) } })
    await flushPromises()
    // Only the in-flight step's card pulses; the agent, the settled step, the types and the goal rest.
    const pulsing = wrapper.findAll('.node--writing')
    expect(pulsing).toHaveLength(1)
    expect(pulsing[0].text()).toContain('compose')
  })

  it('settles the pulse when the document closes under the open view', async () => {
    const wrapper = mount(StreamGraph, { props: { drafts: extractDrafts(WRITING_PARTIAL) } })
    await flushPromises()
    expect(wrapper.findAll('.node--writing')).toHaveLength(1)
    // The document closes under the open view: every piece has settled, so no card pulses.
    await wrapper.setProps({ drafts: extractDrafts(SPEC) })
    await flushPromises()
    expect(wrapper.findAll('.node--writing')).toHaveLength(0)
  })

  it('rests the pulse when the build lands while a piece is still open', async () => {
    const wrapper = mount(StreamGraph, { props: { drafts: extractDrafts(WRITING_PARTIAL), writing: true } })
    await flushPromises()
    expect(wrapper.findAll('.node--writing')).toHaveLength(1)
    // The build lands with the piece still open: the model has stopped writing, so the pulse rests.
    await wrapper.setProps({ writing: false })
    await flushPromises()
    expect(wrapper.findAll('.node--writing')).toHaveLength(0)
  })

  it('pulses the step the refine phase is rewriting even after the document has settled', async () => {
    // The spec is whole — no piece is in flight — but refine is rewriting 'compose's prompt, so
    // its card pulses while the build streams the new prompt.
    const wrapper = mount(StreamGraph, { props: { drafts: extractDrafts(SPEC), rewritingStep: 'compose' } })
    await flushPromises()
    const pulsing = wrapper.findAll('.node--writing')
    expect(pulsing).toHaveLength(1)
    expect(pulsing[0].text()).toContain('compose')
  })

  it('rests the rewrite pulse when the build lands', async () => {
    const wrapper = mount(StreamGraph, {
      props: { drafts: extractDrafts(SPEC), rewritingStep: 'compose', writing: true },
    })
    await flushPromises()
    expect(wrapper.findAll('.node--writing')).toHaveLength(1)
    // The build lands: refine has stopped, so the rewrite pulse rests even though the step is named.
    await wrapper.setProps({ writing: false })
    await flushPromises()
    expect(wrapper.findAll('.node--writing')).toHaveLength(0)
  })

  it('says so while the model has written nothing readable', () => {
    const wrapper = mount(StreamGraph, { props: { drafts: [] } })
    expect(wrapper.text()).toContain('The model is writing')
    expect(wrapper.find('.vue-flow__node').exists()).toBe(false)
  })
})
