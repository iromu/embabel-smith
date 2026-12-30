// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The spec DTO -> proto canvas mapping, exercised as a pure function on a hand-built spec: the
 * ports a step carries, the handles the edges join through, which type the goal hangs off, which
 * skills become nodes, and which types never become nodes at all.
 */

import { describe, expect, it } from 'vitest'

import { isValidConnection } from '../compose/model'
import type { ComposeAgentSpec } from '../compose/model'
import { specToGraph } from '../workspace/graph'
import type { EmbabelSmithEdge, EmbabelSmithNode } from '../workspace/model'

type Graph = { nodes: EmbabelSmithNode[]; edges: EmbabelSmithEdge[] }

/** A three-step spec: one step reads, one turns the read into a draft, one writes the goal type. */
function spec(): ComposeAgentSpec {
  return {
    manifest: { name: 'reporter', version: '1.0.0' },
    goal: { stepType: 'goal', name: 'reporter', description: '', outputTypeName: 'Report', export: true },
    steps: [
      {
        stepType: 'action',
        name: 'gather',
        description: 'Reads the working directory.',
        inputTypeNames: ['UserInput'],
        outputTypeName: 'Notes',
        prompt: 'read {{userInput.content}}',
        toolGroups: ['file'],
      },
      {
        stepType: 'action',
        name: 'draft',
        description: '',
        inputTypeNames: ['UserInput', 'Notes'],
        outputTypeName: 'Draft',
        prompt: '',
        toolGroups: [],
      },
      {
        stepType: 'action',
        name: 'finalize',
        description: 'Writes the report.',
        inputTypeNames: ['Draft'],
        outputTypeName: 'Report',
        prompt: 'write the report',
        toolGroups: ['file', 'shell'],
      },
    ],
    types: [
      { name: 'Notes', description: 'Produced by step gather.' },
      { name: 'Draft', description: '' },
      { name: 'Report', description: 'Produced by step finalize.' },
    ],
  }
}

/** A two-step spec whose first step declares the skills it reads and the second declares none. */
function specWithSkills(): ComposeAgentSpec {
  return {
    manifest: { name: 'researcher', version: '1.0.0' },
    goal: { stepType: 'goal', name: 'researched', description: '', outputTypeName: 'Report', export: true },
    steps: [
      {
        stepType: 'action',
        name: 'research',
        description: 'Looks things up.',
        inputTypeNames: ['UserInput'],
        outputTypeName: 'Findings',
        prompt: 'research {{userInput.content}}',
        references: ['web-search', 'wikipedia'],
      },
      {
        stepType: 'action',
        name: 'write',
        description: 'Writes the report.',
        inputTypeNames: ['Findings'],
        outputTypeName: 'Report',
        prompt: 'write it',
      },
    ],
    types: [
      { name: 'Findings', description: '' },
      { name: 'Report', description: '' },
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

describe('specToGraph', () => {
  it('maps the agent node, one node per step, one per domain type, the entry type and the goal', () => {
    const g = specToGraph(spec())
    expect(g.nodes.map((n) => n.id)).toEqual([
      'agent:reporter',
      'step:gather',
      'step:draft',
      'step:finalize',
      'type:Notes',
      'type:Draft',
      'type:Report',
      'type:UserInput',
      'goal:reporter',
    ])
    expect(g.nodes.length).toBe(9)
    expect(g.edges.length).toBe(11)
  })

  it('draws the agent node and plans every step from it, as a multi-agent-spec plans from its members', () => {
    const g = specToGraph(spec())
    const agent = nodeOf(g, 'agent:reporter')
    expect(agent.data.kind).toBe('agent')
    expect(agent.data.title).toBe('reporter')
    expect(agent.data.out).toContainEqual({ id: 'out:plan', label: 'plan', kind: 'PLAN' })
    for (const step of ['gather', 'draft', 'finalize']) {
      expect(connected(g, 'agent:reporter', 'out:plan', `step:${step}`, 'in:plan')).toBe(true)
    }
    expect(g.edges.filter((e) => e.sourceHandle === 'out:plan').length).toBe(3)
  })

  it('gives a step a PLAN port, a TYPE in-port per input type and a typed out-port', () => {
    const g = specToGraph(spec())
    expect(nodeOf(g, 'step:gather').data.in).toEqual([
      { id: 'in:plan', label: 'plan', kind: 'PLAN' },
      { id: 'in:UserInput', label: 'UserInput', kind: 'TYPE' },
    ])
    expect(nodeOf(g, 'step:draft').data.in.map((p) => p.id)).toEqual(['in:plan', 'in:UserInput', 'in:Notes'])
    expect(nodeOf(g, 'step:gather').data.out).toEqual([{ id: 'out:Notes', label: 'Notes', kind: 'TYPE' }])
  })

  it('carries inputs and output in meta the way the store builds a step node', () => {
    const g = specToGraph(spec())
    expect(nodeOf(g, 'step:gather').data.meta).toEqual([
      ['inputs', 'UserInput'],
      ['output', 'Notes'],
    ])
    expect(nodeOf(g, 'step:draft').data.meta).toEqual([
      ['inputs', 'UserInput, Notes'],
      ['output', 'Draft'],
    ])
  })

  it('hangs the goal off the type node that carries its output type', () => {
    const g = specToGraph(spec())
    expect(nodeOf(g, 'goal:reporter').data.in).toEqual([{ id: 'in:Report', label: 'Report', kind: 'TYPE' }])
    expect(connected(g, 'type:Report', 'out:Report', 'goal:reporter', 'in:Report')).toBe(true)
    expect(g.edges.filter((e) => e.target === 'goal:reporter').map((e) => e.source)).toEqual(['type:Report'])
  })

  it('draws the goal output type as a node even when no step produces it', () => {
    // The goal edge names the goal's output type, so the enumeration must carry it even when
    // no step produces it and no declaration names it — or the edge dangles off a missing node.
    const p = spec()
    p.goal.outputTypeName = 'Ghost'
    const g = specToGraph(p)
    expect(nodeOf(g, 'type:Ghost').data.kind).toBe('type')
    expect(connected(g, 'type:Ghost', 'out:Ghost', 'goal:reporter', 'in:Ghost')).toBe(true)
  })

  it('routes each type through its own node between producer and consumers', () => {
    const g = specToGraph(spec())
    expect(connected(g, 'step:gather', 'out:Notes', 'type:Notes', 'in:Notes')).toBe(true)
    expect(connected(g, 'type:Notes', 'out:Notes', 'step:draft', 'in:Notes')).toBe(true)
    expect(connected(g, 'type:Draft', 'out:Draft', 'step:finalize', 'in:Draft')).toBe(true)
  })

  it('draws the initial type as an entry node the runtime supplies, feeding every step that reads it', () => {
    const g = specToGraph(spec())
    const entry = nodeOf(g, 'type:UserInput')
    expect(entry.data.kind).toBe('entry')
    expect(entry.data.title).toBe('UserInput')
    // Nothing produces an entry type, so the card carries no in-port — only its out-port.
    expect(entry.data.in).toEqual([])
    expect(entry.data.out).toEqual([{ id: 'out:UserInput', label: 'UserInput', kind: 'TYPE' }])
    expect(connected(g, 'type:UserInput', 'out:UserInput', 'step:gather', 'in:UserInput')).toBe(true)
    expect(connected(g, 'type:UserInput', 'out:UserInput', 'step:draft', 'in:UserInput')).toBe(true)
    expect(g.edges.some((e) => e.target === 'type:UserInput')).toBe(false)
  })

  it('gives the UserInput entry a text box bound to the run request, editable on the card', () => {
    const g = specToGraph(spec())
    const field = nodeOf(g, 'type:UserInput').data.fields.find((f) => f.key === 'request')
    expect(field).toEqual({ key: 'request', label: 'user input', kind: 'area', bind: 'request', inline: true })
  })

  it('renders a framework type named by its FQN under its short name, keeping the FQN in the handles', () => {
    const fqnSpec = spec()
    fqnSpec.steps[0].inputTypeNames = ['com.embabel.agent.domain.io.UserInput']
    fqnSpec.steps[1].inputTypeNames = ['com.embabel.agent.domain.io.UserInput', 'Notes']
    const g = specToGraph(fqnSpec)
    const entry = nodeOf(g, 'type:com.embabel.agent.domain.io.UserInput')
    expect(entry.data.kind).toBe('entry')
    expect(entry.data.title).toBe('UserInput')
    expect(entry.data.meta).toEqual([
      ['type', 'com.embabel.agent.domain.io.UserInput'],
      ['origin', 'embabel framework'],
    ])
    // The step's port keeps the FQN as its id so the edge stays type-compatible, but shows the short name.
    expect(nodeOf(g, 'step:gather').data.in).toEqual([
      { id: 'in:plan', label: 'plan', kind: 'PLAN' },
      { id: 'in:com.embabel.agent.domain.io.UserInput', label: 'UserInput', kind: 'TYPE' },
    ])
    expect(connected(g, 'type:com.embabel.agent.domain.io.UserInput', 'out:com.embabel.agent.domain.io.UserInput', 'step:draft', 'in:com.embabel.agent.domain.io.UserInput')).toBe(true)
  })

  it('draws a framework type a step outputs as a type node, not an entry', () => {
    // BackgroundMessage is a framework type like UserInput, but it is what a step outputs — the
    // goal's usual output — not a start the run is given, so it must not wear the entry kind.
    const bgSpec: ComposeAgentSpec = {
      manifest: { name: 'reporter', version: '1.0.0' },
      goal: { stepType: 'goal', name: 'reporter', description: '', outputTypeName: 'BackgroundMessage', export: true },
      steps: [
        {
          stepType: 'action',
          name: 'gather',
          description: '',
          inputTypeNames: ['UserInput'],
          outputTypeName: 'BackgroundMessage',
          prompt: 'read {{userInput.content}}',
          toolGroups: [],
        },
      ],
      types: [],
    }
    const g = specToGraph(bgSpec)
    const output = nodeOf(g, 'type:BackgroundMessage')
    expect(output.data.kind).toBe('type')
    expect(output.data.meta).toContainEqual(['origin', 'embabel framework'])
    expect(connected(g, 'step:gather', 'out:BackgroundMessage', 'type:BackgroundMessage', 'in:BackgroundMessage'))
      .toBe(true)
    // The entry is still the type the runtime supplies into the graph.
    expect(nodeOf(g, 'type:UserInput').data.kind).toBe('entry')
  })

  it('joins every edge to a handle its node actually declares', () => {
    // An edge naming a handle the node does not carry draws nothing at all, so the graph would read
    // as wired while the canvas shows a node with a loose end.
    const g = specToGraph(spec())
    for (const e of g.edges) {
      const source = nodeOf(g, e.source)
      const target = nodeOf(g, e.target)
      expect(source.data.out.map((p) => p.id), `${e.id} source handle`).toContain(e.sourceHandle)
      expect(target.data.in.map((p) => p.id), `${e.id} target handle`).toContain(e.targetHandle)
    }
  })

  it('keeps every drawn edge type-compatible by the handle names', () => {
    // Every edge — the goal edge included — joins two handles carrying the same type name, which is
    // what the editor enforces for a dragged connection.
    const drawn = specToGraph(spec()).edges
    expect(drawn.length).toBe(11)
    for (const e of drawn) {
      expect(isValidConnection(e.sourceHandle ?? null, e.targetHandle ?? null)).toBe(true)
    }
  })

  it('leaves a description the DTO does not carry empty', () => {
    const g = specToGraph(spec())
    expect(nodeOf(g, 'step:gather').data.desc).toBe('Reads the working directory.')
    expect(nodeOf(g, 'step:draft').data.desc).toBe('')
    expect(nodeOf(g, 'goal:reporter').data.desc).toBe('')
    expect(nodeOf(g, 'type:Notes').data.desc).toBe('Produced by step gather.')
    expect(nodeOf(g, 'type:Draft').data.desc).toBe('')
  })

  it('states a type node by its name and its producer', () => {
    const g = specToGraph(spec())
    expect(nodeOf(g, 'type:Notes').data.meta).toEqual([
      ['type', 'Notes'],
      ['produced by', 'gather'],
    ])
    expect(nodeOf(g, 'type:Notes').data.chips).toEqual(['1 consumer'])
    expect(nodeOf(g, 'type:Report').data.chips).toEqual(['goal output'])
  })

  it('carries the spec step prompt rather than the shared request', () => {
    const g = specToGraph(spec())
    const prompt = nodeOf(g, 'step:gather').data.fields.find((f) => f.key === 'prompt')
    expect(prompt).toEqual({ key: 'prompt', label: 'prompt', kind: 'area', value: 'read {{userInput.content}}', improvable: true })
    expect(nodeOf(g, 'step:gather').data.fields.find((f) => f.key === 'toolGroups')?.value).toBe('file')
    expect(nodeOf(g, 'step:draft').data.chips).toEqual(['no tools'])
  })

  it('spreads the graph instead of stacking every node at the origin', () => {
    const g = specToGraph(spec())
    const at = g.nodes.map((n) => n.position)
    for (const p of at) {
      expect(Number.isFinite(p.x)).toBe(true)
      expect(Number.isFinite(p.y)).toBe(true)
    }
    const placed = new Set(at.map((p) => `${p.x},${p.y}`))
    expect(placed.size).toBe(g.nodes.length)
  })
})

describe('specToGraph skills', () => {
  it('draws one node per referenced skill and links it to the step that reads it', () => {
    const g = specToGraph(specWithSkills())
    expect(g.nodes.map((n) => n.id)).toContain('skill:web-search')
    expect(g.nodes.map((n) => n.id)).toContain('skill:wikipedia')
    expect(connected(g, 'skill:web-search', 'out:ref', 'step:research', 'in:refs')).toBe(true)
    expect(connected(g, 'skill:wikipedia', 'out:ref', 'step:research', 'in:refs')).toBe(true)
  })

  it('gives a referencing step a references port and names the readers on the skill node', () => {
    const g = specToGraph(specWithSkills())
    expect(nodeOf(g, 'step:research').data.in).toContainEqual({ id: 'in:refs', label: 'references', kind: 'SKILL' })
    expect(nodeOf(g, 'skill:web-search').data.meta).toEqual([['read by', 'research']])
    expect(nodeOf(g, 'skill:web-search').data.out).toEqual([{ id: 'out:ref', label: 'read by', kind: 'SKILL' }])
  })

  it('leaves a step that declares no references without a references port', () => {
    const g = specToGraph(specWithSkills())
    expect(nodeOf(g, 'step:write').data.in.map((p) => p.id)).toEqual(['in:plan', 'in:Findings'])
  })

  it('draws no skill node for a spec whose steps reference nothing', () => {
    const g = specToGraph(spec())
    expect(g.nodes.some((n) => n.id.startsWith('skill:'))).toBe(false)
    expect(nodeOf(g, 'step:gather').data.in.every((p) => p.id !== 'in:refs')).toBe(true)
  })

  it('joins every skill edge to a handle its node declares', () => {
    const g = specToGraph(specWithSkills())
    for (const e of g.edges) {
      const source = nodeOf(g, e.source)
      const target = nodeOf(g, e.target)
      expect(source.data.out.map((p) => p.id), `${e.id} source handle`).toContain(e.sourceHandle)
      expect(target.data.in.map((p) => p.id), `${e.id} target handle`).toContain(e.targetHandle)
    }
  })
})
