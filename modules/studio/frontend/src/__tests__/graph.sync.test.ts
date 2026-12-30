// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The canvas -> spec write-back that makes a loaded spec saveable after editing. `syncGraphToSpec`
 * reads the node objects the canvas holds and lands each step's prompt and tool groups, and each
 * agent's planner, on the spec member it was drawn from. Without it the edits live only on the node
 * and a save would write the spec back unchanged.
 */

import { beforeEach, describe, expect, it } from 'vitest'

import type { ComposeMultiAgentSpec, ComposeAgentSpec } from '../compose/model'
import { nodes } from '../composables/useWorkspace'
import {
  multiAgentSpecToGraph,
  loadedMultiAgentSpec,
  loadedSpec,
  specToGraph,
  syncGraphToSpec,
} from '../workspace/graph'

function singleSpec(): ComposeAgentSpec {
  return {
    manifest: { name: 'reporter', version: '1.0.0' },
    goal: { stepType: 'goal', name: 'reporter', description: '', outputTypeName: 'Report', export: true },
    steps: [
      {
        stepType: 'action',
        name: 'gather',
        description: '',
        inputTypeNames: ['UserInput'],
        outputTypeName: 'Report',
        prompt: 'read it',
        toolGroups: ['file'],
      },
    ],
    types: [{ name: 'Report', description: '' }],
  }
}

/** Two-agent spec: survey maps the repo with a declared planner, change patches it with none. */
function twoAgentSpec(): ComposeMultiAgentSpec {
  return {
    manifest: { process: 'coding', version: '1.0.0', agents: ['survey', 'change'] },
    agents: [
      {
        manifest: { name: 'survey', version: '1.0.0', defaultPlanner: 'GOAP' },
        goal: { stepType: 'goal', name: 'surveyed', description: '', outputTypeName: 'RepoMap', export: true },
        steps: [
          { stepType: 'action', name: 'locate', description: '', inputTypeNames: ['UserInput'], outputTypeName: 'RepoMap', prompt: 'map it', toolGroups: [] },
        ],
        types: [{ name: 'RepoMap', description: '' }],
      },
      {
        manifest: { name: 'change', version: '1.0.0' },
        goal: { stepType: 'goal', name: 'changed', description: '', outputTypeName: 'ChangeSet', export: true },
        steps: [
          { stepType: 'action', name: 'patch', description: '', inputTypeNames: ['RepoMap'], outputTypeName: 'ChangeSet', prompt: 'patch it', toolGroups: [] },
        ],
        types: [{ name: 'ChangeSet', description: '' }],
      },
    ],
  }
}

/** Edit a field the way the canvas does — through the reactive node the inspector renders. */
function editField(nodeId: string, key: string, value: string): void {
  const f = nodes.value.find((n) => n.id === nodeId)?.data.fields.find((x) => x.key === key)
  if (f) f.value = value
}

describe('syncGraphToSpec', () => {
  beforeEach(() => {
    loadedSpec.value = null
    loadedMultiAgentSpec.value = null
    nodes.value = []
  })

  it('lands a single spec step prompt and agent planner on the spec', () => {
    const spec = singleSpec()
    loadedSpec.value = spec
    nodes.value = specToGraph(spec).nodes
    editField('step:gather', 'prompt', 'read it carefully')
    editField('agent:reporter', 'planner', 'HYBRID')
    syncGraphToSpec()
    expect(spec.steps[0].prompt).toBe('read it carefully')
    expect(spec.manifest.defaultPlanner).toBe('HYBRID')
  })

  it('lands the tool groups a step node carries', () => {
    const spec = singleSpec()
    loadedSpec.value = spec
    nodes.value = specToGraph(spec).nodes
    editField('step:gather', 'toolGroups', 'file, shell')
    syncGraphToSpec()
    expect(spec.steps[0].toolGroups).toEqual(['file', 'shell'])
  })

  it('clears the declared planner when the field is emptied', () => {
    const spec = singleSpec()
    spec.manifest.defaultPlanner = 'GOAP'
    loadedSpec.value = spec
    nodes.value = specToGraph(spec).nodes
    editField('agent:reporter', 'planner', '')
    syncGraphToSpec()
    expect(spec.manifest.defaultPlanner).toBeUndefined()
  })

  it('lands a multi-agent-spec member namespaced step prompt and planner on that member', () => {
    const spec = twoAgentSpec()
    loadedMultiAgentSpec.value = spec
    nodes.value = multiAgentSpecToGraph(spec).nodes
    editField('step:survey:locate', 'prompt', 'map it carefully')
    editField('agent:change', 'planner', 'UTILITY')
    syncGraphToSpec()
    expect(spec.agents[0].steps[0].prompt).toBe('map it carefully')
    expect(spec.agents[1].manifest.defaultPlanner).toBe('UTILITY')
    // The member that was not touched keeps the planner it declared.
    expect(spec.agents[0].manifest.defaultPlanner).toBe('GOAP')
  })

  it('lands the step role, model and temperature on the spec llm block', () => {
    const spec = singleSpec()
    loadedSpec.value = spec
    nodes.value = specToGraph(spec).nodes
    editField('step:gather', 'role', 'fast')
    editField('step:gather', 'model', 'instruct')
    editField('step:gather', 'temperature', '0.4')
    syncGraphToSpec()
    expect(spec.steps[0].llm).toEqual({ role: 'fast', model: 'instruct', temperature: 0.4 })
  })

  it('draws the step model fields from the spec llm block each step carries', () => {
    const spec = singleSpec()
    spec.steps[0].llm = { role: 'guard', model: 'thinking', temperature: 0.1 }
    const fields = specToGraph(spec).nodes.find((n) => n.id === 'step:gather')?.data.fields
    expect(fields?.find((f) => f.key === 'role')?.value).toBe('guard')
    expect(fields?.find((f) => f.key === 'model')?.value).toBe('thinking')
    expect(fields?.find((f) => f.key === 'temperature')?.value).toBe('0.1')
  })

  it('removes a managed llm key when its field is emptied and keeps the knobs the UI does not draw', () => {
    const spec = singleSpec()
    spec.steps[0].llm = { role: 'fast', maxTokens: 512 }
    loadedSpec.value = spec
    nodes.value = specToGraph(spec).nodes
    editField('step:gather', 'role', '')
    syncGraphToSpec()
    expect(spec.steps[0].llm).toEqual({ maxTokens: 512 })
  })

  it('leaves a step without model options alone when nothing was edited', () => {
    const spec = singleSpec()
    loadedSpec.value = spec
    nodes.value = specToGraph(spec).nodes
    syncGraphToSpec()
    expect(spec.steps[0].llm).toBeUndefined()
  })

  it('keeps each step model option edit on its own step', () => {
    const spec = singleSpec()
    spec.steps.push({
      stepType: 'action',
      name: 'write',
      description: '',
      inputTypeNames: ['Report'],
      outputTypeName: 'Report',
      prompt: 'write it',
    })
    loadedSpec.value = spec
    nodes.value = specToGraph(spec).nodes
    editField('step:gather', 'role', 'fast')
    editField('step:write', 'role', 'critic')
    syncGraphToSpec()
    expect(spec.steps[0].llm?.role).toBe('fast')
    expect(spec.steps[1].llm?.role).toBe('critic')
  })

  it('skips a dragged clone whose id matches no spec member', () => {
    const spec = singleSpec()
    loadedSpec.value = spec
    const g = specToGraph(spec)
    const gather = g.nodes.find((n) => n.id === 'step:gather')
    // cloneNode gives a copy an id no step in the spec carries; the sync must leave the spec alone.
    if (gather) g.nodes.push({ ...gather, id: 'step:gather~clone' })
    nodes.value = g.nodes
    syncGraphToSpec()
    expect(spec.steps[0].prompt).toBe('read it')
  })
})
