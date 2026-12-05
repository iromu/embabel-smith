/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The bridge from a real pack to the workspace canvas: the backend's own pack DTO
 * (`GET /api/store/packs/{name}`) mapped into the node and edge shapes the canvas draws.
 *
 * {@link packToGraph} is pure — no Vue, no fetch, no store — so it is unit-testable on a hand-built
 * DTO. {@link loadPackGraph} is the only impure half: it fetches, and on success replaces the
 * contents of the workspace's `nodes`/`edges` refs in place, because the views bind to those refs
 * rather than to a value they would re-read.
 *
 * Two rules hold throughout. Nothing is invented: every `desc` comes from a DTO description field,
 * and where the DTO has none the string is empty. And the handle ids keep the compose module's
 * convention (`in:<Type>` / `out:<Type>`), including on the type nodes, so the type check the flow
 * editor applies to a dragged connection stays true of every edge drawn here.
 */

import { ref } from 'vue'

import { loadStoredPack } from '../api/client'
import { INITIAL_TYPES, layoutFlow } from '../compose/model'
import type { ComposeActionSpec, ComposePack } from '../compose/model'
import { liveError } from '../composables/useStudioData'
import { edges, nodes, state } from '../composables/useWorkspace'
import { link, MODEL_ROLES } from './model'
import type { Field, PortKind, SmithEdge, SmithNode } from './model'

/** The pack the canvas draws, kept so a run simulates from the graph on screen rather than a re-fetch. */
export const loadedPack = ref<ComposePack | null>(null)

/** A description the DTO does not carry stays empty rather than becoming a sentence about itself. */
function text(value: string | undefined): string {
  return value ?? ''
}

function stepNode(step: ComposeActionSpec): SmithNode {
  const ins = step.inputTypeNames ?? []
  const groups = step.toolGroups ?? []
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
    id: `step:${step.name}`,
    type: 'smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'step',
      title: step.name,
      desc: text(step.description),
      meta: [
        ['inputs', ins.join(', ') || '—'],
        ['output', step.outputTypeName],
      ],
      in: ins.map((t) => ({ id: `in:${t}`, label: t, kind: 'TYPE' as PortKind })),
      out: [
        { id: `out:${step.outputTypeName}`, label: step.outputTypeName, kind: 'TYPE' as PortKind },
        { id: 'out:goal', label: 'goal', kind: 'GOAL' as PortKind },
      ],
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
): SmithNode {
  return {
    id: `type:${name}`,
    type: 'smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'type',
      title: name,
      desc: description,
      meta: [
        ['type', name],
        ['produced by', producer || '—'],
      ],
      in: [{ id: `in:${name}`, label: name, kind: 'TYPE' as PortKind }],
      out: [{ id: `out:${name}`, label: name, kind: 'TYPE' as PortKind }],
      fields: [],
      state: 'idle',
      prog: 0,
      chips: consumers.length ? [`${consumers.length} consumer${consumers.length === 1 ? '' : 's'}`] : ['terminal'],
    },
  }
}

function goalNode(pack: ComposePack): SmithNode {
  return {
    id: `goal:${pack.goal.name}`,
    type: 'smith',
    position: { x: 0, y: 0 },
    data: {
      kind: 'goal',
      title: pack.goal.name,
      desc: text(pack.goal.description),
      meta: [
        ['output type', pack.goal.outputTypeName],
        ['export', String(pack.goal.export)],
      ],
      in: [{ id: 'in:goal', label: 'achieved by', kind: 'GOAL' as PortKind }],
      out: [],
      fields: [{ key: 'export', label: 'export', kind: 'toggle', value: pack.goal.export }],
      state: 'idle',
      prog: 0,
      chips: ['goal'],
    },
  }
}

/**
 * The types the graph names, minus the ones the runtime already knows at start. Declared types come
 * first, in the pack's own order, then any type a step mentions without declaring — a pack read from
 * an older store still gets a node for it rather than a dangling edge.
 */
function domainTypes(pack: ComposePack): string[] {
  const names: string[] = []
  const add = (n: string | undefined) => {
    if (n && !INITIAL_TYPES.includes(n) && !names.includes(n)) names.push(n)
  }
  for (const t of pack.types ?? []) add(t.name)
  for (const s of pack.steps ?? []) {
    add(s.outputTypeName)
    for (const i of s.inputTypeNames ?? []) add(i)
  }
  return names
}

/**
 * Map a pack DTO onto the canvas graph: one node per action step, one per domain type, one goal.
 * Edges follow the type names, never the drawing — a step feeds the node of the type it produces,
 * that node feeds every step consuming it, and the steps producing the goal's output type are the
 * ones linked to the goal.
 *
 * Positions come from the compose module's dagre layout, the same rules that place a flow the editor
 * re-tidies, so a loaded pack arrives spread across the canvas instead of stacked at the origin.
 */
export function packToGraph(pack: ComposePack): { nodes: SmithNode[]; edges: SmithEdge[] } {
  const steps = pack.steps ?? []
  const types = domainTypes(pack)
  const declared = new Map((pack.types ?? []).map((t) => [t.name, text(t.description)]))
  const producerOf = new Map<string, string>()
  for (const s of steps) {
    if (s.outputTypeName && !producerOf.has(s.outputTypeName)) producerOf.set(s.outputTypeName, s.name)
  }

  const graphNodes: SmithNode[] = steps.map((s) => stepNode(s))
  for (const name of types) {
    const consumers = steps.filter((s) => (s.inputTypeNames ?? []).includes(name)).map((s) => s.name)
    graphNodes.push(typeNode(name, declared.get(name) ?? '', producerOf.get(name) ?? '', consumers))
  }
  graphNodes.push(goalNode(pack))

  const graphEdges: SmithEdge[] = []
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
  for (const s of steps) {
    if (s.outputTypeName === pack.goal.outputTypeName) {
      graphEdges.push(link(`step:${s.name}`, 'out:goal', `goal:${pack.goal.name}`, 'in:goal', 'GOAL'))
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
 * Replace the canvas with the pack stored under `name`. The refs are mutated in place — the views
 * hold these exact refs — and a pack that fails to load leaves the current graph alone with the
 * reason in {@link liveError}. It never throws: the canvas is a view, and a view that cannot load
 * still has to render.
 */
export async function loadPackGraph(name: string): Promise<boolean> {
  let pack: ComposePack | null = null
  try {
    const res = await loadStoredPack(name)
    if (res.error) {
      liveError.value = `pack ${name}: ${res.error}`
      return false
    }
    pack = res.pack
  } catch (e) {
    fail('pack', e)
    return false
  }
  if (!pack) {
    liveError.value = `pack ${name}: the store returned no pack`
    return false
  }
  const graph = packToGraph(pack)
  nodes.value.splice(0, nodes.value.length, ...graph.nodes)
  edges.value.splice(0, edges.value.length, ...graph.edges)
  loadedPack.value = pack
  state.pack = name
  // A selection is an id, and ids are per-pack: keep it only if the node survived the reload.
  if (state.selected !== null && !graph.nodes.some((n) => n.id === state.selected)) state.selected = null
  return true
}
