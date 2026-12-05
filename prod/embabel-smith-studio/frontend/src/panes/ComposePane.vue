<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <q-page class="compose-pane page--surface">
    <div class="pane-stack pane--surface">
      <PageHeader
        icon="account_tree"
        title="Compose"
        description="Place steps, connect them with type-checked edges, and export a composite spec-pack."
      />

      <!-- The flow graph is the surface: it fills this region and the pane's other content arrives as
           panels over it, so reaching an input never moves the work. -->
      <div class="studio-region" data-test="compose-region">
        <div class="studio-surface" data-test="compose-surface">
          <div
            class="compose-canvas"
            :class="{ 'studio-canvas--max': maximised }"
            @dragover.prevent="onDragOver"
            @drop="onDrop"
            data-test="compose-canvas"
          >
            <!-- The ground is a layer under the flow, not a background on it: it pans with the viewport
                 and scales with the zoom, so the surface reads as infinite rather than as a tile that
                 runs out. Same wash and same two states as the process workspace. -->
            <div
              class="studio-grid"
              :data-grain="grain ? '1' : '0'"
              :style="groundStyle"
              data-test="compose-ground"
            ></div>
            <div class="studio-canvas-tools">
              <q-btn
                dense
                flat
                round
                size="sm"
                :icon="grain ? 'grid_on' : 'grid_4x4'"
                aria-label="Toggle grid"
                :aria-pressed="grain"
                @click="grain = !grain"
                data-test="compose-grid"
              />
              <q-btn
                dense
                flat
                round
                size="sm"
                :icon="maximised ? 'fullscreen_exit' : 'fullscreen'"
                :aria-label="maximised ? 'Restore canvas size' : 'Maximise canvas'"
                :aria-pressed="maximised"
                @click="setMaximised(!maximised)"
                data-test="compose-maximise"
              />
            </div>
            <VueFlow
              v-model:nodes="nodes"
              :edges="renderedEdges"
              :is-valid-connection="onValidConnection"
              :nodes-draggable="true"
              :delete-key-code="null"
              @connect="onConnect"
              @node-click="onNodeClick"
              @pane-click="clearFocus"
            >
              <template #node-step="props">
                <div
                  class="compose-node node compose-node--step"
                  data-kind="step"
                  :style="{ ...stepBoxStyle(props.id), '--cat': stepCategory(props.id) }"
                >
                  <div class="clip">
                    <div class="node__top"></div>
                    <div class="node__head">
                      <span class="node__glyph"><i class="material-icons">bolt</i></span>
                      <b>{{ (props.data as ComposeStep).name }}</b>
                      <span class="node__kind">Step</span>
                    </div>
                    <div class="node__body">
                      <div
                        v-for="(t, i) in (props.data as ComposeStep).inputTypeNames"
                        :key="'in-' + t"
                        class="node__row"
                      >
                        <Handle
                          type="target"
                          :position="Position.Left"
                          :id="'in:' + t"
                          :style="handleSlot(i, (props.data as ComposeStep).inputTypeNames)"
                        />
                        <label>{{ t }}</label>
                      </div>
                      <div class="node__out">
                        <Handle
                          type="source"
                          :position="Position.Right"
                          :id="'out:' + (props.data as ComposeStep).outputTypeName"
                        />
                        <span>{{ (props.data as ComposeStep).outputTypeName }}</span>
                      </div>
                    </div>
                    <!-- The same rail the process canvas fills from a run. This pane has no run to
                         report, so it stays at --prog's default of empty; the anatomy is shared and
                         only the measurement differs. -->
                    <div class="node__prog"><i></i></div>
                  </div>
                </div>
              </template>
              <template #node-goal="props">
                <div
                  class="compose-node node compose-node--goal"
                  data-kind="goal"
                  style="--cat: var(--k-goal)"
                >
                  <div class="clip">
                    <div class="node__top"></div>
                    <div class="node__head">
                      <span class="node__glyph"><i class="material-icons">flag</i></span>
                      <b>{{ (props.data as ComposeGoal).name }}</b>
                      <span class="node__kind">Goal</span>
                    </div>
                    <div class="node__body">
                      <div class="node__row">
                        <Handle
                          type="target"
                          :position="Position.Left"
                          :id="'in:' + (props.data as ComposeGoal).outputTypeName"
                        />
                        <label>{{ (props.data as ComposeGoal).outputTypeName }}</label>
                      </div>
                    </div>
                  </div>
                </div>
              </template>
            </VueFlow>

            <div v-if="dropError" class="compose-drop-error" data-test="compose-drop-error">{{ dropError }}</div>

            <!-- Zoom lives on the surface, not in a button row above it: the control belongs with the
                 thing it moves. The readout is the viewport's own zoom, so it says what the canvas is at. -->
            <div class="studio-zoom studio-canvas-tools" data-test="compose-zoom">
              <button class="cbtn cbtn--sq" aria-label="Zoom out" @click="doZoomOut">
                <i class="material-icons">remove</i>
              </button>
              <b>{{ zoomPct }}%</b>
              <button class="cbtn cbtn--sq" aria-label="Zoom in" @click="doZoomIn">
                <i class="material-icons">add</i>
              </button>
            </div>

            <div class="studio-legend" data-test="compose-legend">
              <span
                v-for="l in LEGEND"
                :key="l.kind"
                class="studio-legend__i"
                :style="{ color: l.color }"
              >
                <i :style="{ background: l.color }"></i>{{ l.label }}
              </span>
            </div>
          </div>

          <EmptyState
            v-if="nodes.length === 0"
            class="compose-empty"
            icon="account_tree"
            title="An empty canvas"
            hint="Add a step to begin, then add a goal for the type the run returns."
            data-test="compose-empty"
          />

          <!-- The commands that drive the surface, floating on it rather than in a card above it. -->
          <div class="studio-strip row q-gutter-sm" data-test="compose-tools">
            <q-btn label="Add step" outline icon="add" @click="addStep" data-test="compose-add-step" />
            <q-btn
              label="Add goal"
              outline
              icon="flag"
              :disable="goalNode !== null"
              @click="addGoal"
              data-test="compose-add-goal"
            />
            <q-btn label="Validate" outline icon="check" @click="doValidate" data-test="compose-validate" />
            <q-btn
              label="Export"
              icon="upload"
              color="primary"
              @click="doExport"
              data-test="compose-export"
            />
          </div>

          <!-- The step fields, which used to sit in a column beside the canvas and cost it 320px of
               width. Hidden with v-show: these controls are the ones a focused node edits, and an
               unmounted field would drop the binding the canvas is holding. -->
          <q-card
            v-show="panel === 'step'"
            flat
            bordered
            class="studio-panel compose-panel"
            data-test="compose-panel-step"
          >
            <div class="compose-panel__head">
              <div class="text-subtitle2">
                {{ selected ? (selected.type === 'goal' ? 'Goal' : 'Step') : 'Step editor' }}
              </div>
              <q-btn
                dense
                flat
                round
                size="sm"
                icon="close"
                aria-label="Close the step panel"
                @click="panel = null"
                data-test="compose-panel-step-close"
              />
            </div>

            <div class="q-pa-sm">
              <template v-if="stepData">
                <q-input v-model="stepData.name" label="Name" dense data-test="compose-step-name" />
                <q-input
                  v-model="stepData.description"
                  label="Description"
                  dense
                  class="q-mt-sm"
                />
                <q-input
                  v-model="stepData.outputTypeName"
                  label="Output type"
                  dense
                  class="q-mt-sm"
                  data-test="compose-step-output"
                />
                <div class="q-mt-sm">
                  <div class="text-caption text-grey-7">Input types</div>
                  <div class="row q-gutter-xs q-mt-xs">
                    <q-badge
                      v-for="t in stepData.inputTypeNames"
                      :key="t"
                      color="primary"
                      class="q-pr-xs"
                    >
                      {{ t }}
                      <q-btn
                        flat
                        dense
                        round
                        size="sm"
                        icon="close"
                        @click="removeInputType(t)"
                      />
                    </q-badge>
                    <span v-if="stepData.inputTypeNames.length === 0" class="text-grey-6 text-caption">
                      none
                    </span>
                  </div>
                  <div class="row q-gutter-xs q-mt-xs">
                    <q-input
                      v-model="newInputType"
                      dense
                      outlined
                      placeholder="Type name"
                      style="flex: 1"
                      data-test="compose-step-input"
                    />
                    <q-btn
                      label="Add"
                      dense
                      outline
                      icon="add"
                      @click="addInputType"
                      data-test="compose-step-input-add"
                    />
                  </div>
                </div>
                <q-input
                  v-model="stepData.prompt"
                  label="Prompt (Jinja2)"
                  type="textarea"
                  autogrow
                  dense
                  class="q-mt-sm"
                  data-test="compose-step-prompt"
                />
                <q-input
                  v-model="toolGroupsText"
                  label="Tool groups (comma-separated)"
                  dense
                  class="q-mt-sm"
                />
              </template>

              <template v-else-if="goalData">
                <q-input v-model="goalData.name" label="Name" dense data-test="compose-goal-name" />
                <q-input
                  v-model="goalData.description"
                  label="Description"
                  dense
                  class="q-mt-sm"
                />
                <q-input
                  v-model="goalData.outputTypeName"
                  label="Output type (what the run returns)"
                  dense
                  class="q-mt-sm"
                  data-test="compose-goal-output"
                />
              </template>

              <q-btn
                v-if="selected"
                label="Remove"
                icon="delete"
                flat
                dense
                color="negative"
                class="q-mt-md"
                @click="removeNode(selected)"
                data-test="compose-remove"
              />
              <div v-if="!selected" class="text-grey-6 text-caption" data-test="compose-no-selection">
                Select a step or the goal to edit its fields, or add one from the tools above.
              </div>
            </div>
          </q-card>

          <!-- Validation and publishing: the pane's other content, over the surface rather than in a
               card below it, so opening it leaves the flow where it was. -->
          <q-card
            v-show="panel === 'export'"
            flat
            bordered
            class="studio-panel studio-panel--wide compose-panel"
            data-test="compose-panel-export"
          >
            <div class="compose-panel__head">
              <div class="text-subtitle2">Validation &amp; export</div>
              <q-btn
                dense
                flat
                round
                size="sm"
                icon="close"
                aria-label="Close the export panel"
                @click="panel = null"
                data-test="compose-panel-export-close"
              />
            </div>

            <div class="q-pa-sm">
              <div v-if="problems" class="q-mb-md">
                <div v-if="problems.length === 0" class="text-positive" data-test="compose-valid">
                  Flow is sound: the goal is reachable and every input is fed.
                </div>
                <div v-else data-test="compose-problems">
                  <div class="text-negative text-caption q-mb-xs">The flow has problems:</div>
                  <div v-for="(p, i) in problems" :key="i" class="text-negative text-caption">{{ p }}</div>
                </div>
              </div>

              <div class="column q-gutter-sm">
                <q-select
                  v-model="source"
                  label="Publish to (source)"
                  outlined
                  :options="sourceOptions"
                  data-test="compose-source"
                />
                <div class="row q-col-gutter-md items-center">
                  <div class="col-auto">
                    <q-checkbox v-model="overwrite" label="Overwrite" dense data-test="compose-overwrite" />
                  </div>
                  <div class="col-auto">
                    <q-checkbox v-model="push" label="Push" dense data-test="compose-push" />
                  </div>
                </div>
              </div>

              <div v-if="exportError" class="text-negative q-mt-sm" data-test="compose-error">
                {{ exportError }}
              </div>
              <div v-else-if="exportResult" class="text-positive q-mt-sm" data-test="compose-exported">
                Exported pack '{{ exportResult.packName }}' (goal '{{ exportResult.goal }}') to
                {{ exportResult.published?.location }}
                {{ exportResult.published?.pushed ? '(pushed)' : '' }} — run it from the Run pane.
              </div>
            </div>
          </q-card>

          <!-- What the surface keeps room for: the two panels, opened over the canvas rather than
               stacked above and below it. -->
          <div class="studio-tabs" data-test="compose-tabs">
            <q-btn
              v-for="t in surfacePanels"
              :key="t.key"
              size="sm"
              dense
              no-caps
              :outline="panel !== t.key"
              :color="panel === t.key ? 'primary' : undefined"
              :icon="t.icon"
              :label="t.label"
              :data-test="`compose-tab-${t.key}`"
              @click="openPanel(t.key)"
            />
          </div>
        </div>
      </div>
    </div>
  </q-page>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { Handle, Position, useVueFlow, VueFlow } from '@vue-flow/core'

import EmptyState from '../components/EmptyState.vue'
import PageHeader from '../components/PageHeader.vue'
import { compose, listSources } from '../api/client'
import type { ComposeResponse, SourceInfo } from '../api/types'
import {
  assemblePack,
  packToNodes,
  validateFlow,
  type ComposeGoal,
  type ComposePack,
  type ComposeStep,
} from '../compose/model'
import { useDropLoad } from '../composables/useDropLoad'
import {
  useCanvasMaximise,
  useCanvasSurface,
  useComposeCanvas,
  useSurfacePanels,
} from '../composables/useComposeCanvas'
import { errorMessage } from '../workspace/errors'

// `any[]` on purpose: Vue Flow's recursive `Node` type blows up TS's structural checks in this
// TS version. The semantic payload is typed via the ComposeStep / ComposeGoal casts below.
const nodes = ref<any[]>([])
const edges = ref<any[]>([])
const selected = ref<any>(null)

// Operate on the node list as `any[]`: Vue Flow's recursive `Node` type blows up TS's inference
// inside `.find` / `.filter` callbacks, so the callbacks stay untyped and the results are cast.
const goalNode = computed(() => {
  const found = (nodes.value as unknown as any[]).find((n) => n.type === 'goal')
  return found ?? null
})
const goal = computed<ComposeGoal | null>(() =>
  goalNode.value ? (goalNode.value.data as ComposeGoal) : null,
)
const steps = computed<ComposeStep[]>(() =>
  (nodes.value as unknown as any[]).filter((n) => n.type === 'step').map((n) => n.data as ComposeStep),
)

const stepData = computed<ComposeStep | null>(() =>
  selected.value?.type === 'step' ? (selected.value.data as ComposeStep) : null,
)
const goalData = computed<ComposeGoal | null>(() =>
  selected.value?.type === 'goal' ? (selected.value.data as ComposeGoal) : null,
)

let seq = 0
function addStep() {
  seq += 1
  const node = {
    id: `step-${seq}`,
    type: 'step',
    position: { x: 80 + (seq % 4) * 240, y: 60 + Math.floor(seq / 4) * 160 },
    data: {
      name: `step${seq}`,
      description: '',
      inputTypeNames: ['UserInput'],
      outputTypeName: `Step${seq}Out`,
      prompt: '',
      toolGroups: [],
    },
  }
  nodes.value.push(node)
  selected.value = node
}

function addGoal() {
  if (goalNode.value) {
    selected.value = goalNode.value
    return
  }
  const node = {
    id: 'goal',
    type: 'goal',
    position: { x: 420, y: 300 },
    data: { name: 'goal', description: '', outputTypeName: 'Result' },
  }
  nodes.value.push(node)
  selected.value = node
}

function removeNode(node: any) {
  nodes.value = nodes.value.filter((n) => n.id !== node.id)
  edges.value = edges.value.filter((e) => e.source !== node.id && e.target !== node.id)
  if (selected.value?.id === node.id) {
    selected.value = null
  }
}

// ---- Shared canvas mechanics (edge coloring, card styles, focus, type-checked edges) ----
const {
  renderedEdges,
  stepBoxStyle,
  handleSlot,
  stepCategory,
  onValidConnection,
  onConnect,
  onNodeClick,
  clearFocus,
} = useComposeCanvas(nodes, edges, selected)

// ---- The surface: panels over the canvas ----
// The toggle mechanism is shared with the process workspace (useSurfacePanels); which panels float
// here is this pane's own list.
const { panel, openPanel } = useSurfacePanels()
const surfacePanels = [
  { key: 'step', label: 'Step', icon: 'edit_note' },
  { key: 'export', label: 'Export', icon: 'publish' },
] as const

// Focusing a node is the request to edit it, so its fields arrive over the canvas rather than
// waiting for the chip to be found. The canvas itself is untouched either way.
watch(selected, (node) => {
  if (node) panel.value = 'step'
})

/**
 * The canvas is the surface rather than a strip in a page of cards, so it only leaves the window on
 * request. Maximising hands it the viewport; the pane's own layout underneath never changes, so
 * restoring returns the flow to the region it came from. The maximise/refit mechanism is shared
 * with the process workspace (useCanvasMaximise).
 */
const { viewport, zoomIn, zoomOut } = useVueFlow()
const { maximised, refit, setMaximised } = useCanvasMaximise()

// Escape is the dismissal a full-window surface is expected to answer to; the button stays for
// pointer users and for the case where focus sits inside the canvas. What Escape means here is the
// pane's own: it hands the canvas back. The listener registration itself is shared.
useCanvasSurface({ onEscape, onResize })
function onEscape(e: KeyboardEvent): void {
  if (e.key === 'Escape') setMaximised(false)
}
function onResize(): void {
  refit()
}

/** The readout is the live zoom, so it says what the canvas is at rather than what was last clicked. */
const zoomPct = computed(() => Math.round((viewport.value?.zoom ?? 1) * 100))

function doZoomIn(): void {
  void zoomIn()
}

function doZoomOut(): void {
  void zoomOut()
}

/** Which of the two grounds is showing: dots, or the ruled grid the toggle swaps to. */
const grain = ref(false)

/**
 * The ground under the flow. Vue Flow's own viewport transform is what moves the nodes, so reading it
 * back and folding it into the wash's background-position makes the two move together; scaling the dot
 * pitch with the zoom keeps the grain at one apparent size however far out the graph is viewed.
 */
const GROUND_PITCH = 28
const groundStyle = computed(() => {
  const z = viewport.value?.zoom ?? 1
  return {
    backgroundPosition: `0 0, ${viewport.value?.x ?? 0}px ${viewport.value?.y ?? 0}px`,
    backgroundSize: `100% 100%, ${Math.round(GROUND_PITCH * z)}px ${Math.round(GROUND_PITCH * z)}px`,
  }
})

/**
 * What each port colour on this canvas means. Both ends of every edge are a domain type here — the
 * handles carry the type name — so the legend names the one kind the surface actually draws rather
 * than inventing kinds it does not have.
 */
const LEGEND = [{ label: 'Domain type', kind: 'type', color: 'var(--t-any)' }]

/**
 * Dropping a pack's JSON onto the canvas loads it through {@link packToNodes}, the same reader the
 * generated flow goes through, so a dropped pack and a generated one arrive laid out by one set of
 * rules. The drop point is resolved and unused: a pack carries its own graph rather than one node to
 * place. A file that is not pack JSON is refused here rather than thrown — the canvas keeps what it
 * had and says why in its own words.
 */
const dropError = ref<string | null>(null)

function onCanvasDrop(at: { x: number; y: number }, event: DragEvent): void {
  void at
  const file = event.dataTransfer?.files?.[0]
  if (!file || !/\.json$/i.test(file.name)) return
  file
    .text()
    .then((body) => {
      const pack = JSON.parse(body) as ComposePack
      if (!pack || !pack.manifest || !Array.isArray(pack.steps) || !pack.goal) {
        throw new Error('not a spec-pack')
      }
      const flow = packToNodes(pack)
      nodes.value = flow.nodes
      edges.value = flow.edges
      selected.value = null
      dropError.value = null
      refit()
    })
    .catch((e: unknown) => {
      dropError.value = `${file.name}: ${errorMessage(e)}`
    })
}

const { onDragOver, onDrop } = useDropLoad(onCanvasDrop)

const newInputType = ref('')
function addInputType() {
  const t = newInputType.value.trim()
  const data = stepData.value
  if (!t || !data) return
  if (!data.inputTypeNames.includes(t)) {
    data.inputTypeNames.push(t)
  }
  newInputType.value = ''
}
function removeInputType(t: string) {
  const data = stepData.value
  if (!data) return
  data.inputTypeNames = data.inputTypeNames.filter((x) => x !== t)
}

// Tool groups as a comma-separated string.
const toolGroupsText = computed({
  get: () => (stepData.value ? stepData.value.toolGroups.join(', ') : ''),
  set: (v: string) => {
    if (!stepData.value) return
    stepData.value.toolGroups = v
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean)
  },
})

const problems = ref<string[] | null>(null)
function doValidate() {
  problems.value = validateFlow(goal.value, steps.value)
}

const sources = ref<SourceInfo[]>([])
const source = ref('')
const sourceOptions = computed(() => sources.value.map((s) => s.uri))
const overwrite = ref(false)
const push = ref(false)
const exportResult = ref<ComposeResponse | null>(null)
const exportError = ref<string | null>(null)

async function loadSources() {
  sources.value = await listSources()
  if (sources.value.length > 0 && source.value === '') {
    source.value = sources.value[0].uri
  }
}

async function doExport() {
  if (source.value === '' || !goal.value || steps.value.length === 0) {
    exportError.value = 'Add a goal and at least one step, and pick a source to publish to.'
    return
  }
  exportError.value = null
  exportResult.value = null
  try {
    exportResult.value = await compose({
      source: source.value,
      pack: assemblePack(goal.value, steps.value),
      overwrite: overwrite.value,
      push: push.value,
    })
    if (exportResult.value.error) {
      exportError.value = exportResult.value.error
    }
  } catch (e) {
    exportError.value = errorMessage(e)
  }
}

void loadSources()
</script>

<style scoped>
/* The canvas is the surface: it takes the region's height instead of a constant, so the editor
   follows the window. No position here -- .studio-canvas--max has to win that property to take the
   window, and a scoped declaration would outrank it. */
.compose-canvas {
  flex: 1 1 auto;
  min-height: 0;
  border: 1px solid var(--border, #2b3a4f);
  border-radius: 8px;
  overflow: hidden;
  /* Same ground as the process workspace canvas — two flow editors, one surface. */
  background-color: var(--app-bg, #0f172a);
}

/* The ground wash (global.css `.studio-grid`) sits under the flow rather than as a background on it,
   so its position can track the viewport without fighting Vue Flow's own transform. */
.studio-grid {
  z-index: 0;
}

/* Bottom-left corner chrome: zoom readout above the legend, both quiet until touched. Placed here
   rather than in tokens.css because this pane owns where its own corners are spent — the tabs take
   bottom-left of the region and the panels take the top-right, so this is the corner left over. */
.studio-zoom {
  bottom: 56px;
  right: 12px;
  top: auto;
}

/* Centered over the canvas rather than stacked under it, so an empty surface still takes clicks and
   the flow's own corner is never covered by the message sitting on it. */
.compose-empty {
  position: absolute;
  inset: 0;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: center;
  pointer-events: none;
}

/* The drop rejection floats bottom-right, beside the zoom pill rather than under it. */
.compose-drop-error {
  position: absolute;
  right: 12px;
  bottom: 56px;
  z-index: 5;
  max-width: 60%;
  padding: 3px 9px;
  border: 1px solid color-mix(in srgb, var(--warn, #f5a524) 40%, transparent);
  border-radius: 999px;
  background: color-mix(in srgb, var(--surface-2, #101826) 82%, transparent);
  backdrop-filter: blur(6px);
  font-family: var(--font-mono, ui-monospace);
  font-size: 10.5px;
  color: var(--warn, #f5a524);
  opacity: 0.92;
}

/* A panel starts below the canvas's corner tools, which live at the top-right of the surface and
   would otherwise sit under it -- including the control that restores the canvas. */
.compose-panel {
  top: 52px;
  max-height: calc(100% - 64px);
}

.compose-panel__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 8px 8px 12px;
  border-bottom: 1px solid var(--border, #2b3a4f);
}
/* The card anatomy itself is in global.css, shared with the process workspace so the two canvases
   cannot drift apart. Only what is this pane's own business is here. */

/* The step's border stays the color of the edges it produces, which is what makes a fan-out traceable;
   the class outranks global.css's state rules, and this canvas has no run state to override it with. */
.compose-node.node.compose-node--step {
  border-color: var(--step-color, var(--border));
}
.compose-node.node.compose-node--goal {
  border-color: var(--q-primary);
}
</style>
