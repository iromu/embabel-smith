<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  A goal's step plans, drawn in the POC's canvas grammar: one SVG whose left column carries
  the goal's health ring, from which a bezier edge pours into each serving runtime's own
  health-ring node; each row's last run reads as a chain of state-coloured step boxes joined
  by arrowed lines, the step's duration beneath its name. A runtime that never ran reads
  *no run recorded*. Natural pixel size — long chains scroll inside the stage instead of
  shrinking.
-->
<template>
  <section class="cr-goal" data-test="goal-canvas">
    <div class="cr-goal__bar">
      <button class="cr-topo__tool" data-test="goal-back" @click="$emit('close')">← topology</button>
      <div class="cr-goal__title" data-test="goal-title">{{ title }}</div>
    </div>
    <div class="cr-goal__legend">
      <span><i class="cr-sw cr-sw--completed"></i>step completed</span>
      <span><i class="cr-sw cr-sw--running"></i>step running</span>
      <span><i class="cr-sw cr-sw--failed"></i>step failed</span>
      <span><i class="cr-sw cr-sw--idle"></i>step idle / no run</span>
      <span class="cr-goal__hint">esc or ← topology returns to the map</span>
    </div>
    <div v-if="providers.length === 0" class="cr-goal__empty" data-test="goal-empty">
      no runtime serves this goal
    </div>
    <div v-else class="cr-goal__stage">
      <svg :width="width" :height="height" :viewBox="`0 0 ${width} ${height}`" role="img"
           aria-label="Step plans of the runtimes serving the goal">
        <defs>
          <marker id="cr-arrow" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="6"
                  markerHeight="6" orient="auto">
            <path d="M 0 0 L 10 5 L 0 10 z" class="cr-gcanvas__arrow" />
          </marker>
        </defs>

        <!-- the goal's own node, at the vertical centre of the provider rows -->
        <g class="cr-topo__node">
          <circle class="cr-topo__ring" :class="'cr-ring--' + goalRing" :cx="LEFT_CX" :cy="goalCy" :r="R" />
          <circle class="cr-topo__target" :cx="LEFT_CX" :cy="goalCy" r="9" />
          <circle class="cr-topo__target-core" :cx="LEFT_CX" :cy="goalCy" r="3" />
          <text class="cr-topo__name" :x="LEFT_CX" :y="goalCy + R + 16" text-anchor="middle">
            {{ short(goal, 18) }}
          </text>
        </g>

        <template v-for="(provider, index) in providers" :key="provider.runtime">
          <!-- the provider's edge and traffic particle -->
          <path class="cr-topo__edge" :class="'cr-topo__edge--' + providerState(provider)"
                :d="edgeFor(index)" :stroke-width="edgeWidth(provider)">
            <title>{{ providerTitle(provider) }}</title>
          </path>
          <circle v-if="provider.running > 0" class="cr-topo__particle" r="3.5">
            <animateMotion dur="1.8s" repeatCount="indefinite" :path="edgeFor(index)" />
          </circle>

          <!-- the provider's health-ring node -->
          <g class="cr-topo__node">
            <circle class="cr-topo__ring" :class="'cr-ring--' + ringOf(provider)" :cx="RT_CX"
                    :cy="rowCy(index)" :r="20" />
            <g class="cr-topo__glyph">
              <rect :x="RT_CX - 9" :y="rowCy(index) - 8" width="18" height="7" rx="2" />
              <rect :x="RT_CX - 9" :y="rowCy(index) + 1" width="18" height="7" rx="2" />
              <circle :cx="RT_CX + 5" :cy="rowCy(index) - 4.5" r="1.3" />
              <circle :cx="RT_CX + 5" :cy="rowCy(index) + 4.5" r="1.3" />
            </g>
            <text class="cr-topo__name" :x="RT_CX" :y="rowCy(index) + 34" text-anchor="middle">
              {{ short(provider.runtime, 15) }}
            </text>
          </g>

          <!-- the row's last run as a chain of step boxes -->
          <line v-if="chainFor(provider)" class="cr-gcanvas__edge" :x1="RT_CX + 20"
                :y1="rowCy(index)" :x2="CHAIN_X" :y2="rowCy(index)" />
          <template v-if="chainFor(provider)">
            <template v-for="(step, stepIndex) in chainFor(provider)" :key="stepIndex">
              <line v-if="stepIndex > 0" class="cr-gcanvas__edge"
                    :x1="CHAIN_X + (stepIndex - 1) * STEP_PITCH + STEP_W" :y1="rowCy(index)"
                    :x2="CHAIN_X + stepIndex * STEP_PITCH" :y2="rowCy(index)" />
              <rect class="cr-gcanvas__step" :class="'cr-gcanvas__step--' + stepClass(step.state)"
                    :x="CHAIN_X + stepIndex * STEP_PITCH" :y="rowCy(index) - STEP_H / 2"
                    :width="STEP_W" :height="STEP_H" rx="8" data-test="goal-step">
                <title>{{ step.name }} · {{ step.state }}{{ fmtDur(step) ? ' · ' + fmtDur(step) : '' }}</title>
              </rect>
              <text class="cr-gcanvas__stept" :x="CHAIN_X + stepIndex * STEP_PITCH + 8"
                    :y="rowCy(index) - STEP_H / 2 + 14">{{ short(step.name, 16) }}</text>
              <text v-if="fmtDur(step)" class="cr-gcanvas__stepd"
                    :x="CHAIN_X + stepIndex * STEP_PITCH + 8"
                    :y="rowCy(index) - STEP_H / 2 + 27">{{ fmtDur(step) }}</text>
            </template>
          </template>
          <text v-else class="cr-topo__sub" :x="CHAIN_X" :y="rowCy(index) + 4" data-test="goal-norun">
            no run recorded
          </text>
        </template>
      </svg>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import type { AgentView, RunFlowView, RuntimeEntry, StepView } from '../api/types'

const props = defineProps<{
  goal: string
  providers: AgentView[]
  runtimes: RuntimeEntry[]
  /** The providers' last-run flows keyed by runtime identity; absent when never run or degraded. */
  flows: Record<string, RunFlowView>
}>()

defineEmits<{ close: [] }>()

const R = 24
const ROW_H = 92
const TOP = 30
const LEFT_CX = 64
const RT_CX = 190
const CHAIN_X = 250
const STEP_W = 132
const STEP_H = 34
const STEP_GAP = 44
const STEP_PITCH = STEP_W + STEP_GAP

const title = computed(() => {
  const totals = props.providers.reduce(
    (sum, provider) => ({
      running: sum.running + provider.running,
      completed: sum.completed + provider.completed,
      failed: sum.failed + provider.failed,
    }),
    { running: 0, completed: 0, failed: 0 },
  )
  return `${props.goal} · ${props.providers.length} runtime${props.providers.length === 1 ? '' : 's'}`
    + ` · ${totals.running} in flight · ${totals.completed} done · ${totals.failed} failed`
})

const goalCy = computed(() => TOP + (props.providers.length * ROW_H) / 2)

const maxSteps = computed(() =>
  Math.max(1, ...props.providers.map((provider) => chainFor(provider)?.length ?? 0)))

const width = computed(() => CHAIN_X + maxSteps.value * STEP_PITCH + 30)
const height = computed(() => TOP + props.providers.length * ROW_H + 8)

const goalRing = computed(() => {
  const running = props.providers.reduce((sum, provider) => sum + provider.running, 0)
  if (running > 0) return 'run'
  const failed = props.providers.reduce((sum, provider) => sum + provider.failed, 0)
  return failed > 0 ? 'failed' : 'idle'
})

function short(text: string, max: number): string {
  return text.length > max ? text.slice(0, max - 1) + '…' : text
}

function rowCy(index: number): number {
  return TOP + index * ROW_H + ROW_H / 2
}

function chainFor(provider: AgentView): StepView[] | null {
  const flow = props.flows[provider.runtime]
  if (!flow || flow.steps.length === 0) return null
  return flow.steps
}

function ringOf(provider: AgentView): string {
  if (provider.reachable == null) return 'unknown'
  return provider.reachable ? 'up' : 'down'
}

function providerState(provider: AgentView): string {
  if (!provider.reachable) return 'dead'
  if (provider.failed > 0) return 'failed'
  if (provider.running > 0) return 'flow'
  return 'idle'
}

function providerTitle(provider: AgentView): string {
  const entry = props.runtimes.find((candidate) => candidate.identity === provider.runtime)
  const platform = entry?.inventory?.name
  return provider.runtime + (platform ? ' · ' + platform : '') + '\n'
    + `${provider.running} running · ${provider.completed} completed · ${provider.failed} failed`
}

function edgeFor(index: number): string {
  const x1 = LEFT_CX + R
  const y1 = goalCy.value
  const x2 = RT_CX - 20
  const y2 = rowCy(index)
  return `M ${x1} ${y1} C ${x1 + 45} ${y1}, ${x2 - 45} ${y2}, ${x2} ${y2}`
}

function edgeWidth(provider: AgentView): string {
  const volume = provider.running + provider.completed + provider.failed
  return (1 + Math.min(3.5, volume / 8)).toFixed(1)
}

function stepClass(state: string): string {
  return state === 'completed' || state === 'running' || state === 'failed' ? state : 'idle'
}

function fmtDur(step: StepView): string {
  if (step.startMillis == null || step.endMillis == null) return ''
  const ms = step.endMillis - step.startMillis
  if (ms < 1000) return `${ms}ms`
  if (ms < 60_000) return `${(ms / 1000).toFixed(1)}s`
  return `${Math.round(ms / 60_000)}m`
}
</script>
