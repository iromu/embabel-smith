/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The draft the stream extractor read, drawn through the canvas's own graph builders — the same
 * node cards, the same type-driven edges, the same dagre layout the canvas gives the finished
 * spec. The draft carries only what the model has written so far, so the graph assembles itself
 * as the tokens land; what is still being written is simply not in it yet.
 */

import type { ComposeActionSpec, ComposeMultiAgentSpec, ComposeGoalSpec, ComposeAgentSpec } from '../compose/model'
import { multiAgentSpecToGraph, specToGraph } from '../workspace/graph'
import type { EmbabelSmithEdge, EmbabelSmithNode } from '../workspace/model'
import type { Draft, DraftAgent, DraftStep } from './streamDraft'

export type DraftGraph = { nodes: EmbabelSmithNode[]; edges: EmbabelSmithEdge[] }

/** A goal the model has not written yet is an empty one, so a member's steps still draw. */
function goalOf(agent: DraftAgent): ComposeGoalSpec {
  return {
    stepType: 'goal',
    name: agent.goal?.name ?? '',
    description: agent.goal?.description ?? '',
    outputTypeName: agent.goal?.outputTypeName ?? '',
    export: agent.goal?.export ?? false,
  }
}

function stepOf(step: DraftStep): ComposeActionSpec {
  return {
    stepType: 'action',
    name: step.name,
    description: step.description,
    inputTypeNames: step.inputTypeNames ?? [],
    outputTypeName: step.outputTypeName ?? '',
    // The draft does not read the prompt, and the card draws no prompt box — the graph loses nothing.
    prompt: '',
    toolGroups: step.toolGroups,
    references: step.references,
  }
}

function specOf(name: string, version: string | undefined, agent: DraftAgent): ComposeAgentSpec {
  return {
    manifest: { name, version: version ?? '' },
    goal: goalOf(agent),
    steps: agent.steps.map(stepOf),
    types: [],
  }
}

/** The canvas graph for one draft: a spec through the single-spec builder, a spec through the members'. */
export function draftToGraph(draft: Draft): DraftGraph {
  if (draft.kind === 'multi-agent-spec') {
    // A member the model has not named yet keeps its position as its name, so step ids stay unique.
    const members = draft.agents.map((agent, i) => specOf(agent.name ?? `agent-${i}`, agent.version, agent))
    const spec: ComposeMultiAgentSpec = {
      manifest: { process: draft.name ?? 'multi-agent-spec', version: '', agents: members.map((m) => m.manifest.name) },
      agents: members,
    }
    return multiAgentSpecToGraph(spec)
  }
  const agent = draft.agents[0]
  return specToGraph(specOf(agent.name ?? draft.name ?? 'agent', agent.version, agent))
}
