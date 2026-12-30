<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The control room's map, in the Kiali grammar the POC measured against real Kiali: circular
  health-ring nodes — server glyphs for the runtimes, target glyphs for the goals — each
  carrying a count badge, joined by bezier edges whose width grows with traffic volume and
  which pour a particle into a goal with a run in flight. Every edge carries a wide invisible
  hit area, so clicking it opens the agent; clicking a runtime focuses its neighbourhood;
  clicking a goal opens its step plans. Hovering lights a neighbourhood transiently, the
  standing selection keeps its light, and zoom scales the canvas.
-->
<template>
  <div class="cr-topo" data-test="control-topology">
    <div class="cr-topo__bar">
      <span class="cr-topo__status" data-test="topo-status">{{ statusText }}</span>
      <span class="cr-topo__tools">
        <button class="cr-topo__tool" data-test="topo-zoom-out" title="zoom out" aria-label="Zoom out" @click="zoomOut">−</button>
        <button class="cr-topo__tool" data-test="topo-zoom-in" title="zoom in" aria-label="Zoom in" @click="zoomIn">+</button>
        <button class="cr-topo__tool" data-test="topo-zoom-fit" title="reset zoom" aria-label="Reset zoom" @click="zoom = 1">fit</button>
        <button v-if="selected" class="cr-topo__tool" data-test="topo-clear" aria-label="Clear selection" @click="$emit('clear')">clear</button>
      </span>
    </div>
    <div class="cr-topo__chips">
      <span class="cr-topo__chips-k">runtimes</span>
      <button
        v-for="id in runtimeIds"
        :key="'chip-' + id"
        class="cr-chip"
        :class="{ 'cr-chip--active': selected?.kind === 'rt' && selected.id === id }"
        data-test="topo-rt-chip"
        :data-id="id"
        :title="id"
        @click="$emit('select', 'rt', id)"
      >{{ short(id, 26) }}</button>
    </div>
    <div class="cr-topo__stage">
      <svg :viewBox="viewBox" class="cr-topo__svg" role="group" aria-label="Runtime and goal topology">
        <text class="cr-topo__col" :x="RT_CX" :y="TOP - 16" text-anchor="middle">RUNTIMES</text>
        <text class="cr-topo__col" :x="GOAL_CX" :y="TOP - 16" text-anchor="middle">GOALS SERVED</text>

        <path
          v-for="edge in edges"
          :key="'edge-' + edge.key"
          class="cr-topo__edge"
          :class="edgeClass(edge)"
          :d="edge.d"
          :stroke-width="edge.width"
        />
        <circle
          v-for="edge in edges.filter((candidate) => candidate.running)"
          :key="'particle-' + edge.key"
          class="cr-topo__particle"
          r="3.5"
        >
          <animateMotion dur="1.8s" repeatCount="indefinite" :path="edge.d" />
        </circle>
        <path
          v-for="edge in edges"
          :key="'hit-' + edge.key"
          class="cr-topo__hit"
          :class="{ 'cr-topo__hit--dim': !edgeOn(edge) }"
          :d="edge.d"
          :title="edge.title"
          role="button"
          tabindex="0"
          :aria-label="edge.title"
          @click="$emit('openAgent', edge.runtime, edge.goal)"
          @keydown.enter.prevent="$emit('openAgent', edge.runtime, edge.goal)"
          @keydown.space.prevent="$emit('openAgent', edge.runtime, edge.goal)"
        />
        <text
          v-for="edge in edges"
          :key="'label-' + edge.key"
          class="cr-topo__label"
          :class="{ 'cr-topo__label--shown': labelShown(edge) }"
          :x="(edge.x1 + edge.x2) / 2"
          :y="(edge.y1 + edge.y2) / 2 - 6"
          text-anchor="middle"
        >
          {{ edge.label }}
        </text>

        <g
          v-for="node in runtimeNodes"
          :key="'rt-' + node.id"
          class="cr-topo__node"
          :class="{ 'cr-topo__node--dim': nodeDim('rt', node.id) }"
          data-test="topo-rt-node"
          :data-id="node.id"
          role="button"
          tabindex="0"
          :aria-label="`Focus runtime ${node.id}`"
          @click="$emit('select', 'rt', node.id)"
          @keydown.enter.prevent="$emit('select', 'rt', node.id)"
          @keydown.space.prevent="$emit('select', 'rt', node.id)"
          @mouseenter="hovered = { kind: 'rt', id: node.id }"
          @mouseleave="hovered = null"
        >
          <circle class="cr-topo__ring" :class="'cr-ring--' + node.health" :cx="RT_CX" :cy="node.cy" :r="R" />
          <g class="cr-topo__glyph">
            <rect :x="RT_CX - 9" :y="node.cy - 8" width="18" height="7" rx="2" />
            <rect :x="RT_CX - 9" :y="node.cy + 1" width="18" height="7" rx="2" />
            <circle :cx="RT_CX + 5" :cy="node.cy - 4.5" r="1.3" />
            <circle :cx="RT_CX + 5" :cy="node.cy + 4.5" r="1.3" />
          </g>
          <circle class="cr-topo__badge" :cx="RT_CX + R * 0.72" :cy="node.cy - R * 0.72" r="9" />
          <text class="cr-topo__badge-t" :x="RT_CX + R * 0.72" :y="node.cy - R * 0.72 + 3" text-anchor="middle">
            {{ node.servedCount }}
          </text>
          <text class="cr-topo__name" :x="RT_CX" :y="node.cy + R + 16" text-anchor="middle">{{ short(node.id, 20) }}</text>
          <text class="cr-topo__sub" :x="RT_CX" :y="node.cy + R + 29" text-anchor="middle">
            {{ node.servedCount }} goal{{ node.servedCount === 1 ? '' : 's' }}
          </text>
        </g>

        <g
          v-for="node in goalNodes"
          :key="'goal-' + node.goal"
          class="cr-topo__node"
          :class="{ 'cr-topo__node--dim': nodeDim('goal', node.goal) }"
          data-test="topo-goal-node"
          :data-goal="node.goal"
          role="button"
          tabindex="0"
          :aria-label="`Open step plans for ${node.goal}`"
          @click="$emit('openGoal', node.goal)"
          @keydown.enter.prevent="$emit('openGoal', node.goal)"
          @keydown.space.prevent="$emit('openGoal', node.goal)"
          @mouseenter="hovered = { kind: 'goal', id: node.goal }"
          @mouseleave="hovered = null"
        >
          <circle class="cr-topo__ring" :class="'cr-ring--' + node.health" :cx="GOAL_CX" :cy="node.cy" :r="R" />
          <circle class="cr-topo__target" :cx="GOAL_CX" :cy="node.cy" r="9" />
          <circle class="cr-topo__target-core" :cx="GOAL_CX" :cy="node.cy" r="3" />
          <circle class="cr-topo__badge" :cx="GOAL_CX + R * 0.72" :cy="node.cy - R * 0.72" r="9" />
          <text class="cr-topo__badge-t" :x="GOAL_CX + R * 0.72" :y="node.cy - R * 0.72 + 3" text-anchor="middle">
            {{ node.badge }}
          </text>
          <text class="cr-topo__name" :x="GOAL_CX" :y="node.cy + R + 16" text-anchor="middle">{{ short(node.goal, 22) }}</text>
        </g>
      </svg>
    </div>
    <div class="cr-topo__legend">
      <span><i class="cr-lg cr-lg--flow"></i>run in flight</span>
      <span><i class="cr-lg cr-lg--failed"></i>failed runs</span>
      <span><i class="cr-lg cr-lg--dead"></i>runtime down</span>
      <span><i class="cr-lg cr-lg--idle"></i>idle</span>
      <span class="cr-topo__hint">click a goal to open its step plans · click an edge to inspect its agent · click a runtime to focus · esc clears</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'

import type { AgentView, RuntimeEntry } from '../api/types'

interface TopoEdge {
  key: string
  runtime: string
  goal: string
  d: string
  x1: number
  x2: number
  y1: number
  y2: number
  width: string
  state: 'flow' | 'failed' | 'dead' | 'idle'
  running: boolean
  title: string
  label: string
}

interface Focus {
  kind: 'rt' | 'goal'
  id: string
}

const props = defineProps<{
  agents: AgentView[]
  runtimes: RuntimeEntry[]
  selected: { kind: 'rt'; id: string } | null
  activeAgent: { runtime: string; goal: string } | null
}>()

defineEmits<{
  select: [kind: 'rt', id: string]
  openAgent: [runtime: string, goal: string]
  openGoal: [goal: string]
  clear: []
}>()

const VB_W = 960
const TOP = 40
const RT_CX = 78
const GOAL_CX = 852
const R = 24
const CURVE = 160
const RT_GAP = 80
const GOAL_GAP = 68

const hovered = ref<Focus | null>(null)
const zoom = ref(1)

function short(text: string, max: number): string {
  return text.length > max ? text.slice(0, max - 1) + '…' : text
}

// The map names a runtime the dashboard carries even when the registry does not, so every
// edge lands on a node.
const runtimeIds = computed(() => {
  const ids = props.runtimes.map((entry) => entry.identity)
  for (const agent of props.agents) {
    if (!ids.includes(agent.runtime)) {
      ids.push(agent.runtime)
    }
  }
  return ids
})

const goals = computed(() => [...new Set(props.agents.map((agent) => agent.goal))].sort())

const baseHeight = computed(
  () => TOP + Math.max(runtimeIds.value.length * RT_GAP, goals.value.length * GOAL_GAP) + 46,
)

const runtimeNodes = computed(() =>
  runtimeIds.value.map((id, index) => {
    const entry = props.runtimes.find((candidate) => candidate.identity === id) ?? null
    const health =
      entry == null || entry.reachable == null ? 'unknown' : entry.reachable ? 'up' : 'down'
    return {
      id,
      cy: TOP + index * RT_GAP + R,
      health,
      servedCount: props.agents.filter((agent) => agent.runtime === id).length,
    }
  }),
)

const goalNodes = computed(() =>
  goals.value.map((goal, index) => {
    const served = props.agents.filter((agent) => agent.goal === goal)
    const running = served.reduce((sum, agent) => sum + agent.running, 0)
    const failed = served.reduce((sum, agent) => sum + agent.failed, 0)
    return {
      goal,
      cy: TOP + index * GOAL_GAP + R,
      health: running > 0 ? 'run' : failed > 0 ? 'failed' : 'idle',
      badge: served.reduce((sum, agent) => sum + agent.running + agent.completed + agent.failed, 0),
    }
  }),
)

const edges = computed(() => {
  const out: TopoEdge[] = []
  for (const agent of props.agents) {
    const rt = runtimeNodes.value.find((node) => node.id === agent.runtime)
    const goal = goalNodes.value.find((node) => node.goal === agent.goal)
    if (!rt || !goal) continue
    const x1 = RT_CX + R
    const x2 = GOAL_CX - R
    const volume = agent.running + agent.completed + agent.failed
    out.push({
      key: agent.runtime + '/' + agent.goal,
      runtime: agent.runtime,
      goal: agent.goal,
      d: `M ${x1} ${rt.cy} C ${x1 + CURVE} ${rt.cy}, ${x2 - CURVE} ${goal.cy}, ${x2} ${goal.cy}`,
      x1,
      x2,
      y1: rt.cy,
      y2: goal.cy,
      width: (1 + Math.min(3.5, volume / 8)).toFixed(1),
      state: !agent.reachable ? 'dead' : agent.failed > 0 ? 'failed' : agent.running > 0 ? 'flow' : 'idle',
      running: agent.running > 0,
      title:
        `${agent.runtime} → ${agent.goal}: ${agent.running} running ·`
        + ` ${agent.completed} completed · ${agent.failed} failed`,
      label: `${agent.running} run · ${agent.completed} done · ${agent.failed} fail`,
    })
  }
  return out
})

// Hover is transient and lights the neighbourhood; the standing selection keeps its light
// once the pointer leaves.
const active = computed(() => hovered.value ?? props.selected)

function edgeOn(edge: TopoEdge): boolean {
  const focus = active.value
  if (!focus) return true
  return focus.kind === 'rt' ? edge.runtime === focus.id : edge.goal === focus.id
}

const liveNodes = computed(() => {
  const live = new Set<string>()
  const focus = active.value
  if (focus) {
    live.add(focus.kind + ':' + focus.id)
  }
  for (const edge of edges.value) {
    if (!edgeOn(edge)) continue
    live.add('rt:' + edge.runtime)
    live.add('goal:' + edge.goal)
  }
  return live
})

function nodeDim(kind: 'rt' | 'goal', id: string): boolean {
  return active.value != null && !liveNodes.value.has(kind + ':' + id)
}

function edgeClass(edge: TopoEdge): Record<string, boolean> {
  return {
    ['cr-topo__edge--' + edge.state]: true,
    'cr-topo__edge--dim': !edgeOn(edge),
    'cr-topo__edge--selected':
      props.activeAgent != null
      && edge.runtime === props.activeAgent.runtime
      && edge.goal === props.activeAgent.goal,
  }
}

function labelShown(edge: TopoEdge): boolean {
  return active.value != null && edgeOn(edge)
}

const statusText = computed(() => {
  const shown = edges.value.filter(edgeOn).length
  const liveRuntimes = new Set(edges.value.filter(edgeOn).map((edge) => edge.runtime)).size
  const liveGoals = new Set(edges.value.filter(edgeOn).map((edge) => edge.goal)).size
  const focus = active.value
  const base = `${shown} edges · ${liveRuntimes} runtimes · ${liveGoals} goals`
  return focus ? base + ' · selected ' + focus.id : base
})

const viewBox = computed(() => {
  const w = VB_W / zoom.value
  const h = baseHeight.value / zoom.value
  return `${(VB_W - w) / 2} ${(baseHeight.value - h) / 2} ${w} ${h}`
})

function zoomIn(): void {
  zoom.value = Math.min(3, zoom.value * 1.25)
}

function zoomOut(): void {
  zoom.value = Math.max(0.5, zoom.value / 1.25)
}
</script>
