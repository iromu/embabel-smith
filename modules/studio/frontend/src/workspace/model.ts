/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

export type Kind = 'agent' | 'step' | 'skill' | 'type' | 'goal' | 'entry'
export type PortKind = 'TYPE' | 'SKILL' | 'PLAN' | 'GOAL'
export type BindKey = 'request' | 'modelRole' | 'model' | 'trustTier' | 'maxSteps' | 'budget' | 'planner' | 'prompt'
export type NodeState = 'idle' | 'planned' | 'running' | 'done'

export interface Port {
  id: string
  label: string
  kind: PortKind
}

export interface Field {
  key: string
  label: string
  kind: 'mono' | 'area' | 'select' | 'chips' | 'toggle' | 'slider'
  bind?: BindKey
  value?: string | boolean
  options?: string[]
  /** Names that must resolve somewhere; unresolved ones are surfaced rather than dropped. */
  resolvesTo?: 'skills' | 'toolGroups'
  /** The field is editable on the card itself, not only in the inspector — the entry node's text box. */
  inline?: boolean
  /** The selector takes free text beyond its options — the model role pin does; the planner enum does not. */
  freeText?: boolean
  /** The options come from the platform's model catalog at render time rather than a fixed list — the model field. */
  optionsFrom?: 'models'
  /** The ghost shown in an empty box — the entry node's sample input, when the spec declares one. */
  placeholder?: string
  /** An LLM may revise this field's text; the inspector offers an Improve button beside it. */
  improvable?: boolean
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

export interface EmbabelSmithNode {
  id: string
  type: 'embabel-smith'
  position: { x: number; y: number }
  data: NodeData
}

export interface EmbabelSmithEdge {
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
 * The built-in Embabel types a spec need not declare — the same set the backend's
 * `AgentSpecValidator.defaultFrameworkTypes` accepts, short name and FQN alike. A step naming one
 * instead of a spec type is an entry point the runtime supplies, not data the spec produces.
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

/** The name without its package — what a card shows when the spec names a type by its FQN. */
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
export function link(source: string, sourceHandle: string, target: string, targetHandle: string, kind: PortKind, dashed = false): EmbabelSmithEdge {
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

/** The mark each kind is drawn with, shared by the node card, the inspector and the spec panel. */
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

/**
 * The chat roles the committed ontology pins a run to — the `embabel.models.llms` keys every
 * application.yml scaffolds, in the order the ontology lists them. A fixed vocabulary, so the
 * alphabetical-sorting selector ruling does not reach it; the selectors still take free text for
 * a role this list does not name.
 */
export const MODEL_ROLES = ['fast', 'reasoning', 'critic', 'planner', 'router', 'ranker', 'extractor', 'guard']
export const TOOL_GROUPS = ['file', 'math', 'shell', 'web']
/** The planners the platform's PlannerType enum accepts, in the order the backend validates them. */
export const PLANNER_TYPES = ['GOAP', 'UTILITY', 'HYBRID', 'SUPERVISOR']
export const TRUST_TIERS: Array<{ id: string; groups: string; note: string }> = [
  { id: 'guarded', groups: 'file', note: 'read-only resolution' },
  { id: 'standard', groups: 'file, math', note: 'what a plain boot resolves' },
  { id: 'open', groups: 'file, math, shell', note: 'lets a step run commands' },
]
