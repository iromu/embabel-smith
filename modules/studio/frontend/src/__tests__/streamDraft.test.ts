// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { describe, expect, it } from 'vitest'

import { extractDrafts, writingPieceOf } from '../build/streamDraft'

// The shapes below are the model's own: a single spec, then the multi-agent attempt the builder
// tries beside it. The extractor reads them off the stream as they close, so the tests feed it the
// same text a live build accumulates — whole, and cut off mid-write.

const SPEC = JSON.stringify({
  manifest: { name: 'greeting_agent', version: '1.0.0', sampleInput: 'Say hello to the world' },
  goal: {
    stepType: 'goal',
    name: 'produce_greeting',
    description: 'Returns a friendly greeting message addressed to the world.',
    outputTypeName: 'GreetingMessage',
    export: true,
  },
  steps: [
    {
      stepType: 'action',
      name: 'compose_greeting',
      description: 'Composes a warm, friendly greeting addressed at the world.',
      inputTypeNames: ['UserInput'],
      outputTypeName: 'GreetingMessage',
      prompt: 'You are a friendly greeting agent.',
      toolGroups: [],
    },
  ],
  types: [{ name: 'GreetingMessage', description: 'A friendly greeting message.' }],
})

const MULTI_AGENT_SPEC = JSON.stringify({
  process: 'greeting_agent',
  agents: [
    {
      manifest: { name: 'greeter_agent', version: '1.0.0' },
      goal: { stepType: 'goal', name: 'deliver_greeting', outputTypeName: 'GreetingMessage', export: true },
      steps: [
        {
          stepType: 'action',
          name: 'compose',
          description: 'Composes the greeting.',
          inputTypeNames: ['UserInput'],
          outputTypeName: 'GreetingMessage',
        },
      ],
    },
    {
      manifest: { name: 'reviewer_agent', version: '1.0.0' },
      goal: { stepType: 'goal', name: 'approve_greeting', outputTypeName: 'String', export: true },
      steps: [
        { stepType: 'action', name: 'review', description: 'Reviews the greeting.', outputTypeName: 'String' },
      ],
    },
  ],
})

describe('extractDrafts', () => {
  it('reads a whole spec into one draft: the agent, its step, the goal', () => {
    const drafts = extractDrafts(SPEC)
    expect(drafts).toHaveLength(1)
    const draft = drafts[0]
    expect(draft.kind).toBe('spec')
    expect(draft.complete).toBe(true)
    expect(draft.name).toBe('greeting_agent')
    expect(draft.agents).toHaveLength(1)
    expect(draft.agents[0].name).toBe('greeting_agent')
    expect(draft.agents[0].steps.map((s) => s.name)).toEqual(['compose_greeting'])
    expect(draft.agents[0].steps[0].outputTypeName).toBe('GreetingMessage')
    expect(draft.agents[0].goal?.name).toBe('produce_greeting')
    expect(draft.agents[0].goal?.outputTypeName).toBe('GreetingMessage')
  })

  it('reads the step type wiring, the goal export and the agent version beside the names', () => {
    const drafts = extractDrafts(SPEC)
    const agent = drafts[0].agents[0]
    expect(agent.version).toBe('1.0.0')
    expect(agent.steps[0].inputTypeNames).toEqual(['UserInput'])
    expect(agent.steps[0].toolGroups).toEqual([])
    expect(agent.goal?.export).toBe(true)
  })

  it('reads a whole multi-agent-spec into its members, in order', () => {
    const drafts = extractDrafts(MULTI_AGENT_SPEC)
    expect(drafts).toHaveLength(1)
    const draft = drafts[0]
    expect(draft.kind).toBe('multi-agent-spec')
    expect(draft.complete).toBe(true)
    expect(draft.name).toBe('greeting_agent')
    expect(draft.agents.map((a) => a.name)).toEqual(['greeter_agent', 'reviewer_agent'])
    expect(draft.agents[0].steps.map((s) => s.name)).toEqual(['compose'])
    expect(draft.agents[1].goal?.name).toBe('approve_greeting')
  })

  it('reads the spec members the same way, wiring and all', () => {
    const drafts = extractDrafts(MULTI_AGENT_SPEC)
    const [greeter, reviewer] = drafts[0].agents
    expect(greeter.version).toBe('1.0.0')
    expect(greeter.steps[0].inputTypeNames).toEqual(['UserInput'])
    expect(greeter.goal?.export).toBe(true)
    // A step that names no inputs reads none, rather than an empty list the graph would treat as written.
    expect(reviewer.steps[0].inputTypeNames).toBeUndefined()
  })

  it('yields the pieces that have closed from a spec still being written', () => {
    // The manifest and the first step have closed; the second step is mid-write.
    const partial =
      '{"manifest":{"name":"greeting_agent","version":"1.0.0"},"goal":{"stepType":"goal","name":"produce_greeting","outputTypeName":"GreetingMessage","export":true},"steps":[{"stepType":"action","name":"compose_greeting","description":"Composes.","outputTypeName":"GreetingMessage"},{"stepType":"action","name":"second'
    const drafts = extractDrafts(partial)
    expect(drafts).toHaveLength(1)
    const draft = drafts[0]
    expect(draft.complete).toBe(false)
    expect(draft.name).toBe('greeting_agent')
    // Only the closed step is read; the half-written one is not guessed at.
    expect(draft.agents[0].steps.map((s) => s.name)).toEqual(['compose_greeting'])
    expect(draft.agents[0].goal?.name).toBe('produce_greeting')
  })

  it('marks the step the model is writing so the views pulse that piece alone', () => {
    // The first step has closed; the second's name has closed and it is filling in — in flight.
    const partial =
      '{"manifest":{"name":"greeting_agent"},"goal":{"stepType":"goal","name":"g","outputTypeName":"T"},"steps":[{"stepType":"action","name":"first","description":"d","outputTypeName":"T"},{"stepType":"action","name":"second","description":"d'
    const drafts = extractDrafts(partial)
    const steps = drafts[0].agents[0].steps
    expect(steps.map((s) => s.name)).toEqual(['first', 'second'])
    expect(steps[0].writing).toBeUndefined()
    expect(steps[1].writing).toBe(true)
    expect(writingPieceOf(drafts[0])).toEqual({ kind: 'step', name: 'second' })
  })

  it('marks the goal the model is writing once its name has closed', () => {
    // The steps have closed; the goal is being written, its name landed.
    const partial =
      '{"manifest":{"name":"greeting_agent"},"steps":[{"stepType":"action","name":"s","description":"d","outputTypeName":"T"}],"goal":{"stepType":"goal","name":"produce","outputTypeName":"T'
    const drafts = extractDrafts(partial)
    const agent = drafts[0].agents[0]
    expect(agent.goal?.name).toBe('produce')
    expect(agent.goal?.writing).toBe(true)
    expect(writingPieceOf(drafts[0])).toEqual({ kind: 'goal', name: 'produce' })
  })

  it('does not mark a goal that has merely opened, before its name lands', () => {
    const early = '{"manifest":{"name":"greeting_agent"},"steps":[],"goal":{'
    const drafts = extractDrafts(early)
    expect(drafts[0].agents[0].goal).toBeNull()
    expect(writingPieceOf(drafts[0])).toBeNull()
  })

  it('names the agent as soon as its manifest closes, before any step', () => {
    const early = '{"manifest":{"name":"greeting_agent","version":"1.0.0"},"goal":{'
    const drafts = extractDrafts(early)
    expect(drafts).toHaveLength(1)
    expect(drafts[0].name).toBe('greeting_agent')
    expect(drafts[0].agents[0].steps).toEqual([])
    expect(drafts[0].complete).toBe(false)
  })

  it('reads several documents the model wrote in sequence, in order', () => {
    const drafts = extractDrafts(SPEC + MULTI_AGENT_SPEC)
    expect(drafts.map((d) => d.kind)).toEqual(['spec', 'multi-agent-spec'])
    expect(drafts[0].complete).toBe(true)
    expect(drafts[1].complete).toBe(true)
  })

  it('reads a spec fenced in markdown', () => {
    const drafts = extractDrafts('```json\n' + SPEC + '\n```')
    expect(drafts).toHaveLength(1)
    expect(drafts[0].name).toBe('greeting_agent')
  })

  it('reads a spec then a still-writing multi-agent-spec beside it', () => {
    const partialSpec = '{"process":"greeting_agent","agents":[{"manifest":{"name":"greeter_agent"},"goal":{"stepType":"goal","name":"deliver_greeting","outputTypeName":"GreetingMessage"},"steps":[{"stepType":"action","name":"compose","description":"c","outputTypeName":"GreetingMessage"}]},{"manifest":{"name":"revi'
    const drafts = extractDrafts(SPEC + partialSpec)
    expect(drafts).toHaveLength(2)
    expect(drafts[0].kind).toBe('spec')
    expect(drafts[1].kind).toBe('multi-agent-spec')
    expect(drafts[1].complete).toBe(false)
    expect(drafts[1].agents.map((a) => a.name)).toEqual(['greeter_agent'])
  })

  it('reads a complete-but-malformed document leniently rather than dropping it', () => {
    // A trailing comma makes JSON.parse fail; the balanced pieces still read.
    const malformed =
      '{"manifest":{"name":"x_agent"},"goal":{"stepType":"goal","name":"g","outputTypeName":"T"},"steps":[{"stepType":"action","name":"s","description":"d","outputTypeName":"T"},],}'
    const drafts = extractDrafts(malformed)
    expect(drafts).toHaveLength(1)
    expect(drafts[0].name).toBe('x_agent')
    expect(drafts[0].agents[0].steps.map((s) => s.name)).toEqual(['s'])
    expect(drafts[0].complete).toBe(false)
  })

  it('reads nothing from prose that holds no spec', () => {
    expect(extractDrafts('The model starts writing…')).toEqual([])
    expect(extractDrafts('')).toEqual([])
    expect(extractDrafts('{"goal": "intake"}')).toEqual([])
  })

  it('does not mistake a type declaration or a nested string for a step', () => {
    // The prompt carries the word "name" inside its text; the step's own name must still win.
    const withTrickyPrompt = JSON.stringify({
      manifest: { name: 'a' },
      goal: { stepType: 'goal', name: 'g', outputTypeName: 'T' },
      steps: [
        {
          stepType: 'action',
          name: 'real_step',
          description: 'd',
          outputTypeName: 'T',
          prompt: 'call the name: "not_a_step" tool',
        },
      ],
    })
    const drafts = extractDrafts(withTrickyPrompt)
    expect(drafts[0].agents[0].steps.map((s) => s.name)).toEqual(['real_step'])
  })
})
