<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The canvas view: the loaded pack as a typed graph. Agents bind to steps, steps consume and produce
  domain types, skills are read by steps, goals name the type that satisfies them. Vue Flow owns
  pan/zoom/node dragging; everything the workspace adds floats inside the surface, so taking the
  window takes the controls with it.
-->
<template>
  <div class="stage__view">
    <div class="surface" :class="{ 'surface--max': maximised }">
      <div class="canvas-wrap">
        <div class="canvas-bg" :data-grain="state.grid ? '1' : '0'" :style="bgStyle"></div>

        <!-- The wheel: pan-on-scroll shadows zoom-on-scroll in the library's wheel handler, so it is pinned off. -->
        <VueFlow
          v-model:nodes="nodes"
          v-model:edges="edges"
          :min-zoom="0.2"
          :max-zoom="2.2"
          :zoom-on-scroll="true"
          :pan-on-scroll="false"
          :selection-on-drag="true"
          :delete-key-code="null"
          :default-edge-options="{ type: 'default' }"
          @node-click="onNodeClick"
          @pane-click="state.selected = null"
          @node-drag-stop="state.dirty = true"
          @drop="onDrop"
          @drag-over.prevent="() => {}"
        >
          <template #node-smith="{ data }">
            <flow-node-card :data="data" />
          </template>
        </VueFlow>
      </div>

      <!-- the surface's corner tools -->
      <div class="float float--tools">
        <button class="cbtn cbtn--sq" :class="{ 'hbtn--on': planOn }" :aria-pressed="planOn" aria-label="Highlight the plan" @click="togglePlan">
          <i class="material-icons">route</i>
        </button>
        <button
          class="cbtn cbtn--sq"
          :class="{ 'hbtn--on': state.hideTypes }"
          :aria-pressed="state.hideTypes"
          data-test="canvas-types"
          :aria-label="state.hideTypes ? 'Show domain type nodes' : 'Hide domain type nodes'"
          @click="toggleTypes"
        >
          <i class="material-icons">{{ NODE_GLYPH.type }}</i>
          <q-tooltip anchor="center left" self="center right" :delay="350">{{ state.hideTypes ? 'Show domain type nodes' : 'Hide domain type nodes' }}</q-tooltip>
        </button>
        <button class="cbtn cbtn--sq" @click="state.grid = !state.grid" aria-label="Toggle grid">
          <i class="material-icons">{{ state.grid ? 'grid_on' : 'grid_4x4' }}</i>
        </button>
        <button class="cbtn cbtn--sq" aria-label="Re-arrange by agent" @click="rearrange">
          <i class="material-icons">auto_fix_normal</i>
        </button>
        <button class="cbtn cbtn--sq" :aria-pressed="maximised" :aria-label="maximised ? 'Restore the canvas' : 'Take the window'" @click="maximised = !maximised">
          <i class="material-icons">{{ maximised ? 'fullscreen_exit' : 'fullscreen' }}</i>
        </button>
      </div>

      <flow-inspector @run="$emit('run', 'inspector')" />

      <!-- run status, top centre -->
      <transition name="pop">
        <div v-if="state.running" class="float float--status">
          <q-circular-progress
            :value="state.progress.pct"
            size="26px"
            :stroke-width="12"
            color="positive"
            track-color="rgba(255,255,255,.12)"
            center-color="transparent"
          >
            <span class="num" style="font-size: 9px">{{ state.progress.pct }}</span>
          </q-circular-progress>
          <span class="runstat__t">
            <b>{{ state.progress.node }}</b>
          </span>
        </div>
      </transition>

      <!-- command bar -->
      <div class="float float--bar">
        <button class="cbtn cbtn--go" :disabled="state.running" @click="$emit('run', 'canvas')">
          <i class="material-icons">play_arrow</i> Run {{ state.agent }}
          <span class="count" :class="state.queue.length ? 'count--go' : ''">{{ state.queue.length }}</span>
        </button>
        <button class="cbtn" @click="$emit('run', 'queue')"><i class="material-icons">playlist_add</i> Queue</button>
        <button class="cbtn cbtn--sq" :disabled="!state.running" aria-label="Cancel run" @click="state.cancel = true">
          <i class="material-icons">stop</i>
        </button>
        <span class="divider"></span>
        <div class="zoomctl">
          <button class="cbtn cbtn--sq" aria-label="Zoom out" @click="doZoomOut"><i class="material-icons">remove</i></button>
          <b>{{ Math.round((viewport?.zoom ?? 1) * 100) }}%</b>
          <button class="cbtn cbtn--sq" aria-label="Zoom in" @click="doZoomIn"><i class="material-icons">add</i></button>
          <button class="cbtn cbtn--sq" aria-label="Fit graph" @click="fit"><i class="material-icons">fit_screen</i></button>
        </div>
        <span class="divider"></span>
        <button class="cbtn" @click="state.view = 'app'"><i class="material-icons">view_sidebar</i> Simplified</button>
      </div>

      <div class="float float--legend">
        <span v-for="[name, kind] in LEGEND" :key="kind" class="legend__i" :style="{ color: PORT_COLOR[kind] }">
          <i :style="{ background: PORT_COLOR[kind] }"></i>{{ name }}
        </span>
      </div>

      <div class="surface__hint">
        drag to pan · wheel to zoom · <kbd>F</kbd> fit · <kbd>P</kbd> plan · <kbd>R</kbd> run {{ state.agent }} · <kbd>Esc</kbd> deselect
      </div>

      <div class="float float--mini">
        <svg class="mini" :width="MINI.w" :height="MINI.h" @click="jump">
          <rect
            v-for="n in nodes"
            :key="n.id"
            :x="miniX(n.position.x)"
            :y="miniY(n.position.y)"
            :width="miniLen(NODE_W)"
            :height="miniLen(NODE_H)"
            rx="1.5"
            :fill="selected?.id === n.id ? 'rgba(91,140,255,.85)' : kindColor(n.data.kind)"
            :opacity="selected?.id === n.id ? 0.95 : 0.45"
          />
          <rect class="doc" :x="docRect.x" :y="docRect.y" :width="docRect.w" :height="docRect.h" rx="2" />
        </svg>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useVueFlow, VueFlow, type Node } from '@vue-flow/core'
import FlowInspector from './FlowInspector.vue'
import FlowNodeCard from './FlowNodeCard.vue'
import { LEGEND, NODE_GLYPH, PORT_COLOR, kindColor } from '../workspace/model'
import { isProjectedOut, toggleHideTypes } from '../workspace/graph'
import {
  cloneNode,
  edges,
  findNode,
  layout,
  nodes,
  planFor,
  setNodeState,
  state,
} from '../composables/useWorkspace'

defineEmits<{ run: [source: string] }>()

const NODE_W = 236
const NODE_H = 150
const MINI = { w: 136, h: 94 }

const { viewport, zoomIn, zoomOut, fitView, setViewport, screenToFlowCoordinate } = useVueFlow()

const wrap = ref<HTMLElement | null>(null)
const size = ref({ w: 1200, h: 800 })
const maximised = ref(false)
const planOn = ref(false)

const selected = computed(() => findNode(state.selected))

/** The dotted ground pans with the viewport and scales with the zoom, so the surface reads as infinite. */
const bgStyle = computed(() => {
  const z = viewport.value?.zoom ?? 1
  return {
    backgroundPosition: `0 0, ${viewport.value?.x ?? 0}px ${viewport.value?.y ?? 0}px`,
    backgroundSize: `100% 100%, ${Math.round(28 * z)}px ${Math.round(28 * z)}px`,
  }
})

function onNodeClick(event: { node?: Node }): void {
  if (event.node) state.selected = event.node.id
}

/** Highlights the plan the planner would assemble for the selected agent. */
function togglePlan(): void {
  planOn.value = !planOn.value
  const plan = planFor(state.agent)
  nodes.value.forEach((n) => {
    if (n.data.kind !== 'step') return
    setNodeState(n.id, planOn.value && plan.includes(n.id) ? 'planned' : 'idle')
  })
}

/**
 * Contracts the graph around the domain types: they come off, the paths that ran through them are
 * reconnected step to step, and dagre re-lays-out the remainder — the canvas reads as steps, skills,
 * entry and goal in a flow that closes its own gaps. The flag lives in the workspace state because a
 * pack loaded under it arrives projected too.
 */
function toggleTypes(): void {
  toggleHideTypes()
  // The inspector describes the selected node; a type that is no longer on the canvas has nothing to describe.
  if (state.hideTypes && state.selected !== null && state.selected.startsWith('type:') && !findNode(state.selected)) {
    state.selected = null
  }
  // The reflow moves the graph's bounds; frame it the way the rearrange button does.
  setTimeout(fit, 30)
}

function doZoomIn(): void {
  zoomIn()
}
function doZoomOut(): void {
  zoomOut()
}
function fit(): void {
  fitView({ padding: 0.16, duration: 420 })
}

function rearrange(): void {
  layout()
  setTimeout(fit, 30)
  state.dirty = true
}

/* A library entry dropped on the pane lands where it was released, as an orphan copy. */
function onDrop(event: DragEvent): void {
  const id = event.dataTransfer?.getData('application/x-smith-node') || state.draggingType
  state.draggingType = ''
  if (!id) return
  const at = screenToFlowCoordinate({ x: event.clientX, y: event.clientY })
  const added = cloneNode(id, { x: at.x - NODE_W / 2, y: at.y - 24 })
  if (added) state.selected = added.id
}

/** Centres a node — how the panel's list entries and the run rows talk to the canvas. */
function focus(id: string): void {
  // The pack panel lists domain types even while the toggle hides them; a focused node must be on
  // the canvas, so focusing one lifts the toggle and the graph comes back whole.
  if (isProjectedOut(id)) toggleHideTypes()
  const n = findNode(id)
  if (!n) return
  state.selected = id
  const z = viewport.value?.zoom ?? 1
  setViewport({ x: size.value.w / 2 - (n.position.x + 118) * z, y: size.value.h / 2 - (n.position.y + 70) * z, zoom: z }, { duration: 320 })
}

/* minimap geometry */
const bounds = computed(() => {
  const xs = nodes.value.map((n) => n.position.x)
  const ys = nodes.value.map((n) => n.position.y)
  return {
    x: Math.min(...xs) - 40,
    y: Math.min(...ys) - 40,
    w: Math.max(...xs) + NODE_W + 40 - (Math.min(...xs) - 40),
    h: Math.max(...ys) + NODE_H + 40 - (Math.min(...ys) - 40),
  }
})
const miniScale = computed(() => Math.min(MINI.w / bounds.value.w, MINI.h / bounds.value.h))
const miniX = (x: number) => (x - bounds.value.x) * miniScale.value
const miniY = (y: number) => (y - bounds.value.y) * miniScale.value
const miniLen = (v: number) => v * miniScale.value
const docRect = computed(() => {
  const z = viewport.value?.zoom ?? 1
  return {
    x: miniX(-(viewport.value?.x ?? 0) / z),
    y: miniY(-(viewport.value?.y ?? 0) / z),
    w: miniLen(size.value.w / z),
    h: miniLen(size.value.h / z),
  }
})
function jump(event: MouseEvent): void {
  const box = (event.currentTarget as SVGSVGElement).getBoundingClientRect()
  const fx = bounds.value.x + (event.clientX - box.left) / miniScale.value
  const fy = bounds.value.y + (event.clientY - box.top) / miniScale.value
  const z = viewport.value?.zoom ?? 1
  setViewport({ x: size.value.w / 2 - fx * z, y: size.value.h / 2 - fy * z, zoom: z }, { duration: 260 })
}

function onKey(event: KeyboardEvent): void {
  const tag = (event.target as HTMLElement | null)?.tagName
  if (tag === 'INPUT' || tag === 'TEXTAREA') return
  if (event.key === 'Escape') {
    // Escape gives the window back first, then closes the inspector — never both at once.
    if (maximised.value) maximised.value = false
    else state.selected = null
    return
  }
  if (state.view !== 'canvas') return
  if (event.key === 'f' || event.key === 'F') fit()
  if (event.key === 'p' || event.key === 'P') togglePlan()
  if (event.key === '+' || event.key === '=') zoomIn()
  if (event.key === '-') zoomOut()
}

let ro: ResizeObserver | undefined
onMounted(() => {
  wrap.value = document.querySelector('.canvas-wrap')
  const measure = () => {
    const el = document.querySelector('.canvas-wrap')
    if (el) size.value = { w: el.clientWidth, h: el.clientHeight }
  }
  measure()
  ro = new ResizeObserver(measure)
  if (wrap.value) ro.observe(wrap.value)
  window.addEventListener('keydown', onKey)
  setTimeout(fit, 60)
})
onBeforeUnmount(() => {
  ro?.disconnect()
  window.removeEventListener('keydown', onKey)
})

watch(
  () => state.view,
  (v) => {
    if (v === 'canvas') setTimeout(fit, 40)
  },
)

defineExpose({ focus })
</script>
