// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The multi-agent-spec DTO -> multi-agent canvas mapping, exercised as a pure function on a hand-built
 * multi-agent-spec: one agent node per member, PLAN edges wiring each agent to its steps, the hand-off
 * type shared across the agent boundary as a single node, and each goal hanging off its output type.
 */

import { describe, expect, it } from 'vitest'

import type { ComposeMultiAgentSpec } from '../compose/model'
import { multiAgentSpecToGraph } from '../workspace/graph'
import type { EmbabelSmithEdge, EmbabelSmithNode } from '../workspace/model'

type Graph = { nodes: EmbabelSmithNode[]; edges: EmbabelSmithEdge[] }

/** A two-agent spec: survey maps the repo, change patches it. RepoMap is the type they hand off. */
function multiAgentSpec(): ComposeMultiAgentSpec {
  return {
    manifest: { process: 'coding', version: '1.0.0', agents: ['survey', 'change'] },
    agents: [
      {
        manifest: { name: 'survey', version: '1.0.0', defaultPlanner: 'GOAP' },
        goal: { stepType: 'goal', name: 'surveyed', description: '', outputTypeName: 'RepoMap', export: true },
        steps: [
          {
            stepType: 'action',
            name: 'locate',
            description: 'Maps the repo.',
            inputTypeNames: ['UserInput'],
            outputTypeName: 'RepoMap',
            prompt: 'map {{userInput.content}}',
            toolGroups: ['file'],
            references: ['repo-map'],
          },
        ],
        types: [{ name: 'RepoMap', description: 'The repo map.' }],
      },
      {
        manifest: { name: 'change', version: '1.0.0' },
        goal: { stepType: 'goal', name: 'changed', description: '', outputTypeName: 'ChangeSet', export: true },
        steps: [
          {
            stepType: 'action',
            name: 'patch',
            description: 'Patches the files.',
            inputTypeNames: ['RepoMap'],
            outputTypeName: 'ChangeSet',
            prompt: 'patch it',
            toolGroups: [],
          },
        ],
        types: [{ name: 'ChangeSet', description: '' }],
      },
    ],
  }
}

function nodeOf(g: Graph, id: string): EmbabelSmithNode {
  const found = g.nodes.find((n) => n.id === id)
  if (!found) throw new Error(`no node ${id}; graph has ${g.nodes.map((n) => n.id).join(', ')}`)
  return found
}

function connected(g: Graph, source: string, sourceHandle: string, target: string, targetHandle: string): boolean {
  return g.edges.some(
    (e) => e.source === source && e.sourceHandle === sourceHandle && e.target === target && e.targetHandle === targetHandle,
  )
}

describe('multiAgentSpecToGraph', () => {
  it('draws one agent node per member and namespaces each step by its agent', () => {
    const g = multiAgentSpecToGraph(multiAgentSpec())
    const ids = g.nodes.map((n) => n.id)
    expect(new Set(ids).size).toBe(ids.length)
    expect(nodeOf(g, 'agent:survey').data.kind).toBe('agent')
    expect(nodeOf(g, 'agent:change').data.kind).toBe('agent')
    expect(nodeOf(g, 'agent:survey').data.out).toEqual([{ id: 'out:plan', label: 'plan', kind: 'PLAN' }])
    expect(g.nodes.filter((n) => n.id.startsWith('step:')).map((n) => n.id)).toEqual([
      'step:survey:locate',
      'step:change:patch',
    ])
  })

  it('gives each step an in:plan port and wires its agent with a dashed PLAN edge', () => {
    const g = multiAgentSpecToGraph(multiAgentSpec())
    expect(nodeOf(g, 'step:survey:locate').data.in[0]).toEqual({ id: 'in:plan', label: 'plan', kind: 'PLAN' })
    expect(connected(g, 'agent:survey', 'out:plan', 'step:survey:locate', 'in:plan')).toBe(true)
    expect(connected(g, 'agent:change', 'out:plan', 'step:change:patch', 'in:plan')).toBe(true)
    const planEdge = g.edges.find((e) => e.source === 'agent:survey' && e.sourceHandle === 'out:plan')
    expect(planEdge?.dashed).toBe(true)
  })

  it('shares the hand-off type across the agent boundary as one node', () => {
    const g = multiAgentSpecToGraph(multiAgentSpec())
    expect(g.nodes.filter((n) => n.id === 'type:RepoMap').length).toBe(1)
    expect(connected(g, 'step:survey:locate', 'out:RepoMap', 'type:RepoMap', 'in:RepoMap')).toBe(true)
    expect(connected(g, 'type:RepoMap', 'out:RepoMap', 'step:change:patch', 'in:RepoMap')).toBe(true)
  })

  it('hangs each goal off the type node that carries its output type', () => {
    const g = multiAgentSpecToGraph(multiAgentSpec())
    expect(connected(g, 'type:RepoMap', 'out:RepoMap', 'goal:surveyed', 'in:RepoMap')).toBe(true)
    expect(connected(g, 'type:ChangeSet', 'out:ChangeSet', 'goal:changed', 'in:ChangeSet')).toBe(true)
  })

  it('draws the goal output type as a node even when no step produces it', () => {
    const spec = multiAgentSpec()
    spec.agents[1].goal.outputTypeName = 'Ghost'
    const g = multiAgentSpecToGraph(spec)
    expect(nodeOf(g, 'type:Ghost').data.kind).toBe('type')
    expect(connected(g, 'type:Ghost', 'out:Ghost', 'goal:changed', 'in:Ghost')).toBe(true)
  })

  it('draws the skill and the entry type, and lays every node out in one pass', () => {
    const g = multiAgentSpecToGraph(multiAgentSpec())
    expect(nodeOf(g, 'skill:repo-map').data.kind).toBe('skill')
    expect(connected(g, 'skill:repo-map', 'out:ref', 'step:survey:locate', 'in:refs')).toBe(true)
    expect(nodeOf(g, 'type:UserInput').data.kind).toBe('entry')
    expect(g.nodes.every((n) => n.position !== undefined)).toBe(true)
    expect(g.nodes.some((n) => n.position.x !== 0 || n.position.y !== 0)).toBe(true)
  })

  it('draws a member output type that is a framework type as a type node, not an entry', () => {
    const spec = multiAgentSpec()
    spec.agents[0].steps[0].outputTypeName = 'BackgroundMessage'
    spec.agents[0].goal.outputTypeName = 'BackgroundMessage'
    const g = multiAgentSpecToGraph(spec)
    expect(nodeOf(g, 'type:BackgroundMessage').data.kind).toBe('type')
    expect(nodeOf(g, 'type:UserInput').data.kind).toBe('entry')
  })

  it('renders a one-agent multi-agent-spec as the flat baseline', () => {
    const spec = multiAgentSpec()
    spec.agents = [spec.agents[0]]
    const g = multiAgentSpecToGraph(spec)
    expect(nodeOf(g, 'agent:survey').data.kind).toBe('agent')
    expect(connected(g, 'agent:survey', 'out:plan', 'step:survey:locate', 'in:plan')).toBe(true)
    expect(connected(g, 'type:RepoMap', 'out:RepoMap', 'goal:surveyed', 'in:RepoMap')).toBe(true)
    expect(connected(g, 'type:RepoMap', 'out:RepoMap', 'step:change:patch', 'in:RepoMap')).toBe(false)
  })

  it('seeds each agent node planner field from its declared planner', () => {
    const g = multiAgentSpecToGraph(multiAgentSpec())
    const plannerOf = (id: string) => nodeOf(g, id).data.fields.find((f) => f.key === 'planner')?.value
    // The declared planner rides onto the node when the spec is drawn, so reopening a saved spec shows
    // the planner it was saved with; a member that declares none seeds the field empty.
    expect(plannerOf('agent:survey')).toBe('GOAP')
    expect(plannerOf('agent:change')).toBe('')
  })
})
