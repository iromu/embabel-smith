/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The workspace vocabulary: the shapes the canvas draws and the fixed vocabulary the pickers offer.
 * Pure — no Vue and no fetch — so the reactive side (`composables/useWorkspace`) and the pack-to-graph
 * mapping (`workspace/graph`) can both build on it without pulling a store into a unit test.
 *
 * The vocabulary is the repository's own (agent-specs/coding-agent): a manifest names the agent and
 * its planner, a goal names an output type and whether it is exported, a step names its input types,
 * its output type, the tool groups it may call and the skills it reads.
 */

export type Kind = 'agent' | 'step' | 'skill' | 'type' | 'goal' | 'entry'
export type PortKind = 'TYPE' | 'SKILL' | 'PLAN' | 'GOAL'
export type BindKey = 'request' | 'modelRole' | 'trustTier' | 'maxSteps' | 'budget' | 'planner' | 'prompt' | 'temperature'
export type NodeState = 'idle' | 'planned' | 'running' | 'done'

export interface Port {
  id: string
  label: string
  kind: PortKind
}

export interface Field {
  key: string
  label: string
  kind: 'mono' | 'area' | 'select' | 'chips' | 'toggle'
  bind?: BindKey
  value?: string | boolean
  options?: string[]
  /** Names that must resolve somewhere; unresolved ones are surfaced rather than dropped. */
  resolvesTo?: 'skills' | 'toolGroups'
  /** The field is editable on the card itself, not only in the inspector — the entry node's text box. */
  inline?: boolean
  /** The ghost shown in an empty box — the entry node's sample input, when the pack declares one. */
  placeholder?: string
}

export interface NodeData {
  kind: Kind
  title: string
  desc: string
  meta: Array<[string, string]>
  in: Port[]
  out: Port[]
  fields: Field[]
  state: NodeState
  prog: number
  chips: string[]
  warn?: string
}

export interface SmithNode {
  id: string
  type: 'smith'
  position: { x: number; y: number }
  data: NodeData
}

export interface SmithEdge {
  id: string
  source: string
  sourceHandle: string
  target: string
  targetHandle: string
  type: 'default'
  style: { stroke: string }
  dashed?: boolean
}

export interface TranscriptLine {
  kind: 'plan' | 'model' | 'tool' | 'type' | 'verdict' | 'note'
  text: string
  detail?: string
  ms?: number
}

export interface Artifact {
  name: string
  typeName: string
  summary: string
  lines: string[]
}

export interface Run {
  id: string
  at: Date
  agent: string
  request: string
  verdict: 'pass' | 'fail'
  ms: number
  /**
   * Optional because no backend DTO reports them: RunResponse, SimulateResponse and TraceInfo carry
   * steps, status and duration only. A display site therefore has to handle the absent case, which is
   * what it already does — `0 tok` and `$0.000` would read as a measured free run.
   */
  tokens?: number
  cost?: number
  steps: string[]
  artifacts: Artifact[]
  transcript: TranscriptLine[]
}

export interface QueueItem {
  id: string
  agent: string
  request: string
  source: string
}

export const KIND_COLOR: Record<Kind, string> = {
  agent: 'var(--k-agent)',
  step: 'var(--k-step)',
  skill: 'var(--k-skill)',
  type: 'var(--k-type)',
  goal: 'var(--k-goal)',
  entry: 'var(--k-entry)',
}

/**
 * The built-in Embabel types a pack need not declare — the same set the backend's
 * `AgentSpecValidator.defaultFrameworkTypes` accepts, short name and FQN alike. A step naming one
 * instead of a pack type is an entry point the runtime supplies, not data the pack produces.
 */
export const FRAMEWORK_TYPES = new Set([
  'UserInput',
  'com.embabel.agent.domain.io.UserInput',
  'SystemInput',
  'com.embabel.agent.domain.io.SystemInput',
  'BackgroundMessage',
  'com.embabel.agent.spec.model.BackgroundMessage',
  'AssistantMessage',
  'com.embabel.chat.AssistantMessage',
])

export function isFrameworkType(name: string): boolean {
  return FRAMEWORK_TYPES.has(name)
}

/** The name without its package — what a card shows when the pack names a type by its FQN. */
export function shortTypeName(name: string): string {
  const dot = name.lastIndexOf('.')
  return dot === -1 ? name : name.slice(dot + 1)
}

export const PORT_COLOR: Record<PortKind, string> = {
  TYPE: 'var(--k-type)',
  SKILL: 'var(--k-skill)',
  PLAN: 'var(--k-agent)',
  GOAL: 'var(--k-goal)',
}

/**
 * One edge between two handles, the way both graph builders make them. The id is the handle pair, so
 * rebuilding a graph from the same data yields the same ids — which is what keeps a redraw from
 * stacking a second edge between two nodes that are already wired.
 */
export function link(source: string, sourceHandle: string, target: string, targetHandle: string, kind: PortKind, dashed = false): SmithEdge {
  return {
    id: `${source}.${sourceHandle}->${target}.${targetHandle}`,
    source,
    sourceHandle,
    target,
    targetHandle,
    type: 'default',
    style: { stroke: PORT_COLOR[kind] },
    dashed,
  }
}

export const LEGEND: Array<[string, PortKind]> = [
  ['Domain type', 'TYPE'],
  ['Skill reference', 'SKILL'],
  ['Plan binding', 'PLAN'],
  ['Goal', 'GOAL'],
]

/** The mark each kind is drawn with, shared by the node card, the inspector and the pack panel. */
export const NODE_GLYPH: Record<Kind, string> = {
  agent: 'smart_toy',
  step: 'bolt',
  skill: 'menu_book',
  type: 'data_object',
  goal: 'flag',
  entry: 'input',
}

/** Colour for a value that may not be a kind at all — a node's data arrives untyped from Vue Flow. */
export function kindColor(value: unknown): string {
  return typeof value === 'string' && value in KIND_COLOR ? KIND_COLOR[value as Kind] : 'var(--p-ink-3)'
}

export const AGENTS = ['survey', 'change', 'verify']
export const PLANNERS = ['GOAP', 'Utility', 'Hybrid', 'Supervisor']
export const MODEL_ROLES = ['default-llm', 'fast-llm', 'reasoning-llm']
export const TOOL_GROUPS = ['file', 'math', 'shell', 'web']
export const TRUST_TIERS: Array<{ id: string; groups: string; note: string }> = [
  { id: 'guarded', groups: 'file', note: 'read-only resolution' },
  { id: 'standard', groups: 'file, math', note: 'what a plain boot resolves' },
  { id: 'open', groups: 'file, math, shell', note: 'lets a step run commands' },
]

/** Skills the pack ships, with the scope each was declared in. */
export const SKILLS: Record<string, { scope: string; desc: string; lines: number }> = {
  'repo-map': { scope: 'pack', desc: 'Where things live in an unfamiliar working directory, and what to open first', lines: 42 },
  'patch-notes': { scope: 'agent: change', desc: 'How to edit a located file without drifting past the request', lines: 28 },
}

export const TYPES: Record<string, { fields: string[]; producer: string; consumers: string[] }> = {
  UserInput: { fields: ['content: String'], producer: 'the invocation', consumers: ['locate', 'patch', 'check'] },
  RepoMap: { fields: ['paths: List<String>', 'notes: String'], producer: 'locate', consumers: ['patch'] },
  ChangeSet: { fields: ['touched: List<String>', 'summary: String'], producer: 'patch', consumers: [] },
  BuildReport: { fields: ['command: String', 'passed: Boolean', 'firstFailure: String'], producer: 'check', consumers: [] },
}
