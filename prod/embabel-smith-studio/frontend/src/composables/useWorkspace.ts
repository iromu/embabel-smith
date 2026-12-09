/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 *
 * The single workspace both views read from, in the shape of the thing the app actually loads: a
 * pack of agents, each with steps whose inputs and outputs are domain types, plus the skills
 * those steps reference. One graph — the canvas view and the simplified view are two projections
 * of the same state, so a control moved in either one moves the other. Runs are not simulated
 * here: `composables/useStudioData` drives them from the backend, and no timed stand-in for a
 * model call survives in this module.
 *
 * The state is module-level rather than per-call because the views share one workspace across route
 * changes, the way `useModelCatalog` shares a catalog: two components calling into this module must
 * see the same graph. The pure vocabulary those nodes are built from lives in `workspace/model`.
 */

import { reactive, ref } from 'vue'

import { MODEL_ROLES, PLANNERS, SKILLS, TYPES, link } from '../workspace/model'
import type { BindKey, NodeState, PortKind, QueueItem, Run, SmithEdge, SmithNode } from '../workspace/model'

export const state = reactive({
  view: 'canvas' as 'canvas' | 'app',
  pack: 'coding-agent',
  agent: 'change',
  // The request the prompt fields bind to. Empty rather than a sample sentence: what goes here is
  // the user's task, and a canned request reads as one already entered.
  request: '',
  modelRole: 'default-llm',
  // Empty until loadStatus reports the host the browser reached the backend on.
  endpoint: '',
  trustTier: 'standard',
  maxSteps: 12,
  budget: 0.5,
  planner: 'GOAP',
  temperature: '0.2',
  queue: [] as QueueItem[],
  runs: [] as Run[],
  activeRun: null as string | null,
  running: false,
  cancel: false,
  progress: { pct: 0, node: 'idle', step: 0, total: 0, tokens: 0, cost: 0 },
  selected: null as string | null,
  rail: 'pack' as 'pack' | 'runs' | 'model' | 'settings',
  panelOpen: false,
  grid: false,
  // A standing instruction, not a one-shot: a pack loaded while this is set arrives with its domain
  // types already contracted out (workspace/graph projects it), so the toggle survives a pack switch.
  hideTypes: false,
  dirty: false,
  // Nothing has been saved yet; the header shows the em dash an empty field uses until a save happens.
  savedAt: '—',
  draggingType: '',
})

function stepNode(id: string, name: string, desc: string, ins: string[], out: string, groups: string[], refs: string[], prompt: string): SmithNode {
  return {
    id: `step:${id}`,
    type: 'smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'step',
      title: name,
      desc,
      meta: [
        ['inputs', ins.join(', ') || '—'],
        ['output', out],
      ],
      in: [
        ...ins.map((t) => ({ id: `in:${t}`, label: t, kind: 'TYPE' as PortKind })),
        ...(refs.length ? [{ id: 'in:refs', label: 'references', kind: 'SKILL' as PortKind }] : []),
      ],
      out: [
        { id: `out:${out}`, label: out, kind: 'TYPE' as PortKind },
        { id: 'out:goal', label: 'goal', kind: 'GOAL' as PortKind },
      ],
      fields: [
        { key: 'model', label: 'model role', kind: 'select', bind: 'modelRole', options: MODEL_ROLES },
        { key: 'temperature', label: 'temperature', kind: 'mono', bind: 'temperature' },
        { key: 'toolGroups', label: 'tool groups', kind: 'chips', value: groups.join(', '), resolvesTo: 'toolGroups' },
        { key: 'references', label: 'references', kind: 'chips', value: refs.join(', '), resolvesTo: 'skills' },
        { key: 'prompt', label: 'prompt', kind: 'area', bind: 'prompt', value: prompt },
      ],
      state: 'idle',
      prog: 0,
      chips: groups.length ? [...groups] : ['no tools'],
      warn: refs.some((r) => !SKILLS[r]) ? `unresolved reference: ${refs.filter((r) => !SKILLS[r]).join(', ')}` : undefined,
    },
  }
}

function agentNode(id: string, desc: string, steps: string[], goal: string): SmithNode {
  return {
    id: `agent:${id}`,
    type: 'smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'agent',
      title: id,
      desc,
      meta: [
        ['manifest', `${state.pack}-${id}`],
        ['planner', 'GOAP'],
      ],
      in: [],
      out: [{ id: 'out:plan', label: 'steps', kind: 'PLAN' as PortKind }],
      fields: [
        { key: 'planner', label: 'planner', kind: 'select', bind: 'planner', options: PLANNERS },
        { key: 'maxSteps', label: 'max steps', kind: 'mono', bind: 'maxSteps' },
        { key: 'budget', label: 'cost budget', kind: 'mono', bind: 'budget' },
      ],
      state: 'idle',
      prog: 0,
      chips: ['v1.0.0', steps.length + (steps.length === 1 ? ' step' : ' steps'), `goal ${goal}`],
    },
  }
}

function typeNode(id: string, label?: string): SmithNode {
  const info = TYPES[id]
  // UserInput is the runtime's entry point, not a type the pack produces — it wears the entry kind
  // and carries the run's text box on the card, the same way a loaded pack's entry node does.
  const entry = id === 'UserInput'
  return {
    id: `type:${id}`,
    type: 'smith',
    position: { x: 0, y: 0 },
    data: {
      kind: entry ? 'entry' : 'type',
      title: id,
      desc: entry ? 'The run starts here — the text typed on this card is the request.' : `produced by ${info.producer}`,
      meta: info.fields.map((f) => [f.split(':')[0], f.split(':')[1].trim()] as [string, string]),
      in: entry ? [] : [{ id: 'in:data', label: 'value', kind: 'TYPE' as PortKind }],
      out: [{ id: 'out:data', label: 'value', kind: 'TYPE' as PortKind }],
      fields: entry ? [{ key: 'request', label: 'user input', kind: 'area', bind: 'request', inline: true }] : [],
      state: 'idle',
      prog: 0,
      chips: label ? [label] : info.consumers.length ? [`${info.consumers.length} consumer${info.consumers.length === 1 ? '' : 's'}`] : ['terminal'],
    },
  }
}

function skillNode(id: string): SmithNode {
  const s = SKILLS[id]
  return {
    id: `skill:${id}`,
    type: 'smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'skill',
      title: id,
      desc: s.desc,
      meta: [
        ['declared in', s.scope],
        ['SKILL.md', s.lines + ' lines'],
      ],
      in: [],
      out: [{ id: 'out:ref', label: 'read by', kind: 'SKILL' as PortKind }],
      fields: [{ key: 'description', label: 'description', kind: 'area', value: s.desc }],
      state: 'idle',
      prog: 0,
      chips: [s.scope.startsWith('pack') ? 'pack scope' : 'agent scope'],
    },
  }
}

function goalNode(id: string, desc: string, typeName: string): SmithNode {
  return {
    id: `goal:${id}`,
    type: 'smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'goal',
      title: id,
      desc,
      meta: [
        ['output type', typeName],
        ['export', 'true'],
      ],
      in: [{ id: 'in:goal', label: 'achieved by', kind: 'GOAL' as PortKind }],
      out: [],
      fields: [{ key: 'export', label: 'export', kind: 'toggle', value: true }],
      state: 'idle',
      prog: 0,
      chips: ['goal'],
    },
  }
}

const LOCATE_PROMPT = `Locate, do not change, the files in the working directory that the request below
bears on. The repo-map skill says where to look first. Open at most two files, and list the paths
you relied on rather than their contents.

User request: {{userInput.content}}`

const PATCH_PROMPT = `Make the change asked for below in the working directory. Start from the paths
located earlier rather than hunting for them again; read a file before editing it, and change no more
than the request asks. List the paths you touched.

Paths located earlier: {{repoMap.paths}}

User request: {{userInput.content}}`

const CHECK_PROMPT = `Run one command in the working directory and report what it returned. Decide what
to run from the request itself: if it names a check command, run that; if it names none, run the
conventional check for the toolchain the request implies. State the command run, whether it passed,
and the first line that explains a failure. Run nothing else.`

export const nodes = ref<SmithNode[]>([
  agentNode('survey', 'Finds the files a request bears on, and names them', ['locate'], 'codebaseMapped'),
  agentNode('change', 'Makes the asked-for change in the working directory', ['patch'], 'codeChangeApplied'),
  agentNode('verify', "Runs the working directory's own check once", ['check'], 'buildVerified'),
  typeNode('UserInput', 'entry point'),
  stepNode('locate', 'locate', 'Locates the files the request bears on', ['UserInput'], 'RepoMap', ['file'], ['repo-map'], LOCATE_PROMPT),
  typeNode('RepoMap'),
  stepNode('patch', 'patch', 'Makes the change the request asks for', ['UserInput', 'RepoMap'], 'ChangeSet', ['file'], ['repo-map', 'patch-notes'], PATCH_PROMPT),
  typeNode('ChangeSet'),
  stepNode('check', 'check', "Runs the directory's own check once", ['UserInput'], 'BuildReport', ['shell'], [], CHECK_PROMPT),
  typeNode('BuildReport'),
  goalNode('codebaseMapped', 'The files bearing on the request have been located and named', 'RepoMap'),
  goalNode('codeChangeApplied', 'The asked-for change has been made in the working directory', 'ChangeSet'),
  goalNode('buildVerified', "The directory's own check has been run and reported", 'BuildReport'),
  skillNode('repo-map'),
  skillNode('patch-notes'),
])

export const edges = ref<SmithEdge[]>([
  link('agent:survey', 'out:plan', 'step:locate', 'in:refs', 'PLAN', true),
  link('agent:change', 'out:plan', 'step:patch', 'in:refs', 'PLAN', true),
  link('agent:verify', 'out:plan', 'step:check', 'in:refs', 'PLAN', true),
  link('type:UserInput', 'out:data', 'step:locate', 'in:UserInput', 'TYPE'),
  link('type:UserInput', 'out:data', 'step:patch', 'in:UserInput', 'TYPE'),
  link('type:UserInput', 'out:data', 'step:check', 'in:UserInput', 'TYPE'),
  link('step:locate', 'out:RepoMap', 'type:RepoMap', 'in:data', 'TYPE'),
  link('type:RepoMap', 'out:data', 'step:patch', 'in:RepoMap', 'TYPE'),
  link('step:patch', 'out:ChangeSet', 'type:ChangeSet', 'in:data', 'TYPE'),
  link('step:check', 'out:BuildReport', 'type:BuildReport', 'in:data', 'TYPE'),
  link('step:locate', 'out:goal', 'goal:codebaseMapped', 'in:goal', 'GOAL'),
  link('step:patch', 'out:goal', 'goal:codeChangeApplied', 'in:goal', 'GOAL'),
  link('step:check', 'out:goal', 'goal:buildVerified', 'in:goal', 'GOAL'),
  link('skill:repo-map', 'out:ref', 'step:locate', 'in:refs', 'SKILL', true),
  link('skill:repo-map', 'out:ref', 'step:patch', 'in:refs', 'SKILL', true),
  link('skill:patch-notes', 'out:ref', 'step:patch', 'in:refs', 'SKILL', true),
])

/** Row per agent: the agent, its step, the type it produces, the goal it satisfies. */
const ROWS: Array<{ y: number; dx: Record<string, number> }> = [
  { y: 40, dx: { 'agent:survey': 0, 'type:UserInput': 316, 'step:locate': 640, 'type:RepoMap': 964, 'goal:codebaseMapped': 1264 } },
  { y: 286, dx: { 'agent:change': 0, 'step:patch': 640, 'type:ChangeSet': 964, 'goal:codeChangeApplied': 1264 } },
  { y: 552, dx: { 'agent:verify': 0, 'step:check': 640, 'type:BuildReport': 964, 'goal:buildVerified': 1264 } },
  { y: 812, dx: { 'skill:repo-map': 640, 'skill:patch-notes': 964 } },
]

export function layout(): void {
  for (const n of nodes.value) {
    for (const row of ROWS) {
      const dx = row.dx[n.id]
      if (dx !== undefined) n.position = { x: dx, y: row.y }
    }
  }
}
layout()

export function findNode(id: string | null): SmithNode | undefined {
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

export function setNodeState(id: string, next: NodeState, prog = 0): void {
  const n = findNode(id)
  if (!n) return
  n.data.state = next
  n.data.prog = prog
}

/**
 * The plan the planner assembles. Running `change` reaches through the survey agent's step, because
 * the only producer of RepoMap lives there — the planner binds by type, not by folder.
 */
export function planFor(agent: string): string[] {
  if (agent === 'survey') return ['step:locate']
  if (agent === 'verify') return ['step:check']
  return ['step:locate', 'step:patch']
}

/** A node dropped onto the canvas arrives as an orphan, so it is cloned rather than moved. */
export function cloneNode(id: string, position: { x: number; y: number }): SmithNode | undefined {
  const src = findNode(id)
  if (!src) return undefined
  const copy: SmithNode = JSON.parse(JSON.stringify(src))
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
