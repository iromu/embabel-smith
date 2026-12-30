// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import StreamFlow from '../components/StreamFlow.vue'
import type { Draft } from '../build/streamDraft'

const SPEC_DRAFT: Draft = {
  kind: 'spec',
  name: 'greeting_agent',
  agents: [
    {
      name: 'greeting_agent',
      steps: [{ name: 'compose_greeting', description: 'Composes the greeting.', outputTypeName: 'GreetingMessage' }],
      goal: { name: 'produce_greeting', outputTypeName: 'GreetingMessage' },
    },
  ],
  complete: true,
}

// The same spec with a second step the model is writing right now — the one piece in flight.
const WRITING_DRAFT: Draft = {
  kind: 'spec',
  name: 'greeting_agent',
  agents: [
    {
      name: 'greeting_agent',
      steps: [
        { name: 'compose_greeting', description: 'Composes the greeting.', outputTypeName: 'GreetingMessage' },
        { name: 'review_greeting', description: 'Reviews the greeting.', writing: true },
      ],
      goal: { name: 'produce_greeting', outputTypeName: 'GreetingMessage' },
    },
  ],
  complete: false,
}

describe('StreamFlow', () => {
  it('draws the agent, its step and the goal as a connected chain', () => {
    const wrapper = mount(StreamFlow, { props: { drafts: [SPEC_DRAFT] } })
    expect(wrapper.find('[data-test="stream-agent-node"]').text()).toContain('greeting_agent')
    expect(wrapper.find('[data-test="stream-step"]').text()).toContain('compose_greeting')
    expect(wrapper.find('[data-test="stream-goal"]').text()).toContain('produce_greeting')
    // One arrow between each pair of the chain's three nodes.
    expect(wrapper.findAll('.stream-arrow')).toHaveLength(2)
  })

  it('marks a draft the model is still writing', () => {
    const wrapper = mount(StreamFlow, { props: { drafts: [{ ...SPEC_DRAFT, complete: false }] } })
    expect(wrapper.text()).toContain('writing…')
  })

  it('pulses only the piece the model is writing and leaves the settled chips resting', () => {
    const wrapper = mount(StreamFlow, { props: { drafts: [WRITING_DRAFT] } })
    // Only the in-flight step pulses; the agent, the settled step and the goal rest.
    const pulsing = wrapper.findAll('.stream-node--writing')
    expect(pulsing).toHaveLength(1)
    expect(pulsing[0].text()).toContain('review_greeting')
  })

  it('settles the pulse when the in-flight piece closes under the open view', async () => {
    const wrapper = mount(StreamFlow, { props: { drafts: [WRITING_DRAFT] } })
    expect(wrapper.findAll('.stream-node--writing')).toHaveLength(1)
    // The step closes: no piece is in flight anymore, so no chip pulses.
    const settled: Draft = {
      ...WRITING_DRAFT,
      complete: true,
      agents: [
        {
          ...WRITING_DRAFT.agents[0],
          steps: WRITING_DRAFT.agents[0].steps.map((s) => ({ ...s, writing: undefined })),
        },
      ],
    }
    await wrapper.setProps({ drafts: [settled] })
    expect(wrapper.findAll('.stream-node--writing')).toHaveLength(0)
  })

  it('rests the pulse when the build lands while a piece is still open', async () => {
    const wrapper = mount(StreamFlow, { props: { drafts: [WRITING_DRAFT], writing: true } })
    expect(wrapper.findAll('.stream-node--writing')).toHaveLength(1)
    // The build lands with the piece still open: the model has stopped writing, so the pulse rests.
    await wrapper.setProps({ writing: false })
    expect(wrapper.findAll('.stream-node--writing')).toHaveLength(0)
  })

  it('pulses the chip for the step refine is rewriting even after the document has settled', () => {
    // The spec is whole — no piece is in flight — but refine is rewriting the step's prompt, so
    // its chip pulses while the build streams the new prompt.
    const wrapper = mount(StreamFlow, { props: { drafts: [SPEC_DRAFT], rewritingStep: 'compose_greeting' } })
    const pulsing = wrapper.findAll('.stream-node--writing')
    expect(pulsing).toHaveLength(1)
    expect(pulsing[0].text()).toContain('compose_greeting')
  })

  it('rests the rewrite pulse when the build lands', async () => {
    const wrapper = mount(StreamFlow, {
      props: { drafts: [SPEC_DRAFT], rewritingStep: 'compose_greeting', writing: true },
    })
    expect(wrapper.findAll('.stream-node--writing')).toHaveLength(1)
    // The build lands: refine has stopped, so the rewrite pulse rests even though the step is named.
    await wrapper.setProps({ writing: false })
    expect(wrapper.findAll('.stream-node--writing')).toHaveLength(0)
  })

  it('labels each member of a multi-agent spec and draws its own chain', () => {
    const spec: Draft = {
      kind: 'multi-agent-spec',
      name: 'greeting_agent',
      agents: [
        { name: 'greeter_agent', steps: [{ name: 'compose', description: '' }], goal: { name: 'deliver_greeting' } },
        { name: 'reviewer_agent', steps: [], goal: { name: 'approve_greeting' } },
      ],
      complete: true,
    }
    const wrapper = mount(StreamFlow, { props: { drafts: [spec] } })
    expect(wrapper.text()).toContain('multi-agent · greeting_agent')
    expect(wrapper.text()).toContain('greeter_agent')
    expect(wrapper.text()).toContain('reviewer_agent')
    // Each member gets its own chain row.
    expect(wrapper.findAll('.stream-agent')).toHaveLength(2)
  })

  it('says the model is writing when no draft has closed yet', () => {
    const wrapper = mount(StreamFlow, { props: { drafts: [] } })
    expect(wrapper.find('[data-test="build-flow"]').text()).toContain('The model is writing')
  })
})
