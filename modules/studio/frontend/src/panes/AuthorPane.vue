<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <q-page>
    <div class="pane-stack">
      <PageHeader
        icon="edit"
        title="Build"
        description="Describe a spec or point at its documents, and build an agent spec or a skill through the builder (compile → eval → security → lifecycle)."
      />

      <SectionCard title="Describe &amp; publish" icon="edit">
        <div class="row q-col-gutter-md items-start">
          <div class="col" style="min-width: 320px; flex: 1">
            <q-input
              v-model="description"
              label="Describe the spec"
              outlined
              type="textarea"
              autogrow
              rows="2"
              data-test="build-description"
            />
            <div class="row q-col-gutter-sm items-center q-mt-sm" data-test="build-docs-row">
              <div class="col" style="min-width: 240px">
                <q-input
                  v-model="docsPath"
                  label="Docs directory (server path, or upload)"
                  outlined
                  dense
                  clearable
                  data-test="build-docs-path"
                />
              </div>
              <div class="col-auto">
                <button class="cbtn cbtn--accent" :disabled="uploading" @click="filesRef?.click()" data-test="build-upload-files">
                  <i class="material-icons">attach_file</i> Files
                </button>
              </div>
              <div class="col-auto">
                <button class="cbtn cbtn--accent" :disabled="uploading" @click="folderRef?.click()" data-test="build-upload-folder">
                  <i class="material-icons">folder_open</i> Folder
                </button>
              </div>
              <div class="col-auto">
                <q-checkbox v-model="extract" label="Extract first" dense data-test="build-extract" />
              </div>
            </div>
            <div
              v-if="rejectedDocs.length > 0"
              class="text-negative text-caption q-mt-xs"
              data-test="build-upload-rejected"
            >
              Set aside:
              <span v-for="r in rejectedDocs" :key="r.name">{{ r.name }} ({{ r.reason }}) </span>
            </div>
            <!-- The browser owns the pickers: `webkitdirectory` is what makes a folder pick arrive
                 with its files' paths, so a nested document keeps its place in the upload. -->
            <input
              ref="filesRef"
              type="file"
              multiple
              accept=".md,.markdown,.txt"
              class="build-upload-input"
              data-test="build-files-input"
              @change="onDocsPicked"
            />
            <input
              ref="folderRef"
              type="file"
              webkitdirectory
              class="build-upload-input"
              data-test="build-folder-input"
              @change="onDocsPicked"
            />
          </div>
          <div class="col-auto">
            <q-select
              v-model="target"
              :options="targetOptions"
              emit-value
              map-options
              label="Target"
              outlined
              style="width: 170px"
              data-test="build-target"
            />
          </div>
          <div class="col-auto">
            <ModelSelect v-model="selectedModel" data-test="build-model" />
          </div>
          <div class="col-auto">
            <q-btn
              label="Build"
              color="positive"
              icon="edit"
              :disable="!canBuild"
              @click="doBuild"
              data-test="build-btn"
            />
          </div>
        </div>
        <div v-if="!canBuild" class="text-caption text-grey-6 q-mt-xs" data-test="build-input-hint">
          {{ inputHint }}
        </div>
      </SectionCard>

      <!-- The build's progress: the stage timeline and the observable detail lines as they
           happen — which stage runs, and which agent, goal, step, skill or tool it executes. -->
      <SectionCard v-if="buildInFlight || stages.length > 0 || events.length > 0" title="Progress" icon="timeline">
        <div class="build-progress" data-test="build-progress">
          <div class="build-progress__track">
            <div
              class="build-progress__fill"
              :class="{ 'build-progress__fill--done': progressPct >= 100 }"
              :style="{ width: progressPct + '%' }"
              data-test="build-progress-fill"
            ></div>
          </div>
          <div class="build-progress__meta">
            <span v-if="currentStage" class="build-progress__stage">{{ stageLabel(currentStage) }}</span>
            <span class="build-progress__count" data-test="build-progress-count"
              >{{ doneStages }} of {{ totalStages }} stages</span
            >
            <span v-if="buildInFlight" class="build-progress__elapsed" data-test="build-progress-elapsed">{{
              seconds(elapsedMillis)
            }}</span>
          </div>
        </div>
        <div class="build-stages" data-test="build-stages">
          <span v-for="s in stages" :key="s.name" class="build-stage">
            <i
              class="material-icons build-stage__i"
              :class="{ 'build-stage__i--spin': s.state === 'started', 'text-negative': s.state === 'failed' }"
            >
              {{ s.state === 'started' ? 'progress_activity' : (s.state === 'done' ? 'check' : 'close') }}
            </i>
            {{ stageLabel(s.name) }}
            <span v-if="s.state !== 'started'" class="build-stage__t">{{ seconds(s.elapsedMillis) }}</span>
          </span>
        </div>
        <div v-if="events.length > 0" ref="eventsEl" class="build-events" data-test="build-events">
          <div v-for="(e, i) in events" :key="i" class="build-event">
            <span class="build-event__k" :class="e.kind === 'blocked' ? 'text-negative' : ''">{{ e.kind }}</span>
            <span class="build-event__m">{{ e.message }}</span>
          </div>
        </div>
      </SectionCard>

      <!-- The build's console: the model's output as it is produced, read three ways — the raw
           JSON, the flow it is writing as its pieces close, or the graph the canvas would draw
           for the same draft — so the answer can be read against what produced it. -->
      <SectionCard v-if="streamText !== '' || buildInFlight" title="Model stream" icon="stream">
        <template #actions>
          <div v-if="streamText !== ''" class="seg" role="tablist" aria-label="Model stream view">
            <button
              class="seg__b"
              :data-on="streamView === 'raw' ? '1' : ''"
              :aria-selected="streamView === 'raw'"
              aria-label="Show the raw model output"
              data-test="build-stream-view-raw"
              @click="streamView = 'raw'"
            >
              Raw
            </button>
            <button
              class="seg__b"
              :data-on="streamView === 'flow' ? '1' : ''"
              :aria-selected="streamView === 'flow'"
              aria-label="Show the stream as a flow"
              data-test="build-stream-view-flow"
              @click="streamView = 'flow'"
            >
              Flow
            </button>
            <button
              class="seg__b"
              :data-on="streamView === 'graph' ? '1' : ''"
              :aria-selected="streamView === 'graph'"
              aria-label="Show the stream as the canvas would draw it"
              data-test="build-stream-view-graph"
              @click="streamView = 'graph'"
            >
              Graph
            </button>
          </div>
        </template>
        <div v-if="buildInFlight && streamText === ''" class="text-caption text-grey-6" data-test="build-stream-waiting">
          The model's output appears here as it is produced.
        </div>
        <StreamGraph v-else-if="streamView === 'graph' && drafts.length > 0" :drafts="drafts" :writing="buildInFlight" :rewriting-step="rewritingStep" />
        <StreamFlow v-else-if="streamView === 'flow' && drafts.length > 0" :drafts="drafts" :writing="buildInFlight" :rewriting-step="rewritingStep" />
        <pre v-else ref="streamEl" class="build-stream bg-grey-1" data-test="build-stream">{{ streamText }}</pre>
      </SectionCard>

      <SectionCard title="Result" icon="terminal">
        <template #actions>
          <ModelRunTimer />
        </template>
        <div v-if="noEndpoint" class="text-warning" data-test="build-no-endpoint">
          <q-badge color="warning" label="model not configured" />
          <div class="q-mt-sm text-grey-7">{{ error }}</div>
        </div>
        <div v-else-if="error && !report" class="text-negative" data-test="build-error">{{ error }}</div>
        <div v-else-if="report" data-test="build-result">
          <div class="row q-gutter-sm items-center">
            <q-badge :color="report.status === 'BUILT' ? 'positive' : 'negative'" :label="report.status" />
            <q-badge v-if="report.specName" color="secondary" :label="`spec: ${report.specName}`" />
            <q-badge v-if="report.stage && report.status === 'BLOCKED'" color="warning" :label="`blocked at ${report.stage}`" />
            <q-badge v-if="report.score !== null" color="primary" :label="`score: ${report.score.toFixed(3)}`" />
          </div>
          <div v-if="report.lift !== null" class="q-mt-sm" data-test="build-lift">
            <q-badge color="primary" :label="`lift: ${signed(report.lift)}`" />
            <span class="q-ml-sm text-grey-7"
              >with-skill <span class="num">{{ fixed(report.withPassRate) }}</span> vs no-skill
              <span class="num">{{ fixed(report.withoutPassRate) }}</span></span
            >
          </div>
          <div v-if="report.issues.length > 0" class="text-negative q-mt-sm" data-test="build-issues">
            <div v-for="(issue, i) in report.issues" :key="i">{{ issue }}</div>
          </div>
          <div v-if="report.scan" class="q-mt-sm">
            <q-badge :color="verdictColor(report.scan.verdict)" :label="`security: ${report.scan.verdict}`" />
            <span class="text-grey-7 q-ml-sm">{{ report.scan.summary }}</span>
          </div>
          <div v-if="report.lifecycle" class="q-mt-sm">
            <q-badge :color="lifecycleColor(report.lifecycle.state)" :label="`lifecycle: ${report.lifecycle.state}`" />
            <q-badge color="secondary" :label="`baseline: ${report.lifecycle.baselinePassRate.toFixed(3)}`" />
          </div>
          <div v-if="report.published" class="text-positive q-mt-sm">
            published: {{ report.published.location }}{{ report.published.pushed ? ' (pushed)' : '' }}
          </div>
          <!-- The built skill itself: the SKILL.md and every script beside it, so a
               skill build shows the artifact it produced — scripts included — and not
               only its scores. An all-judgement skill reads its empty list here as the
               answer it is, not as a missing piece. -->
          <div v-if="report.skill" class="q-mt-md" data-test="build-skill-spec">
            <div class="row items-center q-mb-xs">
              <span class="text-subtitle2">Skill</span>
              <span class="q-ml-sm text-caption text-grey-7" data-test="build-skill-spec-count">
                {{ report.skill.scripts.length }} {{ report.skill.scripts.length === 1 ? 'script' : 'scripts' }}
              </span>
            </div>
            <div class="skill-spec">
              <div class="skill-spec__list" data-test="build-skill-spec-files">
                <button
                  v-for="f in skillSpecFiles"
                  :key="f.path"
                  class="skill-spec__file"
                  :class="{ 'skill-spec__file--active': f.path === selectedSpecFile }"
                  :data-test="'skill-spec-file:' + f.path"
                  @click="selectedSpecFile = f.path"
                >
                  {{ f.path }}
                </button>
              </div>
              <pre class="skill-spec__code bg-grey-1" data-test="build-skill-spec-file">{{ selectedSpecFileContent }}</pre>
            </div>
          </div>
          <!-- When the build produced both candidates it recommends one, but the pick is the
               user's: either is selectable, and the nodes and canvas door follow the choice. -->
          <div v-if="hasBothCandidates" class="q-mt-md" data-test="build-candidates">
            <div class="text-subtitle2 q-mb-xs">Candidates</div>
            <q-option-group
              v-model="chosen"
              :options="candidateOptions"
              type="radio"
              inline
              dense
              color="primary"
              data-test="build-candidate-group"
            />
          </div>
          <!-- The built unit's nodes, read-only: the canvas's own node vocabulary, so what the
               build stands behind reads like what the canvas draws — and the door to editing it. -->
          <div v-if="builtUnit" class="q-mt-md" data-test="build-nodes">
            <div class="row items-center q-mb-xs">
              <span class="text-subtitle2">Built nodes</span>
              <q-space />
              <button
                class="cbtn cbtn--accent"
                :disabled="openingCanvas"
                data-test="build-edit-canvas"
                @click="editOnCanvas"
              >
                <i class="material-icons">edit</i>{{ openingCanvas ? 'Opening…' : 'Edit on canvas' }}
              </button>
            </div>
            <div v-if="canvasError" class="text-negative text-caption q-mt-xs" data-test="build-canvas-error">
              {{ canvasError }}
            </div>
            <div v-for="row in builtNodes" :key="row.id" class="build-node">
              <span
                class="build-node__i"
                :style="{ background: `color-mix(in srgb, ${row.color} 18%, transparent)`, color: row.color }"
              >
                <i class="material-icons">{{ row.glyph }}</i>
              </span>
              <span class="build-node__m">
                <b>{{ row.title }}</b>
                <span v-if="row.note">{{ row.note }}</span>
              </span>
            </div>
          </div>
        </div>
        <EmptyState
          v-else
          icon="construction"
          title="Nothing built yet"
          hint="Describe a spec or point at its documents, pick a target, then build."
          data-test="build-empty"
        />
      </SectionCard>
    </div>
  </q-page>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, useTemplateRef } from 'vue'
import { useRouter } from 'vue-router'

import EmptyState from '../components/EmptyState.vue'
import ModelRunTimer from '../components/ModelRunTimer.vue'
import ModelSelect from '../components/ModelSelect.vue'
import PageHeader from '../components/PageHeader.vue'
import SectionCard from '../components/SectionCard.vue'
import StreamFlow from '../components/StreamFlow.vue'
import StreamGraph from '../components/StreamGraph.vue'
import { extractDrafts } from '../build/streamDraft'
import { buildStream, saveMultiAgentSpec, saveAgentSpec, uploadDocs } from '../api/client'
import { isModelNotConfigured } from '../api/types'
import type { BuildResponse, BuildTargetKind, RejectedDoc, SkillFile } from '../api/types'
import { openStoredMultiAgentSpec, openStoredAgentSpec } from '../composables/useSpecFiles'
import { state } from '../composables/useWorkspace'
import type { ComposeAgentSpec } from '../compose/model'
import { lifecycleColor } from '../improve/model'
import { buildDocsUploadForm } from '../workspace/docsUpload'
import { KIND_COLOR, NODE_GLYPH } from '../workspace/model'
import type { Kind } from '../workspace/model'

const description = ref('')
const docsPath = ref('')
const extract = ref(false)
const targetOptions = [
  { label: 'Agent spec', value: 'agent-spec' },
  { label: 'Skill + scripts', value: 'skill' },
]
const target = ref<BuildTargetKind>('agent-spec')
const selectedModel = ref<string>()
const uploading = ref(false)
const rejectedDocs = ref<RejectedDoc[]>([])
const filesRef = useTemplateRef<HTMLInputElement>('filesRef')
const folderRef = useTemplateRef<HTMLInputElement>('folderRef')
const report = ref<BuildResponse | null>(null)
const error = ref<string | null>(null)
const last = ref<BuildResponse | null>(null)
/** The built skill's open file; SKILL.md leads the list and opens with it. */
const selectedSpecFile = ref('SKILL.md')
const skillSpecFiles = computed<SkillFile[]>(() => {
  const skill = report.value?.skill
  if (!skill) return []
  return [{ path: 'SKILL.md', content: skill.skillMd }, ...skill.scripts]
})
const selectedSpecFileContent = computed(
  () => skillSpecFiles.value.find((f) => f.path === selectedSpecFile.value)?.content ?? '',
)
const streamText = ref('')
const buildInFlight = ref(false)
// Set from the build's "rewriting step" event; the stream views pulse this step while refine rewrites it.
const rewritingStep = ref<string | null>(null)
const streamEl = useTemplateRef<HTMLElement>('streamEl')
/** The stream opens as the graph the canvas would draw; Flow is the chain at a glance, Raw the JSON. */
const streamView = ref<'raw' | 'flow' | 'graph'>('graph')
const drafts = computed(() => extractDrafts(streamText.value))

interface StageLine {
  name: string
  state: 'started' | 'done' | 'failed'
  elapsedMillis: number
}
interface EventLine {
  kind: string
  message: string
}
const stages = ref<StageLine[]>([])
const events = ref<EventLine[]>([])
const eventsEl = useTemplateRef<HTMLElement>('eventsEl')

// The pipeline's shape per target, so the bar can say how far along the build is and how much of
// it is left — the stage list alone only ever reads backwards. A stage the backend adds beyond the
// list still counts, so the bar never claims a finish the build has not reached.
const AGENT_SPEC_STAGES = [
  'prepare', 'compile', 'validate', 'write-spec', 'generate-process',
  'evaluate', 'score', 'security', 'stamp', 'publish',
]
const SKILL_STAGES = ['prepare', 'generate', 'evals', 'benchmark', 'security', 'publish']
const totalStages = computed(() =>
  Math.max((target.value === 'skill' ? SKILL_STAGES : AGENT_SPEC_STAGES).length, stages.value.length))
const doneStages = computed(() => stages.value.filter((s) => s.state === 'done').length)
const currentStage = computed(() => {
  const running = stages.value.find((s) => s.state === 'started')
  return running?.name ?? stages.value.at(-1)?.name ?? null
})
const progressPct = computed(() => {
  if (report.value !== null) return 100
  if (totalStages.value === 0) return 0
  return Math.min(100, Math.round((doneStages.value / totalStages.value) * 100))
})
const elapsedMillis = ref(0)
let elapsedTimer: ReturnType<typeof setInterval> | undefined
let buildStartTs = 0
// The build's stream is aborted at unmount: the pane mounts bare, so navigating away mid-build
// would otherwise leave the connection, the reader loop and the elapsed timer running against
// an orphaned component — indefinitely if the stream hangs.
let buildAbort: AbortController | undefined

const openingCanvas = ref(false)
const canvasError = ref<string | null>(null)
const router = useRouter()

const noEndpoint = computed(() => isModelNotConfigured(last.value))

// The build produces up to two candidates and recommends one; the pane offers both and
// starts on the recommendation, so the pick is the user's, not the build's alone.
const chosen = ref<'spec' | 'multi-agent-spec'>('spec')
const hasBothCandidates = computed(
  () => report.value !== null && report.value.spec !== null && report.value.multiAgentSpec !== null)
const candidateOptions = computed(() => {
  const res = report.value
  if (res === null) return []
  const options: { label: string; value: 'spec' | 'multi-agent-spec' }[] = []
  if (res.spec !== null) {
    options.push({
      label: `agent · ${res.spec.manifest.name}${res.recommended === 'spec' ? ' · recommended' : ''}`,
      value: 'spec',
    })
  }
  if (res.multiAgentSpec !== null) {
    options.push({
      label: `multi-agent · ${res.multiAgentSpec.manifest.process}${res.recommended === 'multi-agent-spec' ? ' · recommended' : ''}`,
      value: 'multi-agent-spec',
    })
  }
  return options
})

/** The starting pick: the recommendation when it is one of the units that exists, else either unit. */
function pickDefault(res: BuildResponse): 'spec' | 'multi-agent-spec' {
  if (res.recommended === 'multi-agent-spec' && res.multiAgentSpec !== null) return 'multi-agent-spec'
  if (res.recommended === 'spec' && res.spec !== null) return 'spec'
  return (res.multiAgentSpec !== null) ? 'multi-agent-spec' : 'spec'
}

/** The built unit as the store's save takes it: the chosen candidate, falling back to either. */
const builtUnit = computed(() => {
  const res = report.value
  if (res === null) return null
  if (chosen.value === 'spec' && res.spec !== null) return { kind: 'spec' as const, spec: res.spec }
  if (chosen.value === 'multi-agent-spec' && res.multiAgentSpec !== null) {
    return { kind: 'multi-agent-spec' as const, spec: res.multiAgentSpec }
  }
  if (res.spec !== null) return { kind: 'spec' as const, spec: res.spec }
  if (res.multiAgentSpec !== null) return { kind: 'multi-agent-spec' as const, spec: res.multiAgentSpec }
  return null
})

interface BuiltNodeRow {
  id: string
  title: string
  note: string
  color: string
  glyph: string
}

/** The built unit's nodes in the order the canvas would draw them: the agent, its steps, the goal. */
const builtNodes = computed<BuiltNodeRow[]>(() => {
  const unit = builtUnit.value
  if (unit === null) return []
  if (unit.kind === 'spec') return specNodeRows(unit.spec)
  const members = unit.spec.agents ?? []
  return members.flatMap((member, i) => memberNodeRows(member, i, members.length))
})

function specNodeRows(spec: ComposeAgentSpec): BuiltNodeRow[] {
  return [
    nodeRow(`agent:${spec.manifest.name}`, spec.manifest.name,
      `${spec.manifest.version} · ${spec.steps.length} steps`, 'agent'),
    ...spec.steps.map((s, i) => nodeRow(`step:${i}`, s.name, s.description, 'step')),
    nodeRow('goal', spec.goal.name, spec.goal.description, 'goal'),
  ]
}

function memberNodeRows(member: ComposeAgentSpec, index: number, total: number): BuiltNodeRow[] {
  return [
    nodeRow(`agent:${member.manifest.name}`, member.manifest.name, `member ${index + 1} of ${total}`, 'agent'),
    ...member.steps.map((s, i) => nodeRow(`step:${index}:${i}`, s.name, s.description, 'step')),
  ]
}

function nodeRow(id: string, title: string, note: string, kind: Kind): BuiltNodeRow {
  return { id, title, note, color: KIND_COLOR[kind], glyph: NODE_GLYPH[kind] }
}

/** Exactly one input, as the CLI demands: a description or a docs directory, never both. */
const canBuild = computed(
  () => (description.value.trim() !== '' ? 1 : 0) + (docsPath.value.trim() !== '' ? 1 : 0) === 1,
)
const inputHint = computed(() => {
  if (description.value.trim() !== '' && docsPath.value.trim() !== '') {
    return 'Describe the spec or point at its documents — not both.'
  }
  return 'Describe the spec or point at its documents to build.'
})

function verdictColor(v: string): string {
  return v === 'SAFE' ? 'positive' : v === 'REVIEW' ? 'warning' : 'negative'
}

function signed(v: number): string {
  return `${v >= 0 ? '+' : ''}${v.toFixed(3)}`
}

function fixed(v: number | null): string {
  return v === null ? '—' : v.toFixed(3)
}

/** The browser's pickers hand the files over; the upload turns them into a server-side docs dir. */
async function onDocsPicked(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  // Clearing the field makes re-picking the same files still fire a change event.
  input.value = ''
  if (files.length === 0) return
  uploading.value = true
  try {
    const res = await uploadDocs(buildDocsUploadForm(files))
    rejectedDocs.value = res.rejected
    if (res.ok && res.path) {
      docsPath.value = res.path
      error.value = null
    } else {
      error.value = res.error ?? 'The upload brought no documents.'
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e)
  } finally {
    uploading.value = false
  }
}

async function doBuild() {
  if (!canBuild.value) {
    error.value = 'Describe the spec or point at its documents.'
    return
  }
  error.value = null
  report.value = null
  streamText.value = ''
  selectedSpecFile.value = 'SKILL.md'
  stages.value = []
  events.value = []
  canvasError.value = null
  streamView.value = 'graph'
  rewritingStep.value = null
  buildInFlight.value = true
  elapsedMillis.value = 0
  buildStartTs = Date.now()
  clearInterval(elapsedTimer)
  elapsedTimer = setInterval(() => {
    elapsedMillis.value = Date.now() - buildStartTs
  }, 100)
  buildAbort = new AbortController()
  try {
    const res = await buildStream(
      {
        description: description.value.trim() || undefined,
        docsPath: docsPath.value.trim() || undefined,
        extract: extract.value,
        target: target.value,
        model: selectedModel.value,
      },
      {
        onDelta: (delta) => {
          streamText.value += delta
          scrollStreamToEnd()
        },
        onStage: (name, state, elapsedMillis) => {
          const line = stages.value.find((s) => s.name === name)
          if (line) {
            line.state = state
            line.elapsedMillis = elapsedMillis
          }
          else {
            stages.value.push({ name, state, elapsedMillis })
          }
          // The refine loop emits no stage frames mid-rewrite, so this ends the announced rewrite.
          rewritingStep.value = null
        },
        onEvent: (kind, message) => {
          events.value.push({ kind, message })
          scrollEventsToEnd()
          rewritingStep.value = /rewriting step '([^']+)'/.exec(message)?.[1] ?? null
        },
      },
      buildAbort.signal,
    )
    last.value = res
    report.value = res
    chosen.value = pickDefault(res)
    if (res.error) {
      error.value = res.error
    }
  } catch (e) {
    last.value = null
    error.value = e instanceof Error ? e.message : String(e)
  } finally {
    buildInFlight.value = false
    rewritingStep.value = null
    clearInterval(elapsedTimer)
    elapsedTimer = undefined
    elapsedMillis.value = Date.now() - buildStartTs
  }
}

// The abort rejects the pending buildStream, whose own finally clears the elapsed timer —
// nothing of the build outlives the pane.
onBeforeUnmount(() => {
  buildAbort?.abort()
})

/** The console follows the model's output: the view stays at the bottom while tokens land. */
function scrollStreamToEnd(): void {
  void nextTick(() => {
    const el = streamEl.value
    if (el) {
      el.scrollTop = el.scrollHeight
    }
  })
}

/** The event log follows the build's details: the view stays at the bottom while they land. */
function scrollEventsToEnd(): void {
  void nextTick(() => {
    const el = eventsEl.value
    if (el) {
      el.scrollTop = el.scrollHeight
    }
  })
}

/** The stage's name as the timeline reads it: the wire's hyphens are prose's spaces. */
function stageLabel(name: string): string {
  return name.replace(/-/g, ' ')
}

function seconds(millis: number): string {
  return `${(millis / 1000).toFixed(1)}s`
}

/**
 * The built unit joins the store under its own name, then opens on the canvas — the same door
 * the welcome screen takes. A save or an open the backend refuses keeps the pane and says why;
 * only a success leaves.
 */
async function editOnCanvas(): Promise<void> {
  const unit = builtUnit.value
  if ((unit === null) || openingCanvas.value) return
  openingCanvas.value = true
  canvasError.value = null
  try {
    const saved = (unit.kind === 'spec') ? await saveAgentSpec({ spec: unit.spec })
      : await saveMultiAgentSpec({ spec: unit.spec })
    if (!saved.ok || (saved.name === null)) {
      canvasError.value = saved.error ?? 'The database refused the save.'
      return
    }
    const opened = (unit.kind === 'spec') ? await openStoredAgentSpec(saved.name)
      : await openStoredMultiAgentSpec(saved.name)
    if (opened.tone === 'negative') {
      canvasError.value = `${opened.message} — ${opened.caption}`
      return
    }
    state.view = 'canvas'
    void router.push('/')
  } finally {
    openingCanvas.value = false
  }
}

</script>

<style scoped>
/* The pickers the browser owns: hidden, clicked by the upload buttons. */
.build-upload-input {
  display: none;
}

/* The build's progress: a bar over the pipeline, the stage timeline and detail log beneath. */
.build-progress {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin-bottom: 10px;
}
.build-progress__track {
  height: 6px;
  border-radius: 3px;
  background: color-mix(in srgb, var(--p-ink-4) 18%, transparent);
  overflow: hidden;
}
.build-progress__fill {
  height: 100%;
  border-radius: 3px;
  background: var(--p-accent);
  transition: width 0.3s ease;
}
.build-progress__fill--done {
  background: var(--q-positive, #21ba7b);
}
.build-progress__meta {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 11.5px;
  color: var(--p-ink-3);
}
.build-progress__stage {
  font-weight: 600;
  color: var(--p-ink-2);
}
.build-progress__count {
  color: var(--p-ink-4);
}
.build-progress__elapsed {
  color: var(--p-ink-4);
  font-variant-numeric: tabular-nums;
}

.build-stages {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 16px;
}
.build-stage {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: var(--p-ink-3);
}
.build-stage__i {
  font-size: 15px;
}
.build-stage__i--spin {
  animation: build-stage-spin 1.1s linear infinite;
}
@keyframes build-stage-spin {
  to {
    transform: rotate(360deg);
  }
}
.build-stage__t {
  color: var(--p-ink-4);
  font-size: 11px;
}

/* The detail log: one line per observable detail, the kind a fixed-width rail. */
.build-events {
  margin-top: 10px;
  max-height: 220px;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.build-event {
  display: flex;
  gap: 10px;
  font-size: 12px;
}
.build-event__k {
  flex: 0 0 58px;
  text-align: right;
  font-size: 10.5px;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--p-ink-4);
}
.build-event__m {
  color: var(--p-ink-2);
  word-break: break-word;
}

/* The built skill: the file list beside the open file's content, both scrolling in
   place so a long script does not push the report off the pane. */
.skill-spec {
  display: flex;
  gap: 10px;
  align-items: stretch;
}
.skill-spec__list {
  width: 200px;
  flex: none;
  display: flex;
  flex-direction: column;
  gap: 2px;
  overflow-y: auto;
  max-height: 320px;
}
.skill-spec__file {
  display: block;
  width: 100%;
  padding: 6px 10px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--text-strong, #e2e8f0);
  font-family: var(--mono);
  font-size: 12px;
  text-align: left;
  cursor: pointer;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.skill-spec__file:hover {
  background: var(--tint-soft);
}
.skill-spec__file--active {
  background: var(--tint-soft);
  color: var(--tint-text);
}
.skill-spec__code {
  margin: 0;
  padding: 10px 12px;
  flex: 1;
  min-width: 0;
  max-height: 320px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 12px;
}

/* The build's console: surface, border and radius come from the .bg-grey-1 inset recipe
   (global.css); the box scrolls and follows the model's output. */
.build-stream {
  margin: 0;
  padding: 10px 12px;
  max-height: 320px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 12px;
}

/* The built unit's nodes, read-only: a glyph tile per kind over the name and the note, the
   rail's spec-panel entry shape shrunk to the pane's width. */
.build-node {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 4px 0;
}
.build-node__i {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 8px;
  flex-shrink: 0;
}
.build-node__i .material-icons {
  font-size: 17px;
}
.build-node__m {
  display: flex;
  flex-direction: column;
  min-width: 0;
}
.build-node__m b {
  font-size: 12.5px;
}
.build-node__m span {
  font-size: 11px;
  color: var(--p-ink-4);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>
