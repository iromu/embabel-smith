<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The simplified view: the same graph, reduced to the controls a normal run needs. Everything here
  writes into the shared store through setBind, so a control moved in this view moves the canvas
  inspector's field for the same key, and the run output is the transcript the steps actually
  emitted rather than a second, prettier account of them.
-->
<template>
  <div class="gen">
    <q-splitter v-model="split" :limits="[26, 46]" separator-style="background: transparent" :style="{ '--split': split + '%' }" style="height: 100%">
      <template #before>
        <div class="gen__left">
          <div class="gen__h">
            <h2>Run</h2>
            <span>{{ planner }} · {{ state.spec || '—' }}/{{ state.agent || '—' }}</span>
          </div>

          <div v-if="agents.length > 1" class="blk">
            <span class="eyebrow">Agent <em>{{ state.spec }}/{{ state.agent }}</em></span>
            <div class="seg" role="group" aria-label="Agent">
              <button
                v-for="a in agents"
                :key="a"
                class="seg__b"
                :data-on="state.agent === a ? '1' : ''"
                :aria-pressed="state.agent === a"
                @click="state.agent = a"
              >
                {{ a }}
              </button>
            </div>
            <p class="note" style="margin: 9px 0 0">{{ agentDesc }}</p>
          </div>

          <div class="blk">
            <span class="eyebrow">Request <em>{{ state.request.length }} chars</em></span>
            <q-input
              :model-value="state.request"
              type="textarea"
              autogrow
              filled
              dark
              dense
              input-aria-label="Request"
              placeholder="What should the agent do?"
              @update:model-value="writeRequest"
            />
          </div>

          <div class="blk">
            <span class="eyebrow">Model + trust</span>
            <q-select
              :model-value="state.modelRole || null"
              :options="MODEL_ROLES"
              label="model role"
              dense
              filled
              dark
              options-dense
              use-input
              fill-input
              new-value-mode="add"
              clearable
              input-aria-label="Model role"
              @update:model-value="write('modelRole', String($event ?? ''))"
            />
            <q-select
              :model-value="state.model || null"
              :options="catalogModels"
              label="model"
              dense
              filled
              dark
              options-dense
              use-input
              fill-input
              new-value-mode="add"
              clearable
              input-aria-label="Model"
              style="margin-top: 8px"
              @update:model-value="write('model', String($event ?? ''))"
            />
            <q-select
              :model-value="planner"
              :options="PLANNER_TYPES"
              label="planner"
              dense
              filled
              dark
              options-dense
              input-aria-label="Planner"
              style="margin-top: 8px"
              @update:model-value="setPlanner(String($event))"
            />
            <div class="tier" role="group" aria-label="Trust tier">
              <button
                v-for="t in TRUST_TIERS"
                :key="t.id"
                class="tier__b"
                :class="{ 'tier__b--on': state.trustTier === t.id }"
                @click="write('trustTier', t.id)"
              >
                {{ t.id }}
                <span class="tier__g">{{ t.groups }}</span>
              </button>
            </div>
            <div class="kv" style="margin-top: 8px">
              <span>tool groups</span><b>{{ tierGroups }}</b>
            </div>
            <p class="note" style="margin: 4px 0 0">{{ tierNote }}</p>
          </div>

          <div class="blk">
            <span class="eyebrow">Budget</span>
            <div class="card">
              <div class="card__r">
                <div class="card__l"><b>max steps</b><span>ceiling the planner works to</span></div>
                <span class="card__x">{{ state.maxSteps }}</span>
              </div>
              <q-slider
                v-model="maxSteps"
                :min="1"
                :max="30"
                :step="1"
                :label-value="String(state.maxSteps)"
                label
                dense
                markers
                color="primary"
                marker-color="primary"
                class="q-mt-xs"
              />
            </div>
            <div class="card">
              <div class="card__r">
                <div class="card__l"><b>cost budget</b><span>run stops when cost passes it</span></div>
                <span class="card__x">${{ state.budget.toFixed(2) }}</span>
              </div>
              <q-slider
                v-model="budget"
                :min="0.1"
                :max="2"
                :step="0.05"
                :label-value="'$' + state.budget.toFixed(2)"
                label
                dense
                color="primary"
                class="q-mt-xs"
              />
              <div v-if="costPerStepText" class="kv" style="margin-top: 4px">
                <span>≈ cost per step</span><b>{{ costPerStepText }}<template v-if="affordable !== null"> · {{ affordable }} steps</template></b>
              </div>
            </div>
          </div>

          <div class="row items-center q-col-gutter-sm">
            <div class="col">
              <button class="cbtn cbtn--go" style="width: 100%; justify-content: center; height: 36px" :disabled="state.running" @click="$emit('run', 'app')">
                <i class="material-icons">{{ state.running ? 'pending' : 'play_arrow' }}</i>
                {{ state.running ? 'Running…' : 'Run' }}
              </button>
            </div>
            <div class="col-auto">
              <button class="cbtn cbtn--accent" style="height: 36px" @click="state.view = 'canvas'"><i class="material-icons">account_tree</i> Open in canvas</button>
            </div>
          </div>
        </div>
      </template>

      <template #after>
        <div class="gen__right">
          <div class="gen__col" style="padding: 14px 18px 14px; gap: 12px">
            <div>
              <div class="runbar">
                <b>{{ stepName }}</b>
                <span class="tabular" style="color: var(--p-ink-3)">step {{ stepNow }}/{{ stepTotal }}</span>
                <span v-if="tokensText || costText" class="runbar__m">
                  <b v-if="tokensText" class="num">{{ tokensText }} tok</b>
                  <b v-if="costText" class="num">{{ costText }}</b>
                  <span class="meter" :class="meterClass" :title="`budget $${state.budget.toFixed(2)}`">
                    <i class="meter__bar" :style="{ width: meterPct + '%' }"></i>
                  </span>
                </span>
                <q-badge v-if="!state.running && run" :color="run.verdict === 'pass' ? 'positive' : 'negative'" :label="run.verdict" />
              </div>
              <q-linear-progress
                v-if="state.running"
                :value="state.progress.pct / 100"
                color="positive"
                height="2px"
                animation-speed="240"
              />
            </div>

            <div style="flex: 1 1 auto; min-height: 0; position: relative; display: flex; flex-direction: column">
              <div class="shot__h">
                <span class="eyebrow">Transcript</span>
                <span>{{ lines.length }} line{{ lines.length === 1 ? '' : 's' }}</span>
              </div>
              <q-slide-transition>
                <div v-if="!lines.length" class="note">
                  Nothing emitted yet. {{ state.runs.length ? 'Pick a previous run to read its transcript.' : 'Run fills this as the planner and each step report, tool call by tool call.' }}
                </div>
              </q-slide-transition>
              <div v-show="lines.length" style="flex: 1 1 auto; min-height: 0; position: relative">
                <q-scroll-area ref="scroller" style="position: absolute; inset: 0">
                  <div class="transcript">
                    <div
                      v-for="(l, i) in lines"
                      :key="i"
                      class="tline"
                      :class="`tline--${l.kind}`"
                      :data-fail="l.kind === 'verdict' && isFail(l) ? '1' : '0'"
                    >
                      <span class="tline__g">{{ glyph(l) }}</span>
                      <span class="tline__t">
                        {{ l.text }}
                        <span v-if="l.detail" class="tline__d">{{ l.detail }}</span>
                      </span>
                      <span v-if="l.ms !== undefined" class="tline__ms">{{ l.ms }} ms</span>
                    </div>
                  </div>
                </q-scroll-area>
              </div>
            </div>

            <div style="flex: 0 0 auto; display: flex; flex-direction: column; gap: 12px; max-height: 46%; overflow-y: auto">
              <div v-if="arts.length">
                <div class="shot__h">
                  <span class="eyebrow">Artifacts</span>
                  <span>{{ arts.length }}</span>
                </div>
                <div class="arts">
                  <div v-for="a in arts" :key="a.name" class="art">
                    <div class="art__h">
                      <q-chip class="art__k" dense :label="a.typeName" />
                      <b>{{ a.summary }}</b>
                    </div>
                    <div class="art__l">
                      <div v-for="l in a.lines" :key="l">{{ l }}</div>
                    </div>
                  </div>
                </div>
              </div>

              <div>
                <div class="shot__h">
                  <span class="eyebrow">Previous runs</span>
                  <span>{{ state.runs.length }} this session</span>
                </div>
                <div v-if="!state.runs.length" class="note">
                  No run yet. Run {{ state.agent }} against the {{ state.spec }} spec — a request that names a failing check, or one containing "break", lands a fail verdict here.
                </div>
                <div v-else class="runs">
                  <div
                    v-for="r in state.runs"
                    :key="r.id"
                    class="runrow"
                    :class="{ 'runrow--on': r.id === runId }"
                    :data-verdict="r.verdict"
                    @click="state.activeRun = r.id"
                  >
                    <span class="runrow__v" :title="r.verdict"></span>
                    <span class="ellipsis">
                      <b>{{ r.agent }}</b>
                      <span class="num" style="color: var(--p-ink-4)">· {{ r.steps.join(' → ') }}</span>
                    </span>
                    <span class="runrow__m">
                      {{ runMeta(r, moneyText) }}
                      <q-btn flat dense round size="14px" icon="info" aria-label="Run detail" @click.stop>
                        <q-tooltip anchor="center left" self="center right" :delay="350">Run detail</q-tooltip>
                        <q-popup-edit :model-value="r.request" title="Run detail" buttons dark color="positive" anchor="center left" self="center right">
                          <div class="kv"><span>agent</span><b>{{ r.agent }}</b></div>
                          <div class="kv"><span>steps</span><b>{{ r.steps.join(' → ') }}</b></div>
                          <div class="kv"><span>verdict</span><b>{{ r.verdict }}</b></div>
                          <div class="kv"><span>planner</span><b>{{ state.planner }}</b></div>
                          <p class="note" style="margin: 9px 0 0">{{ r.request }}</p>
                        </q-popup-edit>
                      </q-btn>
                    </span>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>
      </template>
    </q-splitter>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { MODEL_ROLES, PLANNER_TYPES, TRUST_TIERS } from '../workspace/model'
import { hhmm, metric, moneyText, runMeta } from '../workspace/format'
import { activeRun, findNode, nodes, plannerValue, setBind, setPlanner, state } from '../composables/useWorkspace'
import { platformModel, prices } from '../composables/useStudioData'
import { useModelCatalog } from '../composables/useModelCatalog'
import type { Artifact, BindKey, Run, TranscriptLine } from '../workspace/model'

defineEmits<{ run: [source: string] }>()

/** The platform's model catalog — the model selector's vocabulary, sorted at the data source. */
const { models: catalogModels } = useModelCatalog()

/** The agents the loaded graph holds — the segment's buttons, and empty at boot. */
const agents = computed(() =>
  nodes.value
    .filter((n) => n.data.kind === 'agent')
    .map((n) => n.data.title)
    .sort((a, b) => a.localeCompare(b)),
)

const GLYPH: Record<TranscriptLine['kind'], string> = {
  plan: '▸',
  model: '◆',
  tool: '⚙',
  type: '◇',
  verdict: '✓',
  note: '·',
}

const split = ref(31)
const scroller = ref<{ setScrollPosition: (axis: 'vertical' | 'horizontal', position: number, duration: number) => void } | null>(null)

const runId = computed(() => state.activeRun ?? activeRun()?.id ?? null)
const run = computed(() => activeRun())

/** The transcript and artifacts are the run's own record — the run the panel is showing is the only source. */
const lines = computed<TranscriptLine[]>(() => run.value?.transcript ?? [])
const arts = computed<Artifact[]>(() => run.value?.artifacts ?? [])

const agentDesc = computed(() => findNode(`agent:${state.agent}`)?.data.desc ?? 'No agent node in the loaded spec.')

/** The planner select mirrors the selected agent's declared planner, so it reads the spec, not the
 * workspace default, and an edit here is the edit a save carries into the spec. */
const planner = computed(() => plannerValue())

const tier = computed(() => TRUST_TIERS.find((t) => t.id === state.trustTier) ?? TRUST_TIERS[0])
const tierGroups = computed(() => tier.value.groups)
const tierNote = computed(() => `${tier.value.id} — ${tier.value.note}`)

/**
 * What a step costs for the affordability hint: the configured price of the model runs are attributed
 * to. The studio had a constant here (0.012) that no backend DTO backs, so the figure now comes from
 * the price map the user configures — and when nothing is priced, there is no figure to show.
 */
const pricePerStep = computed<number | undefined>(() => {
  const price = prices.value[platformModel.value ?? '']
  return price === undefined || Number.isNaN(price) ? undefined : price
})
const costPerStepText = computed(() => metric(pricePerStep.value, moneyText))
/** How many steps the budget buys at that price; an unpriced or free model buys no countable number. */
const affordable = computed<number | null>(() => (pricePerStep.value && pricePerStep.value > 0 ? Math.floor(state.budget / pricePerStep.value) : null))

const stepName = computed(() => {
  if (state.running) return state.progress.node
  if (run.value) return run.value.verdict === 'pass' ? 'goal reached' : 'stopped'
  return 'idle'
})
const stepNow = computed(() => (state.running ? state.progress.step : run.value ? run.value.steps.length : 0))
const stepTotal = computed(() => (state.running ? state.progress.total : run.value ? run.value.steps.length : 0))
// While a run is in flight state.progress holds 0 placeholders, not measurements — a printed 0 would read as a free run.
const tokens = computed<number | undefined>(() => (state.running ? state.progress.tokens || undefined : run.value?.tokens))
const cost = computed<number | undefined>(() => (state.running ? state.progress.cost || undefined : run.value?.cost))
const tokensText = computed(() => metric(tokens.value, (v) => v.toLocaleString()))
const costText = computed(() => metric(cost.value, moneyText))

/** The meter measures cost against the budget, so it goes amber before it goes red. */
const meterPct = computed(() => Math.min(100, Math.round(((cost.value ?? 0) / Math.max(0.05, state.budget)) * 100)))
const meterClass = computed(() => ((cost.value ?? 0) > state.budget ? 'meter--over' : meterPct.value > 80 ? 'meter--warn' : ''))

const maxSteps = computed<number>({
  get: () => state.maxSteps,
  set: (v) => setBind('maxSteps', String(v)),
})
const budget = computed<number>({
  get: () => state.budget,
  set: (v) => setBind('budget', String(v)),
})

function write(key: BindKey, value: string): void {
  setBind(key, value)
}
function writeRequest(value: string | number | null): void {
  setBind('request', String(value ?? ''))
}
function glyph(line: TranscriptLine): string {
  if (line.kind !== 'verdict') return GLYPH[line.kind]
  return isFail(line) ? '✕' : '✓'
}

/** The store writes the failure verdicts as prose, so the line's text is the only signal. */
function isFail(line: TranscriptLine): boolean {
  return /not reached|stopped|fail/i.test(line.text)
}

/** Keep the newest line in view while a run is writing, and when a run is selected from history. */
watch(
  () => lines.value.length,
  () => scroller.value?.setScrollPosition('vertical', 1e6, 120),
)
</script>
