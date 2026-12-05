// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The pack DTO -> proto canvas mapping, exercised as a pure function on a hand-built pack: the
 * ports a step carries, the handles the edges join through, which step the goal hangs off, and
 * which types never become nodes at all.
 */

import { describe, expect, it } from 'vitest'

import { isValidConnection } from '../compose/model'
import type { ComposePack } from '../compose/model'
import { packToGraph } from '../workspace/graph'
import type { SmithEdge, SmithNode } from '../workspace/model'

type Graph = { nodes: SmithNode[]; edges: SmithEdge[] }

/** A three-step pack: one step reads, one turns the read into a draft, one writes the goal type. */
function pack(): ComposePack {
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

function nodeOf(g: Graph, id: string): SmithNode {
  const found = g.nodes.find((n) => n.id === id)
  if (!found) throw new Error(`no node ${id}; graph has ${g.nodes.map((n) => n.id).join(', ')}`)
  return found
}

function connected(g: Graph, source: string, sourceHandle: string, target: string, targetHandle: string): boolean {
  return g.edges.some(
    (e) => e.source === source && e.sourceHandle === sourceHandle && e.target === target && e.targetHandle === targetHandle,
  )
}

describe('packToGraph', () => {
  it('maps one node per step, one per domain type, and the goal', () => {
    const g = packToGraph(pack())
    expect(g.nodes.map((n) => n.id)).toEqual([
      'step:gather',
      'step:draft',
      'step:finalize',
      'type:Notes',
      'type:Draft',
      'type:Report',
      'goal:reporter',
    ])
    expect(g.nodes.length).toBe(7)
    expect(g.edges.length).toBe(6)
  })

  it('gives a step a TYPE in-port per input type and a typed out-port', () => {
    const g = packToGraph(pack())
    expect(nodeOf(g, 'step:gather').data.in).toEqual([{ id: 'in:UserInput', label: 'UserInput', kind: 'TYPE' }])
    expect(nodeOf(g, 'step:draft').data.in.map((p) => p.id)).toEqual(['in:UserInput', 'in:Notes'])
    expect(nodeOf(g, 'step:gather').data.out).toEqual([
      { id: 'out:Notes', label: 'Notes', kind: 'TYPE' },
      { id: 'out:goal', label: 'goal', kind: 'GOAL' },
    ])
  })

  it('carries inputs and output in meta the way the store builds a step node', () => {
    const g = packToGraph(pack())
    expect(nodeOf(g, 'step:gather').data.meta).toEqual([
      ['inputs', 'UserInput'],
      ['output', 'Notes'],
    ])
    expect(nodeOf(g, 'step:draft').data.meta).toEqual([
      ['inputs', 'UserInput, Notes'],
      ['output', 'Draft'],
    ])
  })

  it('links the goal from the step that produces its output type', () => {
    const g = packToGraph(pack())
    expect(connected(g, 'step:finalize', 'out:goal', 'goal:reporter', 'in:goal')).toBe(true)
    expect(g.edges.filter((e) => e.target === 'goal:reporter').map((e) => e.source)).toEqual(['step:finalize'])
  })

  it('routes each type through its own node between producer and consumers', () => {
    const g = packToGraph(pack())
    expect(connected(g, 'step:gather', 'out:Notes', 'type:Notes', 'in:Notes')).toBe(true)
    expect(connected(g, 'type:Notes', 'out:Notes', 'step:draft', 'in:Notes')).toBe(true)
    expect(connected(g, 'type:Draft', 'out:Draft', 'step:finalize', 'in:Draft')).toBe(true)
  })

  it('draws no node for the initial type the runtime already knows', () => {
    const g = packToGraph(pack())
    expect(g.nodes.some((n) => n.id === 'type:UserInput')).toBe(false)
    expect(g.edges.some((e) => e.sourceHandle === 'out:UserInput')).toBe(false)
  })

  it('joins every edge to a handle its node actually declares', () => {
    // An edge naming a handle the node does not carry draws nothing at all, so the graph would read
    // as wired while the canvas shows a node with a loose end.
    const g = packToGraph(pack())
    for (const e of g.edges) {
      const source = nodeOf(g, e.source)
      const target = nodeOf(g, e.target)
      expect(source.data.out.map((p) => p.id), `${e.id} source handle`).toContain(e.sourceHandle)
      expect(target.data.in.map((p) => p.id), `${e.id} target handle`).toContain(e.targetHandle)
    }
  })

  it('keeps every drawn edge type-compatible by the handle names', () => {
    // The goal edge is the one the type check does not speak to; every other edge joins two handles
    // carrying the same type name, which is what the editor enforces for a dragged connection.
    const typed = packToGraph(pack()).edges.filter((e) => e.targetHandle !== 'in:goal')
    expect(typed.length).toBe(5)
    for (const e of typed) {
      expect(isValidConnection(e.sourceHandle ?? null, e.targetHandle ?? null)).toBe(true)
    }
  })

  it('leaves a description the DTO does not carry empty', () => {
    const g = packToGraph(pack())
    expect(nodeOf(g, 'step:gather').data.desc).toBe('Reads the working directory.')
    expect(nodeOf(g, 'step:draft').data.desc).toBe('')
    expect(nodeOf(g, 'goal:reporter').data.desc).toBe('')
    expect(nodeOf(g, 'type:Notes').data.desc).toBe('Produced by step gather.')
    expect(nodeOf(g, 'type:Draft').data.desc).toBe('')
  })

  it('states a type node by its name and its producer', () => {
    const g = packToGraph(pack())
    expect(nodeOf(g, 'type:Notes').data.meta).toEqual([
      ['type', 'Notes'],
      ['produced by', 'gather'],
    ])
    expect(nodeOf(g, 'type:Notes').data.chips).toEqual(['1 consumer'])
    expect(nodeOf(g, 'type:Report').data.chips).toEqual(['terminal'])
  })

  it('carries the pack step prompt rather than the shared request', () => {
    const g = packToGraph(pack())
    const prompt = nodeOf(g, 'step:gather').data.fields.find((f) => f.key === 'prompt')
    expect(prompt).toEqual({ key: 'prompt', label: 'prompt', kind: 'area', value: 'read {{userInput.content}}' })
    expect(nodeOf(g, 'step:gather').data.fields.find((f) => f.key === 'toolGroups')?.value).toBe('file')
    expect(nodeOf(g, 'step:draft').data.chips).toEqual(['no tools'])
  })

  it('spreads the graph instead of stacking every node at the origin', () => {
    const g = packToGraph(pack())
    const at = g.nodes.map((n) => n.position)
    for (const p of at) {
      expect(Number.isFinite(p.x)).toBe(true)
      expect(Number.isFinite(p.y)).toBe(true)
    }
    const placed = new Set(at.map((p) => `${p.x},${p.y}`))
    expect(placed.size).toBe(g.nodes.length)
  })
})
