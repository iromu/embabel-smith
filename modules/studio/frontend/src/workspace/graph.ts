/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import { ref } from 'vue'

import { loadStoredAgentsPack, loadStoredPack } from '../api/client'
import { layoutFlow } from '../compose/model'
import type { ComposeActionSpec, ComposeAgentsPack, ComposePack } from '../compose/model'
import { liveError } from '../composables/useStudioData'
import { edges, nodes, state } from '../composables/useWorkspace'
import { isFrameworkType, link, MODEL_ROLES, shortTypeName } from './model'
import type { Field, PortKind, EmbabelSmithEdge, EmbabelSmithNode } from './model'

/** The pack the canvas draws, kept so a run simulates from the graph on screen rather than a re-fetch. */
export const loadedPack = ref<ComposePack | null>(null)

/**
 * The validation findings the last load returned, reset and refilled by both load functions so the
 * open report can say what the store found about the spec it just drew.
 */
export const loadWarnings = ref<string[]>([])

/** A description the DTO does not carry stays empty rather than becoming a sentence about itself. */
function text(value: string | undefined): string {
  return value ?? ''
}

function stepNode(step: ComposeActionSpec, agentName?: string): EmbabelSmithNode {
  const ins = step.inputTypeNames ?? []
  const groups = step.toolGroups ?? []
  const refs = step.references ?? []
  const fields: Field[] = [
    // The model role and temperature are not pack data — they are the run's globals, so they stay
    // bound to the workspace rather than frozen into the pack.
    { key: 'model', label: 'model role', kind: 'select', bind: 'modelRole', options: MODEL_ROLES },
    { key: 'temperature', label: 'temperature', kind: 'mono', bind: 'temperature' },
    { key: 'toolGroups', label: 'tool groups', kind: 'chips', value: groups.join(', '), resolvesTo: 'toolGroups' },
    // Unbound on purpose: a bound prompt renders the request the workspace holds, and a real pack's
    // step prompt is the pack's own text.
    { key: 'prompt', label: 'prompt', kind: 'area', value: text(step.prompt) },
  ]
  return {
    // Namespaced by the agent so two members of an agents-pack may share a step name without
    // colliding; a lone pack keeps the flat `step:<name>` id.
    id: agentName !== undefined ? `step:${agentName}:${step.name}` : `step:${step.name}`,
    type: 'embabel-smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'step',
      title: step.name,
      desc: text(step.description),
      meta: [
        ['inputs', ins.map(shortTypeName).join(', ') || '—'],
        ['output', shortTypeName(step.outputTypeName)],
      ],
      // Handles keep the name the pack wrote — an edge stays type-compatible by its handle id —
      // while the label shows the short name, so an FQN does not stretch a card's row.
      in: [
        // A step inside an agents-pack is planned by its agent: the dashed PLAN edge from the agent
        // node lands here. A lone pack has no agent node, so its steps carry no plan port.
        ...(agentName !== undefined ? [{ id: 'in:plan', label: 'plan', kind: 'PLAN' as PortKind }] : []),
        ...ins.map((t) => ({ id: `in:${t}`, label: shortTypeName(t), kind: 'TYPE' as PortKind })),
        ...(refs.length ? [{ id: 'in:refs', label: 'references', kind: 'SKILL' as PortKind }] : []),
      ],
      out: [{ id: `out:${step.outputTypeName}`, label: shortTypeName(step.outputTypeName), kind: 'TYPE' as PortKind }],
      fields,
      state: 'idle',
      prog: 0,
      chips: groups.length ? [...groups] : ['no tools'],
    },
  }
}

/**
 * A domain type as its own node, so a fan-out through a type reads as one node with many consumers
 * rather than as edges jumping between steps. Its handles carry the type name, like every other
 * handle in the graph, which is what keeps a drawn edge type-compatible.
 */
function typeNode(
  name: string,
  description: string,
  producer: string,
  consumers: string[],
  feedsGoal: boolean,
  framework = false,
): EmbabelSmithNode {
  return {
    id: `type:${name}`,
    type: 'embabel-smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'type',
      title: name,
      desc: description,
      meta: [
        ['type', name],
        ['produced by', producer || '—'],
        ...(framework ? ([['origin', 'embabel framework']] as Array<[string, string]>) : []),
      ],
      in: [{ id: `in:${name}`, label: name, kind: 'TYPE' as PortKind }],
      out: [{ id: `out:${name}`, label: name, kind: 'TYPE' as PortKind }],
      fields: [],
      state: 'idle',
      prog: 0,
      // A type with no step consumers is terminal — unless it is the goal's output type, whose edge
      // hangs off this node, so it is not a leaf.
      chips: consumers.length
        ? [`${consumers.length} consumer${consumers.length === 1 ? '' : 's'}`]
        : feedsGoal
          ? ['goal output']
          : ['terminal'],
    },
  }
}

function entryNode(name: string, description: string, consumers: string[], sample?: string): EmbabelSmithNode {
  const short = shortTypeName(name)
  const isUserInput = short === 'UserInput'
  const fields: Field[] = isUserInput
    ? [{ key: 'request', label: 'user input', kind: 'area', bind: 'request', inline: true, placeholder: sample }]
    : []
  return {
    id: `type:${name}`,
    type: 'embabel-smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'entry',
      title: short,
      desc: description || (isUserInput ? 'The run starts here — the text typed on this card is the request.' : ''),
      meta: [
        ['type', name],
        ['origin', 'embabel framework'],
      ],
      in: [],
      out: [{ id: `out:${name}`, label: short, kind: 'TYPE' as PortKind }],
      fields,
      state: 'idle',
      prog: 0,
      chips: isUserInput
        ? ['entry point']
        : consumers.length
          ? [`${consumers.length} consumer${consumers.length === 1 ? '' : 's'}`]
          : ['framework'],
    },
  }
}

/**
 * A skill a step references, as its own node. The pack DTO carries the skill's name and nothing
 * else — the skills directory is not part of the stored aggregate — so the description stays empty
 * and the one meta row names the steps that read it.
 */
function skillNode(name: string, readers: string[]): EmbabelSmithNode {
  return {
    id: `skill:${name}`,
    type: 'embabel-smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'skill',
      title: name,
      desc: '',
      meta: [['read by', readers.join(', ')]],
      in: [],
      out: [{ id: 'out:ref', label: 'read by', kind: 'SKILL' as PortKind }],
      fields: [],
      state: 'idle',
      prog: 0,
      chips: [],
    },
  }
}

/** The skills the steps reference, each named once, in the order the steps first name them. */
function referencedSkills(steps: ComposeActionSpec[]): string[] {
  const names: string[] = []
  for (const s of steps) {
    for (const r of s.references ?? []) {
      if (!names.includes(r)) names.push(r)
    }
  }
  return names
}

function agentNode(member: ComposePack): EmbabelSmithNode {
  const name = member.manifest.name
  const steps = member.steps ?? []
  const planner = member.manifest.defaultPlanner
  return {
    id: `agent:${name}`,
    type: 'embabel-smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'agent',
      title: name,
      desc: '',
      meta: [
        ['planner', planner || '—'],
        ['version', member.manifest.version],
        ['steps', String(steps.length)],
      ],
      in: [],
      out: [{ id: 'out:plan', label: 'plan', kind: 'PLAN' as PortKind }],
      fields: [],
      state: 'idle',
      prog: 0,
      chips: planner ? [planner] : ['agent'],
    },
  }
}

function goalNode(pack: ComposePack): EmbabelSmithNode {
  return {
    id: `goal:${pack.goal.name}`,
    type: 'embabel-smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'goal',
      title: pack.goal.name,
      desc: text(pack.goal.description),
      meta: [
        ['output type', pack.goal.outputTypeName],
        ['export', String(pack.goal.export)],
      ],
      in: [{ id: `in:${pack.goal.outputTypeName}`, label: pack.goal.outputTypeName, kind: 'TYPE' as PortKind }],
      out: [],
      fields: [{ key: 'export', label: 'export', kind: 'toggle', value: pack.goal.export }],
      state: 'idle',
      prog: 0,
      chips: ['goal'],
    },
  }
}

/**
 * The types the graph names. Declared types come first, in the pack's own order, then any type a
 * step mentions without declaring and the goal's own output type — a pack read from an older store
 * still gets a node for it rather than a dangling edge. Framework types are kept too: they become
 * entry nodes when a step reads one, type nodes otherwise.
 */
function domainTypes(pack: ComposePack): string[] {
  const names: string[] = []
  const add = (n: string | undefined) => {
    if (n && !names.includes(n)) names.push(n)
  }
  for (const t of pack.types ?? []) add(t.name)
  for (const s of pack.steps ?? []) {
    add(s.outputTypeName)
    for (const i of s.inputTypeNames ?? []) add(i)
  }
  // The goal edge names the goal's output type, so it must be enumerated even when no step
  // produces it and no declaration names it — or the edge dangles off a node that does not exist.
  add(pack.goal.outputTypeName)
  return names
}

export function packToGraph(pack: ComposePack): { nodes: EmbabelSmithNode[]; edges: EmbabelSmithEdge[] } {
  const steps = pack.steps ?? []
  const types = domainTypes(pack)
  const skills = referencedSkills(steps)
  const declared = new Map((pack.types ?? []).map((t) => [t.name, text(t.description)]))
  const producerOf = new Map<string, string>()
  for (const s of steps) {
    if (s.outputTypeName && !producerOf.has(s.outputTypeName)) producerOf.set(s.outputTypeName, s.name)
  }

  const graphNodes: EmbabelSmithNode[] = steps.map((s) => stepNode(s))
  // A framework type is an entry only when the runtime supplies it into the graph — some step reads
  // it and no step produces it. A framework type a step outputs (BackgroundMessage, the usual goal
  // output) is a type node; an entry badge would claim a start the run does not have.
  const produced = new Set(producerOf.keys())
  const consumed = new Set(steps.flatMap((s) => s.inputTypeNames ?? []))
  for (const name of types) {
    const consumers = steps.filter((s) => (s.inputTypeNames ?? []).includes(name)).map((s) => s.name)
    const entry = isFrameworkType(name) && consumed.has(name) && !produced.has(name)
    graphNodes.push(
      entry
        ? entryNode(name, declared.get(name) ?? '', consumers, pack.manifest?.sampleInput)
        : typeNode(name, declared.get(name) ?? '', producerOf.get(name) ?? '', consumers, name === pack.goal.outputTypeName, isFrameworkType(name)),
    )
  }
  for (const name of skills) {
    const readers = steps.filter((s) => (s.references ?? []).includes(name)).map((s) => s.name)
    graphNodes.push(skillNode(name, readers))
  }
  graphNodes.push(goalNode(pack))

  const graphEdges: EmbabelSmithEdge[] = []
  for (const name of types) {
    const producer = producerOf.get(name)
    if (producer !== undefined) {
      graphEdges.push(link(`step:${producer}`, `out:${name}`, `type:${name}`, `in:${name}`, 'TYPE'))
    }
    for (const s of steps) {
      if ((s.inputTypeNames ?? []).includes(name)) {
        graphEdges.push(link(`type:${name}`, `out:${name}`, `step:${s.name}`, `in:${name}`, 'TYPE'))
      }
    }
  }
  for (const name of skills) {
    for (const s of steps) {
      if ((s.references ?? []).includes(name)) {
        graphEdges.push(link(`skill:${name}`, 'out:ref', `step:${s.name}`, 'in:refs', 'SKILL', true))
      }
    }
  }
  // The goal hangs off the type node that carries its output type, wired by type name like every
  // other edge: the type the run returns is what achieves the goal.
  graphEdges.push(link(`type:${pack.goal.outputTypeName}`, `out:${pack.goal.outputTypeName}`, `goal:${pack.goal.name}`, `in:${pack.goal.outputTypeName}`, 'TYPE'))

  const at = layoutFlow(
    graphNodes.map((n) => ({ id: n.id })),
    graphEdges.map((e) => ({ id: e.id, source: e.source, target: e.target })),
  )
  for (const n of graphNodes) {
    const p = at[n.id]
    if (p) n.position = p
  }
  return { nodes: graphNodes, edges: graphEdges }
}

export function agentsPackToGraph(pack: ComposeAgentsPack): { nodes: EmbabelSmithNode[]; edges: EmbabelSmithEdge[] } {
  const members = pack.agents ?? []
  const graphNodes: EmbabelSmithNode[] = []
  const graphEdges: EmbabelSmithEdge[] = []

  const allSteps: Array<{ id: string; step: ComposeActionSpec }> = []
  const typeNames: string[] = []
  const skillNames: string[] = []
  const addType = (n: string | undefined) => {
    if (n && !typeNames.includes(n)) typeNames.push(n)
  }
  const addSkill = (n: string | undefined) => {
    if (n && !skillNames.includes(n)) skillNames.push(n)
  }
  // The first step that produces a type is its producer; a type two members produce keeps the first.
  // producerOf feeds the edges (a namespaced step id); producerName feeds the card's meta row.
  const producerOf = new Map<string, string>()
  const producerName = new Map<string, string>()
  const declared = new Map<string, string>()

  for (const member of members) {
    const agentName = member.manifest.name
    for (const t of member.types ?? []) {
      if (!declared.has(t.name)) declared.set(t.name, text(t.description))
      addType(t.name)
    }
    graphNodes.push(agentNode(member))
    for (const s of member.steps ?? []) {
      const stepId = `step:${agentName}:${s.name}`
      allSteps.push({ id: stepId, step: s })
      graphNodes.push(stepNode(s, agentName))
      if (s.outputTypeName && !producerOf.has(s.outputTypeName)) {
        producerOf.set(s.outputTypeName, stepId)
        producerName.set(s.outputTypeName, s.name)
      }
      addType(s.outputTypeName)
      for (const i of s.inputTypeNames ?? []) addType(i)
      for (const r of s.references ?? []) addSkill(r)
    }
    // The member's goal edge names its output type the same way the single-pack goal edge does.
    addType(member.goal?.outputTypeName)
  }

  // The entry node's ghost example is the first agent's sample input — the first agent is the one
  // that takes the operator's UserInput.
  const sample = members[0]?.manifest.sampleInput
  const goalOutputTypes = new Set(
    members.map((m) => m.goal?.outputTypeName).filter((n): n is string => typeof n === 'string' && n !== ''),
  )
  // The same entry rule as the single-pack graph: a framework type is an entry only when a step
  // reads it and no step produces it.
  const producedTypes = new Set(producerOf.keys())
  const consumedTypes = new Set(allSteps.flatMap((s) => s.step.inputTypeNames ?? []))
  for (const name of typeNames) {
    const consumers = allSteps.filter((s) => (s.step.inputTypeNames ?? []).includes(name)).map((s) => s.id)
    const entry = isFrameworkType(name) && consumedTypes.has(name) && !producedTypes.has(name)
    graphNodes.push(
      entry
        ? entryNode(name, declared.get(name) ?? '', consumers, sample)
        : typeNode(name, declared.get(name) ?? '', producerName.get(name) ?? '', consumers, goalOutputTypes.has(name), isFrameworkType(name)),
    )
  }
  for (const name of skillNames) {
    const readers = allSteps.filter((s) => (s.step.references ?? []).includes(name)).map((s) => s.step.name)
    graphNodes.push(skillNode(name, readers))
  }
  for (const member of members) {
    if (member.goal) graphNodes.push(goalNode(member))
  }

  // The agent plans through its steps: one dashed PLAN edge from the agent's out-port to each step.
  for (const member of members) {
    const agentName = member.manifest.name
    for (const s of member.steps ?? []) {
      graphEdges.push(link(`agent:${agentName}`, 'out:plan', `step:${agentName}:${s.name}`, 'in:plan', 'PLAN', true))
    }
  }
  // Type edges follow the names: a producer feeds the type node, and the type node feeds every
  // consumer — across agent boundaries, which is what makes a hand-off type one shared node.
  for (const name of typeNames) {
    const producer = producerOf.get(name)
    if (producer !== undefined) {
      graphEdges.push(link(producer, `out:${name}`, `type:${name}`, `in:${name}`, 'TYPE'))
    }
    for (const s of allSteps) {
      if ((s.step.inputTypeNames ?? []).includes(name)) {
        graphEdges.push(link(`type:${name}`, `out:${name}`, s.id, `in:${name}`, 'TYPE'))
      }
    }
  }
  for (const name of skillNames) {
    for (const s of allSteps) {
      if ((s.step.references ?? []).includes(name)) {
        graphEdges.push(link(`skill:${name}`, 'out:ref', s.id, 'in:refs', 'SKILL', true))
      }
    }
  }
  // Each member's goal hangs off the type node that carries its output type.
  for (const member of members) {
    const outputType = member.goal?.outputTypeName
    if (outputType) {
      graphEdges.push(link(`type:${outputType}`, `out:${outputType}`, `goal:${member.goal.name}`, `in:${outputType}`, 'TYPE'))
    }
  }

  const at = layoutFlow(
    graphNodes.map((n) => ({ id: n.id })),
    graphEdges.map((e) => ({ id: e.id, source: e.source, target: e.target })),
  )
  for (const n of graphNodes) {
    const p = at[n.id]
    if (p) n.position = p
  }
  return { nodes: graphNodes, edges: graphEdges }
}

/** Same shape as `useStudioData`'s private reporter, so a failure here reads like a failure there. */
function fail(what: string, e: unknown): void {
  liveError.value = `${what}: ${e instanceof Error ? e.message : String(e)}`
}

/**
 * The unprojected graph on the canvas, held so the toggle can give the original back: the projection
 * is a view of it, never a replacement — showing the types again restores the graph and the layout
 * exactly as they were before the contraction.
 */
let fullGraph: { nodes: EmbabelSmithNode[]; edges: EmbabelSmithEdge[] } | null = null
/** Where the nodes sat before the projection reflowed them, so showing gives the layout back. */
let shownPositions: Map<string, { x: number; y: number }> | null = null

// The refs carry the new graph before publish() so the extras pass never mistakes the outgoing
// graph's nodes for dropped copies.
function install(graph: { nodes: EmbabelSmithNode[]; edges: EmbabelSmithEdge[] }): void {
  fullGraph = graph
  shownPositions = null
  nodes.value = [...graph.nodes]
  edges.value = graph.edges
  publish()
}

// Nodes the canvas gained on its own ride along in both projections — they are the user's, not the pack's.
function publish(): void {
  if (fullGraph === null) return
  const full = fullGraph
  // Compared by id, not by object: the canvas reads its nodes through Vue's reactive proxies while
  // the installed graph holds the raw objects, so a reference check would never match.
  const extras = nodes.value.filter((n) => !full.nodes.some((m) => m.id === n.id))
  if (!state.hideTypes) {
    if (shownPositions !== null) {
      for (const n of full.nodes) {
        const p = shownPositions.get(n.id)
        if (p !== undefined) n.position = p
      }
      shownPositions = null
    }
    nodes.value = [...full.nodes, ...extras]
    edges.value = full.edges
    return
  }
  shownPositions ??= new Map(
    full.nodes.map((n) => [n.id, { ...n.position }]),
  )
  const view = projectWithoutTypes(full.nodes, full.edges)
  nodes.value = [...view.nodes, ...extras]
  edges.value = view.edges
}

function projectWithoutTypes(
  graphNodes: EmbabelSmithNode[],
  graphEdges: EmbabelSmithEdge[],
): { nodes: EmbabelSmithNode[]; edges: EmbabelSmithEdge[] } {
  const typeIds = new Set(
    graphNodes.filter((n) => n.data.kind === 'type').map((n) => n.id),
  )
  const keep = graphNodes.filter((n) => !typeIds.has(n.id))
  const direct = graphEdges.filter((e) => !typeIds.has(e.source) && !typeIds.has(e.target))
  // A path through types is contracted hop by hop: from each edge that enters a type from a node
  // that stays, walk forward through the type chain until it lands on a node that stays, and wire
  // that pair directly. The seen set stops a cycle, which a DAG cannot have but a hand-built graph
  // could.
  const bypass = new Map<string, EmbabelSmithEdge>()
  const walk = (fromId: string, fromHandle: string, typeId: string, seen: Set<string>): void => {
    if (seen.has(typeId)) return
    seen.add(typeId)
    for (const e of graphEdges) {
      if (e.source !== typeId) continue
      if (typeIds.has(e.target)) walk(fromId, fromHandle, e.target, seen)
      else bypass.set(e.id, link(fromId, fromHandle, e.target, e.targetHandle, 'TYPE'))
    }
  }
  for (const e of graphEdges) {
    if (typeIds.has(e.source) || !typeIds.has(e.target)) continue
    walk(e.source, e.sourceHandle, e.target, new Set())
  }
  const edges = [...direct, ...bypass.values()]
  const at = layoutFlow(
    keep.map((n) => ({ id: n.id })),
    edges.map((e) => ({ id: e.id, source: e.source, target: e.target })),
  )
  for (const n of keep) {
    const p = at[n.id]
    if (p) n.position = p
  }
  return { nodes: keep, edges }
}

export function toggleHideTypes(): void {
  state.hideTypes = !state.hideTypes
  if (fullGraph === null) {
    // Nothing was ever installed — the demo graph is on the canvas, and it is the graph to project from.
    fullGraph = { nodes: nodes.value, edges: edges.value }
  }
  publish()
}

/**
 * Drops the installed graph and the saved layout, returning the module to boot: the next toggle
 * captures whatever the canvas holds. A caller that swaps the canvas graph out from under the
 * module must say so here, or the stale install would project over a canvas it no longer describes.
 */
export function forgetInstalledGraph(): void {
  fullGraph = null
  shownPositions = null
}

export function isProjectedOut(id: string): boolean {
  if (!state.hideTypes || fullGraph === null) return false
  return fullGraph.nodes.some((n) => n.id === id && n.data.kind === 'type')
}

export async function loadPackGraph(name: string): Promise<boolean> {
  loadWarnings.value = []
  let pack: ComposePack | null = null
  try {
    const res = await loadStoredPack(name)
    if (res.error) {
      liveError.value = `pack ${name}: ${res.error}`
      return false
    }
    pack = res.pack
    loadWarnings.value = res.warnings ?? []
  } catch (e) {
    fail('pack', e)
    return false
  }
  if (!pack) {
    liveError.value = `pack ${name}: the store returned no pack`
    return false
  }
  const graph = packToGraph(pack)
  install(graph)
  loadedPack.value = pack
  state.pack = name
  // A selection is an id, and ids are per-pack: keep it only if the node survived the reload.
  if (state.selected !== null && !graph.nodes.some((n) => n.id === state.selected)) state.selected = null
  return true
}

// loadedPack is cleared because the save and export buttons gate on it, and the backend offers
// neither for an agents-pack.
export async function loadAgentsPackGraph(name: string): Promise<boolean> {
  loadWarnings.value = []
  let pack: ComposeAgentsPack | null = null
  try {
    const res = await loadStoredAgentsPack(name)
    if (res.error) {
      liveError.value = `agents-pack ${name}: ${res.error}`
      return false
    }
    pack = res.pack
    loadWarnings.value = res.warnings ?? []
  } catch (e) {
    fail('agents-pack', e)
    return false
  }
  if (!pack) {
    liveError.value = `agents-pack ${name}: the store returned no agents-pack`
    return false
  }
  const graph = agentsPackToGraph(pack)
  install(graph)
  loadedPack.value = null
  state.pack = name
  // A selection is an id, and ids are per-pack: keep it only if the node survived the reload.
  if (state.selected !== null && !graph.nodes.some((n) => n.id === state.selected)) state.selected = null
  return true
}
