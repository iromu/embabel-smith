<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The fleet's topology: the runtimes on the left, the goals they serve on the right, and an
  edge for every runtime-goal pair the dashboard knows. The edge pouring into a goal with a
  run in flight is animated; an unreachable runtime keeps its node, marked down. Picking a
  goal picks the agent the dashboard carries for it.
-->
<template>
  <div class="topology" data-test="agent-topology">
    <div class="vizcap" data-test="viz-cap">
      <b>What it answers:</b> the fleet's shape — which runtime serves which goals, and where runs
      are active right now.
    </div>
    <div class="topology__stage">
      <div v-if="!dashboard || runtimes.length === 0" class="topology__empty" data-test="topology-empty">
        No fleet data yet
      </div>
      <svg v-else :viewBox="`0 0 ${VB_WIDTH} ${height}`" class="topology__svg" role="group" aria-label="Agent topology">
        <text class="topology__col" :x="RT_X" :y="TOP - 16">RUNTIMES</text>
        <text class="topology__col" :x="GOAL_X" :y="TOP - 16">GOALS SERVED</text>

        <path
          v-for="edge in edges"
          :key="`${edge.runtime}->${edge.goal}`"
          class="topology__edge"
          :class="{ 'topology__edge--flow': edge.running, 'topology__edge--dead': edge.dead }"
          :d="edge.path"
        />

        <g v-for="node in runtimeNodes" :key="node.identity" class="topology__rt-group">
          <rect
            class="topology__rt"
            :class="{ 'topology__rt--down': node.reachable === false }"
            :x="RT_X"
            :y="node.y"
            :width="RT_W"
            :height="RT_H"
            rx="10"
          />
          <circle class="topology__dot" :class="dotClass(node.reachable)" :cx="RT_X + 20" :cy="node.y + 18" r="4" />
          <text class="topology__name" :x="RT_X + 32" :y="node.y + 22">{{ node.identity }}</text>
          <text class="topology__sub" :x="RT_X + 20" :y="node.y + 38">{{ node.state }}</text>
        </g>

        <g
          v-for="node in goalNodes"
          :key="node.goal"
          class="topology__ag-group"
          data-test="topology-goal"
          :data-goal="node.goal"
          role="button"
          tabindex="0"
          :aria-label="`Inspect ${node.goal}`"
          @click="pick(node)"
          @keydown.enter.prevent="pick(node)"
          @keydown.space.prevent="pick(node)"
        >
          <rect class="topology__ag" :x="GOAL_X" :y="node.y" :width="GOAL_W" :height="GOAL_H" rx="10" />
          <circle
            class="topology__dot"
            :class="node.running > 0 ? 'topology__dot--run' : 'topology__dot--idle'"
            :cx="GOAL_X + 20"
            :cy="node.y + 18"
            r="4"
          />
          <text class="topology__name" :x="GOAL_X + 32" :y="node.y + 22">{{ node.goal }}</text>
          <text class="topology__sub" :x="GOAL_X + 32" :y="node.y + 38">{{ node.summary }}</text>
        </g>
      </svg>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import type { AgentView, DashboardView, RuntimeEntry } from '../api/types'

const props = defineProps<{ dashboard: DashboardView | null; runtimes: RuntimeEntry[] }>()

const emit = defineEmits<{ select: [agent: AgentView] }>()

const VB_WIDTH = 720
const TOP = 44
const RT_X = 16
const RT_W = 160
const RT_H = 48
const RT_GAP = 64
const GOAL_X = 470
const GOAL_W = 225
const GOAL_H = 46
const GOAL_GAP = 58

const height = computed(() => {
  const goals = props.dashboard?.agents.length ?? 0
  const uniqueGoals = new Set((props.dashboard?.agents ?? []).map((agent) => agent.goal)).size
  const rows = Math.max(props.runtimes.length * RT_GAP, uniqueGoals * GOAL_GAP, goals * 20)
  return TOP + rows + 24
})

const runtimeNodes = computed(() =>
  props.runtimes.map((runtime, index) => ({
    identity: runtime.identity,
    reachable: runtime.reachable,
    state: runtimeState(runtime),
    y: TOP + index * RT_GAP,
  })),
)

// The node's sub-line names how the runtime reached the registry and where it stands, as
// in the mock: "pulled · up", "pushed · up", "pulled · unreachable".
function runtimeState(runtime: RuntimeEntry): string {
  const via = runtime.registeredVia.includes('SELF') ? 'pushed' : 'pulled'
  if (runtime.reachable === null) return 'probing…'
  return runtime.reachable ? `${via} · up` : `${via} · unreachable`
}

const goalNodes = computed(() => {
  const agents = props.dashboard?.agents ?? []
  const byGoal = new Map<string, AgentView[]>()
  for (const agent of agents) {
    const list = byGoal.get(agent.goal) ?? []
    list.push(agent)
    byGoal.set(agent.goal, list)
  }
  let index = 0
  const nodes: { goal: string; running: number; summary: string; y: number }[] = []
  for (const [goal, list] of byGoal) {
    const running = list.reduce((sum, agent) => sum + agent.running, 0)
    const summary = list
      .slice(0, 2)
      .map((agent) => `${agent.runtime} ${agent.running} run · ${agent.completed} done`)
      .join(' · ')
    nodes.push({ goal, running, summary, y: TOP + index * GOAL_GAP })
    index++
  }
  return nodes
})

const edges = computed(() => {
  const agents = props.dashboard?.agents ?? []
  const out: { runtime: string; goal: string; running: boolean; dead: boolean; path: string }[] = []
  for (const agent of agents) {
    const runtime = runtimeNodes.value.find((node) => node.identity === agent.runtime)
    const goal = goalNodes.value.find((node) => node.goal === agent.goal)
    if (!runtime || !goal) continue
    const x1 = RT_X + RT_W
    const y1 = runtime.y + RT_H / 2
    const x2 = GOAL_X
    const y2 = goal.y + GOAL_H / 2
    out.push({
      runtime: agent.runtime,
      goal: agent.goal,
      running: agent.running > 0,
      dead: runtime.reachable === false,
      path: `M ${x1} ${y1} C ${x1 + 110} ${y1}, ${x2 - 110} ${y2}, ${x2} ${y2}`,
    })
  }
  return out
})

function dotClass(reachable: boolean | null): string {
  if (reachable === null) return 'topology__dot--unknown'
  return reachable ? 'topology__dot--up' : 'topology__dot--down'
}

function pick(node: { goal: string }): void {
  const agents = (props.dashboard?.agents ?? []).filter((agent) => agent.goal === node.goal)
  const best = agents.find((agent) => agent.running > 0) ?? agents[0]
  if (best) emit('select', best)
}
</script>
