/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import { reactive, ref } from 'vue'

import type { BindKey, NodeState, QueueItem, Run, EmbabelSmithEdge, EmbabelSmithNode } from '../workspace/model'

export const state = reactive({
  // The studio boots onto the splash curtain, which checks the model and the database and then hands
  // off to the welcome screen; 'welcome' is the door the header's Canvas/Simplified switch and the
  // welcome screen's own buttons leave through.
  view: 'splash' as 'canvas' | 'app' | 'splash' | 'welcome',
  // Both empty until a stored spec is opened: the canvas draws what the store holds, nothing else.
  spec: '',
  agent: '',
  // The request the prompt fields bind to. Empty rather than a sample sentence: what goes here is
  // the user's task, and a canned request reads as one already entered.
  request: '',
  // Both model pins empty by default: a run takes the platform's own default, and the
  // selectors' lists are a vocabulary to pick from, not a preselection. A pinned model
  // outranks a pinned role when both carry a value.
  modelRole: '',
  model: '',
  // Empty until loadStatus reports the host the browser reached the backend on.
  endpoint: '',
  trustTier: 'standard',
  maxSteps: 12,
  budget: 0.5,
  planner: 'GOAP',
  queue: [] as QueueItem[],
  runs: [] as Run[],
  activeRun: null as string | null,
  running: false,
  cancel: false,
  progress: { pct: 0, node: 'idle', step: 0, total: 0, tokens: 0, cost: 0 },
  selected: null as string | null,
  rail: 'spec' as 'spec' | 'runs' | 'model' | 'settings',
  panelOpen: false,
  grid: false,
  // A standing instruction, not a one-shot: a spec loaded while this is set arrives with its domain
  // types already contracted out (workspace/graph projects it), so the toggle survives a spec switch.
  hideTypes: false,
  dirty: false,
  // Nothing has been saved yet; the header shows the em dash an empty field uses until a save happens.
  savedAt: '—',
  draggingType: '',
})

/** The graph the canvas holds. Empty at boot; `workspace/graph.ts` installs a stored spec's graph. */
export const nodes = ref<EmbabelSmithNode[]>([])
export const edges = ref<EmbabelSmithEdge[]>([])

export function findNode(id: string | null): EmbabelSmithNode | undefined {
  return id ? nodes.value.find((n) => n.id === id) : undefined
}

export function bindValue(key: BindKey): string {
  if (key === 'prompt') return state.request
  return String(state[key])
}

export function setBind(key: BindKey, value: string): void {
  if (key === 'prompt') state.request = value
  else if (key === 'maxSteps') state.maxSteps = Math.max(1, Math.min(60, Number(value) || 1))
  else if (key === 'budget') state.budget = Math.max(0.05, Number(value) || 0.05)
  else (state[key] as string) = value
  state.dirty = true
}

/** The planner the run surfaces show: the selected agent's declared planner when the loaded graph
 * carries one — the same field the canvas inspector edits — else the workspace's transient run
 * planner, which is all the no-spec source path has. */
export function plannerValue(): string {
  const field = findNode(`agent:${state.agent}`)?.data.fields.find((f) => f.key === 'planner')
  return field ? String(field.value ?? '') : state.planner
}

/** Writes a planner onto the selected agent's field and its badge when the graph carries one, so a save
 * syncs it into the spec; onto the transient workspace planner otherwise. state.planner is kept in step
 * either way, so the source path and every reader of it agree on one value. */
export function setPlanner(value: string): void {
  const node = findNode(`agent:${state.agent}`)
  const field = node?.data.fields.find((f) => f.key === 'planner')
  if (node && field) {
    field.value = value
    const planner = value.trim()
    node.data.chips = planner ? [planner] : ['agent']
    state.planner = value
    state.dirty = true
  } else {
    setBind('planner', value)
  }
}

export function setNodeState(id: string, next: NodeState, prog = 0): void {
  const n = findNode(id)
  if (!n) return
  n.data.state = next
  n.data.prog = prog
}

/** The steps an agent plans: the steps its PLAN edges point at, in edge order. */
export function planOf(agentId: string): string[] {
  return edges.value.filter((e) => e.source === agentId && e.sourceHandle === 'out:plan').map((e) => e.target)
}

/** A node dropped onto the canvas arrives as an orphan, so it is cloned rather than moved. */
export function cloneNode(id: string, position: { x: number; y: number }): EmbabelSmithNode | undefined {
  const src = findNode(id)
  if (!src) return undefined
  const copy: EmbabelSmithNode = JSON.parse(JSON.stringify(src))
  copy.id = `${id}~${Date.now().toString(36).slice(-4)}`
  copy.position = position
  copy.data.title = `${src.data.title} · copy`
  copy.data.state = 'idle'
  copy.data.prog = 0
  nodes.value.push(copy)
  state.dirty = true
  return copy
}

export function activeRun(): Run | undefined {
  return state.runs.find((r) => r.id === state.activeRun) ?? state.runs[0]
}
