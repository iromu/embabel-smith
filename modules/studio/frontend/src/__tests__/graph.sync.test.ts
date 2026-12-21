// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The canvas -> pack write-back that makes a loaded pack saveable after editing. `syncGraphToPack`
 * reads the node objects the canvas holds and lands each step's prompt and tool groups, and each
 * agent's planner, on the pack member it was drawn from. Without it the edits live only on the node
 * and a save would write the pack back unchanged.
 */

import { beforeEach, describe, expect, it } from 'vitest'

import type { ComposeAgentsPack, ComposePack } from '../compose/model'
import { nodes } from '../composables/useWorkspace'
import {
  agentsPackToGraph,
  loadedAgentsPack,
  loadedPack,
  packToGraph,
  syncGraphToPack,
} from '../workspace/graph'

function singlePack(): ComposePack {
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

/** Two-agent pack: survey maps the repo with a declared planner, change patches it with none. */
function twoAgentPack(): ComposeAgentsPack {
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

describe('syncGraphToPack', () => {
  beforeEach(() => {
    loadedPack.value = null
    loadedAgentsPack.value = null
    nodes.value = []
  })

  it('lands a single spec step prompt and agent planner on the pack', () => {
    const pack = singlePack()
    loadedPack.value = pack
    nodes.value = packToGraph(pack).nodes
    editField('step:gather', 'prompt', 'read it carefully')
    editField('agent:reporter', 'planner', 'HYBRID')
    syncGraphToPack()
    expect(pack.steps[0].prompt).toBe('read it carefully')
    expect(pack.manifest.defaultPlanner).toBe('HYBRID')
  })

  it('lands the tool groups a step node carries', () => {
    const pack = singlePack()
    loadedPack.value = pack
    nodes.value = packToGraph(pack).nodes
    editField('step:gather', 'toolGroups', 'file, shell')
    syncGraphToPack()
    expect(pack.steps[0].toolGroups).toEqual(['file', 'shell'])
  })

  it('clears the declared planner when the field is emptied', () => {
    const pack = singlePack()
    pack.manifest.defaultPlanner = 'GOAP'
    loadedPack.value = pack
    nodes.value = packToGraph(pack).nodes
    editField('agent:reporter', 'planner', '')
    syncGraphToPack()
    expect(pack.manifest.defaultPlanner).toBeUndefined()
  })

  it('lands an agents-pack member namespaced step prompt and planner on that member', () => {
    const pack = twoAgentPack()
    loadedAgentsPack.value = pack
    nodes.value = agentsPackToGraph(pack).nodes
    editField('step:survey:locate', 'prompt', 'map it carefully')
    editField('agent:change', 'planner', 'UTILITY')
    syncGraphToPack()
    expect(pack.agents[0].steps[0].prompt).toBe('map it carefully')
    expect(pack.agents[1].manifest.defaultPlanner).toBe('UTILITY')
    // The member that was not touched keeps the planner it declared.
    expect(pack.agents[0].manifest.defaultPlanner).toBe('GOAP')
  })

  it('skips a dragged clone whose id matches no pack member', () => {
    const pack = singlePack()
    loadedPack.value = pack
    const g = packToGraph(pack)
    const gather = g.nodes.find((n) => n.id === 'step:gather')
    // cloneNode gives a copy an id no step in the pack carries; the sync must leave the pack alone.
    if (gather) g.nodes.push({ ...gather, id: 'step:gather~clone' })
    nodes.value = g.nodes
    syncGraphToPack()
    expect(pack.steps[0].prompt).toBe('read it')
  })
})
