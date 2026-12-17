<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  One run's observed path: the plan's steps left to right through Vue Flow, each carrying
  its state, the progress counters above, and the failure signals beside them — a refusal
  reads as a refusal, never as a failed step. The canvas frames the laid-out graph with
  fitView; it never sizes the layout.
-->
<template>
  <div class="flow-canvas" data-test="flow-canvas">
    <header class="flow-canvas__head">
      <div class="flow-canvas__id">
        <strong>{{ view.runId }}</strong>
        <span v-if="view.goal" class="flow-canvas__goal">{{ view.goal }}</span>
        <span class="flow-canvas__status" :class="'flow-canvas__status--' + view.status">{{ view.status }}</span>
        <span v-if="view.live" class="flow-canvas__live" data-test="flow-live">live</span>
      </div>
      <div class="flow-canvas__counters" data-test="flow-counters">
        <span class="counter" data-test="counter-steps">
          {{ view.completedSteps }} / {{ view.planStepCount }} steps
        </span>
        <span class="counter" data-test="counter-elapsed">{{ formatElapsed(view.elapsedMillis) }}</span>
      </div>
    </header>

    <div class="flow-canvas__stage">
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
          <div class="step" :class="'step--' + data.state" :data-state="data.state">
            <span class="step__name" :title="data.name">{{ data.name }}</span>
            <Handle type="target" :position="Position.Left" />
            <Handle type="source" :position="Position.Right" />
          </div>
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
import { Handle, Position, useVueFlow, VueFlow } from '@vue-flow/core'

import { flowToGraph, formatElapsed, SIGNAL_STYLE } from '../flow/model'
import type { RunFlowView, SignalKind } from '../api/types'

const props = defineProps<{ view: RunFlowView }>()

const { fitView } = useVueFlow()

const graph = computed(() => flowToGraph(props.view))
const nodes = computed(() => graph.value.nodes)
const edges = computed(() => graph.value.edges)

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
