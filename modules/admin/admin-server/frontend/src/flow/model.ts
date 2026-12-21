/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * Pure logic for the run flow: the observed path as a graph. No DOM, no Vue. The plan's
 * steps lay out left to right through dagre with node-relative gaps — the canvas frames
 * the result with fitView, it never sizes the layout.
 */

import { Graph, layout } from '@dagrejs/dagre'
import type { Edge, Node } from '@vue-flow/core'

import type { RunFlowView, SignalKind } from '../api/types'

/** The step card the layout spaces around — the card's painted size lives in admin.css. */
export const LAYOUT = {
  /** Gap between ranks, measured along the flow (dagre's `ranksep`). */
  colGap: 240,
  /** Gap between siblings within a rank, across the flow (dagre's `nodesep`). */
  rowGap: 120,
  nodeWidth: 172,
  nodeHeight: 56,
} as const

export type StepState = 'pending' | 'running' | 'completed' | 'failed'

export interface StepNodeData {
  name: string
  state: StepState
}

export interface FlowGraph {
  nodes: Node<StepNodeData>[]
  edges: Edge[]
}

/** The distinct display classification of a failure signal — never two kinds sharing one look. */
export const SIGNAL_STYLE: Record<SignalKind, { label: string; color: string }> = {
  FAILED_STEP: { label: 'Failed step', color: 'var(--q-negative)' },
  TIER_REFUSAL: { label: 'Trust-tier refusal', color: 'var(--q-warning)' },
  UNREGISTERED_TOOL_GROUP: { label: 'Unregistered tool group', color: 'var(--q-accent)' },
  RUN_ERROR: { label: 'Run error', color: 'var(--q-negative)' },
  LLM_WARNING: { label: 'LLM warning', color: 'var(--q-info)' },
}

export const STEP_STATE_COLOR: Record<StepState, string> = {
  pending: 'rgba(232, 237, 246, 0.35)',
  running: 'var(--q-primary)',
  completed: 'var(--q-positive)',
  failed: 'var(--q-negative)',
}

/** dagre rankdir LR with node-relative gaps; dagre anchors at the centre, Vue Flow at the top-left. */
export function layoutSteps(names: readonly string[]): Record<string, { x: number; y: number }> {
  const positions: Record<string, { x: number; y: number }> = {}
  if (names.length === 0) return positions

  const graph = new Graph().setDefaultEdgeLabel(() => ({}))
  graph.setGraph({ rankdir: 'LR', ranksep: LAYOUT.colGap, nodesep: LAYOUT.rowGap })
  for (const name of names) {
    graph.setNode(name, { width: LAYOUT.nodeWidth, height: LAYOUT.nodeHeight })
  }
  // The plan is a path: each step feeds the next.
  for (let i = 0; i + 1 < names.length; i++) {
    graph.setEdge(names[i], names[i + 1])
  }
  layout(graph)

  for (const name of names) {
    const placed = graph.node(name)
    positions[name] = {
      x: placed.x - LAYOUT.nodeWidth / 2,
      y: placed.y - LAYOUT.nodeHeight / 2,
    }
  }
  return positions
}

/** The observed flow as a Vue Flow graph: one node per plan step, chained in plan order. */
export function flowToGraph(view: RunFlowView): FlowGraph {
  const names = view.steps.map((step) => step.name)
  const positions = layoutSteps(names)
  const states = view.steps.map((step) => stepState(step.state))
  const nodes: Node<StepNodeData>[] = view.steps.map((step, index) => ({
    id: step.name,
    type: 'step',
    position: positions[step.name] ?? { x: 0, y: 0 },
    data: { name: step.name, state: states[index] ?? 'pending' },
  }))
  const edges: Edge[] = []
  for (let i = 0; i + 1 < names.length; i++) {
    edges.push({
      id: `${names[i]}->${names[i + 1]}`,
      source: names[i],
      target: names[i + 1],
      type: 'default',
      // The edge pouring into the step that is running carries the flow animation.
      animated: states[i + 1] === 'running',
    })
  }
  return { nodes, edges }
}

/** A step's served state, narrowed to the display states; anything else reads as pending. */
export function stepState(state: string): StepState {
  if (state === 'running' || state === 'completed' || state === 'failed') {
    return state
  }
  return 'pending'
}

export function formatElapsed(millis: number): string {
  const seconds = Math.floor(millis / 1000)
  if (seconds < 60) return `${seconds}s`
  const minutes = Math.floor(seconds / 60)
  return `${minutes}m ${seconds - minutes * 60}s`
}
