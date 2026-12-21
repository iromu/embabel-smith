<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  One run's observed path, drawn the way the studio draws its canvas: the plan's steps as node
  cards left to right over a dot grid that pans with the viewport, each carrying its state, the
  edge pouring into the running step animated, the progress ring and the flow gauge in the head —
  the gauge rising while the stream feeds events, at rest when the run goes quiet. The canvas
  frames the laid-out graph with fitView; it never sizes the layout.
-->
<template>
  <div class="flow-canvas" data-test="flow-canvas">
    <div class="vizcap" data-test="viz-cap">
      <b>What it answers:</b> the event-driven path as it arrived — the node graph with its
      progress ring and flow gauge.
    </div>
    <header class="flow-canvas__head">
      <div class="flow-canvas__counters" data-test="flow-counters">
        <svg class="ring" viewBox="0 0 36 36" data-test="flow-ring" :data-pct="pct">
          <circle class="ring__track" cx="18" cy="18" r="15.915" />
          <circle
            class="ring__value"
            cx="18"
            cy="18"
            r="15.915"
            :stroke-dasharray="`${pct} 100`"
            transform="rotate(-90 18 18)"
          />
          <text class="ring__num" x="18" y="21.5">{{ pct }}</text>
        </svg>
        <span class="counter" data-test="counter-steps">
          {{ view.completedSteps }} / {{ view.planStepCount }} steps
        </span>
        <flow-gauge :value="view.eventsLastMinute" :flowing="flowing" />
        <span class="counter" data-test="counter-elapsed">{{ formatElapsed(view.elapsedMillis) }}</span>
      </div>
    </header>

    <div class="flow-canvas__stage">
      <div class="canvas-bg" :style="bgStyle" aria-hidden="true"></div>
      <VueFlow
        :nodes="nodes"
        :edges="edges"
        :default-edge-options="{ type: 'default' }"
        :min-zoom="0.2"
        :max-zoom="2.2"
        :zoom-on-scroll="true"
        :pan-on-scroll="false"
        :delete-key-code="null"
        fit-view-on-init
        @nodes-initialized="refit"
        data-test="vue-flow"
      >
        <template #node-step="{ data }">
          <step-node-card :data="data" />
        </template>
      </VueFlow>
      <div v-if="view.steps.length === 0" class="flow-canvas__empty" data-test="flow-empty">
        No plan steps observed yet
      </div>
    </div>

    <aside v-if="view.signals.length > 0" class="flow-canvas__signals" data-test="flow-signals">
      <div v-for="(signal, index) in view.signals" :key="index" class="signal" :class="'signal--' + signal.kind" :style="{ borderColor: signalColor(signal.kind) }">
        <span class="signal__label" :style="{ color: signalColor(signal.kind) }">
          {{ SIGNAL_STYLE[signal.kind].label }}
        </span>
        <span v-if="signal.tier" class="signal__tier">tier: {{ signal.tier }}</span>
        <span v-if="signal.detail" class="signal__detail">{{ signal.detail }}</span>
      </div>
    </aside>
  </div>
</template>

<script setup lang="ts">
import { computed, watch } from 'vue'
import { useVueFlow, VueFlow } from '@vue-flow/core'

import FlowGauge from './FlowGauge.vue'
import StepNodeCard from './StepNodeCard.vue'
import { flowToGraph, formatElapsed, SIGNAL_STYLE } from '../flow/model'
import type { RunFlowView, SignalKind } from '../api/types'

const props = defineProps<{ view: RunFlowView }>()

const { fitView, viewport } = useVueFlow()

const graph = computed(() => flowToGraph(props.view))
const nodes = computed(() => graph.value.nodes)
const edges = computed(() => graph.value.edges)

const pct = computed(() =>
  props.view.planStepCount > 0
    ? Math.round((props.view.completedSteps / props.view.planStepCount) * 100)
    : 0,
)

// The gauge reads as flowing while the stream has fed the run within the last few seconds;
// the poll replaces the view every couple of seconds, so this re-reads with it.
const flowing = computed(() => {
  if (!props.view.live || props.view.lastEventAt === null) return false
  return Date.now() - new Date(props.view.lastEventAt).getTime() < 4000
})

/** The dotted ground pans with the viewport and scales with the zoom, as in the studio. */
const bgStyle = computed(() => {
  const z = viewport.value?.zoom ?? 1
  return {
    backgroundPosition: `0 0, ${viewport.value?.x ?? 0}px ${viewport.value?.y ?? 0}px`,
    backgroundSize: `100% 100%, ${Math.round(28 * z)}px ${Math.round(28 * z)}px`,
  }
})

function signalColor(kind: SignalKind): string {
  return SIGNAL_STYLE[kind].color
}

// fitView skips nodes whose boxes are not measured yet, and Vue Flow measures them through
// its own ResizeObserver — so the first fit waits for @nodes-initialized, and later ones
// wait two frames, or they measure the pre-resize box and park the path off-centre.
function refit(): void {
  requestAnimationFrame(() => requestAnimationFrame(() => void fitView({ padding: 0.16, duration: 300 })))
}

// The graph changes as events land; re-frame it so the path stays whole.
watch(() => props.view, () => refit())
</script>
