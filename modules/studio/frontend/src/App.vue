<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The workspace shell: chrome that says what is loaded (spec, agent, version) and states global
  state once, an icon rail with a sliding panel, and the two views. Nothing here scrolls the
  document — the views own their own scrolling regions.
-->
<template>
  <div class="frame" tabindex="-1">
    <header class="shell__head">
      <div class="brand">
        <span class="brand__mark"></span>
        <span class="brand__name">Embabel</span>
        <span class="brand__sub">studio</span>
      </div>

      <span class="crumb__sep">/</span>
      <q-btn flat dense no-caps class="crumb__here" style="text-transform: none">
        {{ state.spec || '—' }}
        <i class="material-icons" style="font-size: 15px; color: var(--p-ink-4)">expand_more</i>
        <q-menu anchor="bottom left" self="top left" :offset="[0, 6]" style="min-width: 230px">
          <div style="padding: 6px 0">
            <div class="eyebrow" style="padding: 6px 12px 4px">Loaded specs</div>
            <q-item v-for="p in specNames" :key="p" v-close-popup clickable :active="p === state.spec" @click="selectSpec(p)">
              <q-item-section avatar><q-icon :name="p === state.spec ? 'check_circle' : 'inventory_2'" size="18px" /></q-item-section>
              <q-item-section>
                <q-item-label>{{ p }}</q-item-label>
                <q-item-label caption>{{ p === state.spec ? (goals.length ? `${goals.length} goals` : 'loaded') : 'not inspected' }}</q-item-label>
              </q-item-section>
            </q-item>
            <div v-if="liveError" class="note" style="padding: 6px 12px">{{ liveError }}</div>
          </div>
        </q-menu>
      </q-btn>

      <q-btn v-if="canvasAgents.length > 1" flat dense no-caps class="crumb__here" style="text-transform: none" @click="pickAgent(state.agent)">
        {{ state.agent }}
        <i class="material-icons" style="font-size: 15px; color: var(--p-ink-4)">expand_more</i>
        <q-menu anchor="bottom left" self="top left" :offset="[0, 6]" style="min-width: 250px">
          <q-list dense style="padding: 4px 0">
            <q-item v-for="a in canvasAgents" :key="a.title" v-close-popup clickable :active="a.title === state.agent" @click="pickAgent(a.title)">
              <q-item-section avatar><q-icon name="smart_toy" size="18px" /></q-item-section>
              <q-item-section>
                <q-item-label>{{ a.title }}</q-item-label>
                <q-item-label caption>{{ a.desc }}</q-item-label>
              </q-item-section>
            </q-item>
          </q-list>
        </q-menu>
      </q-btn>

      <q-badge v-if="state.dirty" color="warning" label="edited" class="q-ml-xs" />
      <span class="crumb" style="color: var(--p-ink-4)">v1.0.0 · {{ state.savedAt }}</span>

      <div class="head__spacer"></div>

      <div class="seg" role="tablist" aria-label="View">
        <button
          class="seg__b"
          role="tab"
          :data-on="state.view === 'canvas' ? '1' : ''"
          :aria-selected="state.view === 'canvas'"
          @click="showView('canvas')"
        >
          <i class="material-icons">account_tree</i> Canvas
        </button>
        <button
          class="seg__b"
          role="tab"
          :data-on="state.view === 'app' ? '1' : ''"
          :aria-selected="state.view === 'app'"
          @click="showView('app')"
        >
          <i class="material-icons">view_sidebar</i> Simplified
        </button>
      </div>

      <div class="head__spacer"></div>

      <FileToolbar />

      <q-btn
        flat
        dense
        round
        icon="queue"
        class="hbtn"
        :class="{ 'hbtn--on': queueOpen }"
        aria-label="Run queue"
        :aria-expanded="queueOpen"
        @click="queueOpen = !queueOpen"
      >
        <span class="count" :class="state.queue.length ? 'count--go' : ''">{{ state.queue.length }}</span>
        <q-tooltip>Run queue</q-tooltip>
      </q-btn>

      <ShortcutsMenu />
    </header>

    <!-- The fallback warning: up while the H2 snapshot answers, until an external endpoint is
         configured and the data migrated out of it. -->
    <div v-if="storageStatus?.mode === 'fallback-h2'" class="dbwarn" data-test="storage-fallback-banner">
      <i class="material-icons">warning</i>
      <span>
        Running on the temporary H2 database — the configured endpoint is unreachable{{ storageStatus.error ? ` (${storageStatus.error})` : '' }}.
        Data stays here until you configure the database in Settings → Storage and migrate it.
      </span>
      <button class="cbtn cbtn--accent" data-test="storage-fallback-open-settings" @click="openSettingsRail">
        <i class="material-icons">settings</i>Open settings
      </button>
    </div>

    <div class="stage">
      <!-- The boot curtain: checks the model and the database, then hands off to the welcome screen. -->
      <splash-screen v-if="state.view === 'splash'" />

      <!-- The welcome screen: directions and doors, not a canvas holding a spec nobody asked for. -->
      <welcome-screen v-if="state.view === 'welcome'" @opened="report" />

      <flow-canvas ref="canvas" v-show="state.view === 'canvas'" @run="start" />

      <transition name="fade">
        <div v-if="state.view === 'canvas' && state.panelOpen" class="panel">
          <div class="panel__h">
            <b>{{ PANEL_TITLE[state.rail] }}</b>
            <q-btn flat dense round icon="close" color="negative" aria-label="Close panel" @click="state.panelOpen = false" />
          </div>

          <div class="panel__b">
            <template v-if="state.rail === 'spec'">
              <q-input v-model="search" dense filled dark placeholder="Filter this spec" aria-label="Filter this spec">
                <template #prepend><q-icon name="search" size="17px" /></template>
              </q-input>
              <div v-for="g in groups" :key="g.title" class="grp">
                <div class="grp__h">{{ g.title }}</div>
                <div
                  v-for="e in g.items"
                  :key="e.id"
                  class="entry"
                  role="button"
                  tabindex="0"
                  draggable="true"
                  @dragstart="onDragStart($event, e.id)"
                  @click="pick(e)"
                  @keydown.enter="pick(e)"
                  @keydown.space.prevent="pick(e)"
                >
                  <span class="entry__sw" :style="{ background: `color-mix(in srgb, ${KIND_COLOR[e.kind]} 18%, transparent)`, color: KIND_COLOR[e.kind] }">
                    <i class="material-icons">{{ NODE_GLYPH[e.kind] }}</i>
                  </span>
                  <span class="entry__t"><b>{{ e.title }}</b><span>{{ e.note }}</span></span>
                  <i class="material-icons entry__go">near_me</i>
                </div>
              </div>
              <div v-if="!groups.length" class="note" style="margin-top: 8px">Nothing in this spec matches “{{ search }}”.</div>
            </template>

            <template v-else-if="state.rail === 'runs'">
              <div v-if="!state.runs.length" class="note">No runs yet. A run records its plan, tool calls, cost and verdict.</div>
              <div
                v-for="r in state.runs"
                :key="r.id"
                class="hist"
                role="button"
                tabindex="0"
                @click="pickRun(r.id)"
                @keydown.enter="pickRun(r.id)"
                @keydown.space.prevent="pickRun(r.id)"
              >
                <span class="hist__i" :style="{ background: r.verdict === 'pass' ? 'var(--p-go-soft)' : 'var(--p-hot-soft)' }">
                  <q-icon :name="r.verdict === 'pass' ? 'task_alt' : 'report'" size="20px" :color="r.verdict === 'pass' ? 'positive' : 'negative'" style="margin-top: 13px" />
                </span>
                <span class="hist__m">
                  <p>{{ r.agent.split('/')[1] }} · {{ r.steps.join(' → ') }}</p>
                  <span>{{ runMeta(r, moneyText) }}</span>
                </span>
              </div>
            </template>

            <template v-else-if="state.rail === 'settings'">
              <div class="grp">
                <div class="grp__h">Model layer</div>
                <q-select
                  :model-value="state.modelRole || null"
                  :options="MODEL_ROLES"
                  label="role in use"
                  dense
                  filled
                  dark
                  use-input
                  fill-input
                  new-value-mode="add"
                  clearable
                  @update:model-value="state.modelRole = String($event ?? '')"
                />
                <q-select
                  :model-value="state.model || null"
                  :options="catalogModels"
                  label="model"
                  dense
                  filled
                  dark
                  use-input
                  fill-input
                  new-value-mode="add"
                  clearable
                  style="margin-top: 8px"
                  @update:model-value="state.model = String($event ?? '')"
                />
                <div class="kv" style="margin-top: 8px"><span>endpoint</span><b>{{ state.endpoint }}</b></div>
                <q-select :model-value="planner" :options="PLANNER_TYPES" label="planner" dense filled dark emit-value map-options style="margin-top: 8px" @update:model-value="setPlanner(String($event))" />
                <div class="kv"><span>cost budget</span><b>{{ state.budget.toFixed(2) }}</b></div>
              </div>

              <div class="grp">
                <div class="grp__h">Storage</div>
                <q-input
                  v-model="dbUrl"
                  dense
                  filled
                  dark
                  label="Spec database endpoint"
                  placeholder="jdbc:postgresql://localhost:5433/embabel_smith"
                  data-test="storage-url"
                />
                <div style="display: flex; gap: 8px; margin-top: 8px">
                  <q-input v-model="dbUser" dense filled dark label="User" style="flex: 1" data-test="storage-user" />
                  <q-input v-model="dbPassword" dense filled dark label="Password" type="password" style="flex: 1" data-test="storage-password" />
                </div>
                <q-select
                  v-model="traceType"
                  :options="TRACE_BACKENDS"
                  label="Trace backend"
                  dense
                  filled
                  dark
                  emit-value
                  map-options
                  data-test="storage-trace-type"
                  style="margin-top: 8px"
                />
                <template v-if="traceType === 'postgres-separate'">
                  <q-input v-model="traceUrl" dense filled dark label="Trace database endpoint" style="margin-top: 8px" data-test="storage-trace-url" />
                  <div style="display: flex; gap: 8px; margin-top: 8px">
                    <q-input v-model="traceUser" dense filled dark label="User" style="flex: 1" data-test="storage-trace-user" />
                    <q-input v-model="tracePassword" dense filled dark label="Password" type="password" style="flex: 1" data-test="storage-trace-password" />
                  </div>
                </template>
                <div class="note" style="margin-top: 8px">A blank password means unchanged — saving never wipes the stored one.</div>
                <button class="cbtn cbtn--go" style="margin-top: 8px" :disabled="savingStorage" data-test="storage-save" @click="saveStorage">
                  <i class="material-icons">save</i>{{ savingStorage ? 'Saving…' : 'Save storage' }}
                </button>
                <div v-if="storageError" class="text-negative text-caption" style="margin-top: 8px" data-test="storage-error">{{ storageError }}</div>

                <template v-if="storageStatus && storageStatus.mode !== 'unbound'">
                  <div class="eyebrow" style="margin-top: 14px">Migrate data</div>
                  <div class="note" style="margin-top: 4px">
                    Copies every stored row into the target endpoint, then rebinds to it and saves it as the
                    configured database. The source keeps its own copy — an H2 target is a snapshot, even a backup.
                  </div>
                  <q-input v-model="migrateUrl" dense filled dark label="Target endpoint" placeholder="jdbc:postgresql://host:5432/db" style="margin-top: 8px" data-test="migrate-url" />
                  <div style="display: flex; gap: 8px; margin-top: 8px">
                    <q-input v-model="migrateUser" dense filled dark label="User" style="flex: 1" data-test="migrate-user" />
                    <q-input v-model="migratePassword" dense filled dark label="Password" type="password" style="flex: 1" data-test="migrate-password" />
                  </div>
                  <button class="cbtn cbtn--go" style="margin-top: 8px" :disabled="migrating" data-test="storage-migrate" @click="migrate">
                    <i class="material-icons">publish</i>{{ migrating ? 'Migrating…' : 'Migrate data' }}
                  </button>
                  <div v-if="migrateMessage" class="text-positive text-caption" style="margin-top: 8px" data-test="migrate-message">{{ migrateMessage }}</div>
                  <div v-if="migrateError" class="text-negative text-caption" style="margin-top: 8px" data-test="migrate-error">{{ migrateError }}</div>
                </template>
              </div>

              <div class="grp">
                <div class="grp__h">Price per step (USD)</div>
                <div v-for="m in priceModels" :key="m" class="kv">
                  <span>{{ m }}<span v-if="m === platformModel" style="color: var(--p-ink-4)"> · default</span></span>
                  <q-input
                    v-model="priceDraft[m]"
                    type="number"
                    dense
                    filled
                    dark
                    step="0.001"
                    min="0"
                    placeholder=""
                    :aria-label="`Price per step for ${m}`"
                    style="width: 116px"
                  />
                </div>
                <div v-if="!priceModels.length" class="note">No model catalog to price — the platform reported none.</div>
                <div class="note" style="margin-top: 8px">
                  An empty box means the model is unpriced, and a run on an unpriced model shows no money at all.
                </div>
                <div class="note" style="margin-top: 6px">
                  Prices apply to runs as the studio attributes them today — every listed run carries this boot’s
                  default model, so an explicit per-run model is costed at the default until trace records carry it.
                </div>
                <button class="cbtn cbtn--go" style="margin-top: 8px" :disabled="savingPrices" @click="savePriceRows">
                  <i class="material-icons">save</i>{{ savingPrices ? 'Saving…' : 'Save prices' }}
                </button>
              </div>
            </template>

            <template v-else>
              <div class="grp">
                <div class="grp__h">Trust tier</div>
                <div
                  v-for="t in TRUST_TIERS"
                  :key="t.id"
                  class="entry"
                  role="button"
                  tabindex="0"
                  :aria-pressed="t.id === state.trustTier"
                  @click="state.trustTier = t.id"
                  @keydown.enter="state.trustTier = t.id"
                  @keydown.space.prevent="state.trustTier = t.id"
                >
                  <span class="entry__sw" :style="{ background: t.id === state.trustTier ? 'var(--p-accent-soft)' : 'var(--p-surface-4)', color: t.id === state.trustTier ? 'var(--p-accent)' : 'var(--p-ink-3)' }">
                    <i class="material-icons">{{ t.id === state.trustTier ? 'lock_open' : 'shield' }}</i>
                  </span>
                  <span class="entry__t"><b>{{ t.id }}</b><span>{{ t.groups }} — {{ t.note }}</span></span>
                </div>
              </div>
              <div class="grp">
                <div class="grp__h">Skills loaded</div>
                <div
                  v-for="s in skills"
                  :key="s.name"
                  class="entry"
                  role="button"
                  tabindex="0"
                  @click="focusNode('skill:' + s.name)"
                  @keydown.enter="focusNode('skill:' + s.name)"
                  @keydown.space.prevent="focusNode('skill:' + s.name)"
                >
                  <span class="entry__sw" :style="{ background: 'color-mix(in srgb, var(--k-skill) 18%, transparent)', color: 'var(--k-skill)' }">
                    <i class="material-icons">menu_book</i>
                  </span>
                  <span class="entry__t"><b>{{ s.name }}</b><span>{{ s.description || 'published skill' }} · {{ s.scripts }} scripts</span></span>
                </div>
                <div v-if="!skills.length" class="note">No published skills to list.</div>
              </div>
            </template>
          </div>

          <div class="panel__f">
            <div class="kv"><span>graph</span><b>{{ nodes.length }} nodes · {{ edges.length }} links</b></div>
          </div>
        </div>
      </transition>

      <!-- icon rail: the panel's owner, always one click away -->
      <div v-if="state.view === 'canvas'" class="rail">
        <button v-for="r in RAIL" :key="r[0]" class="rail__b" :data-on="state.rail === r[0] && state.panelOpen ? '1' : '0'" @click="pickRail(r[0])">
          <i class="material-icons">{{ r[1] }}</i>
          <q-tooltip anchor="center right" self="center left" :offset="[10, 0]">{{ r[2] }}</q-tooltip>
        </button>
        <span class="rail__sep rail__sep--strong"></span>
        <div class="rail__foot">
          <button
            class="rail__b"
            aria-label="Build — author an agent spec or a skill"
            :data-on="route.name === 'author' ? '1' : '0'"
            @click="router.push('/author')"
          ><i class="material-icons">build</i><q-tooltip>Build — author an agent spec or a skill</q-tooltip></button>
          <!-- The fourth rail panel: the studio's settings — model layer, storage, prices. Same
               panel mechanism as the three above, so the entry is a normal rail button — enabled,
               and in the tab order. -->
          <button
            class="rail__b"
            aria-label="Settings"
            :data-on="state.rail === 'settings' && state.panelOpen ? '1' : '0'"
            @click="pickRail('settings')"
          ><i class="material-icons">tune</i><q-tooltip>Settings</q-tooltip></button>
        </div>
      </div>

      <RunQueuePopover :open="queueOpen" @drop="drop" />

      <simplified-panel v-show="state.view === 'app'" @run="start" />

      <!-- The pane a deep link asked for, floated over the canvas. Absent from the DOM on the
           canvas routes, so `/` stays the canvas view. -->
      <pane-surface />
    </div>

    <footer class="shell__foot">
      <span class="fmono"><span class="ledot" :class="state.running ? 'ledot--run' : 'ledot--go'"></span>{{ state.model || state.modelRole || platformModel || '—' }} · {{ state.endpoint }}</span>
      <span class="fmono">{{ state.running ? state.progress.pct + '% · ' + state.progress.node : 'idle' }}</span>
      <span class="fmono">queue {{ state.queue.length }}</span>
      <span class="fright">
        <span class="fmono">{{ state.trustTier }} tier</span>
        <span class="fmono">{{ nodes.length }} nodes · {{ edges.length }} links</span>
        <span class="fhere">{{ state.view === 'canvas' ? 'Canvas' : state.view === 'app' ? 'Simplified' : state.view === 'splash' ? 'Starting…' : 'Get started' }}</span>
      </span>
    </footer>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useTemplateRef, watch } from 'vue'
import { useQuasar } from 'quasar'
import { useRoute, useRouter } from 'vue-router'
import { getStorageSettings, getStorageStatus, migrateStorage, saveStorageSettings } from './api/client'
import type { StorageStatus } from './api/types'
import FileToolbar from './components/FileToolbar.vue'
import FlowCanvas from './components/FlowCanvas.vue'
import PaneSurface from './components/PaneSurface.vue'
import RunQueuePopover from './components/RunQueuePopover.vue'
import ShortcutsMenu from './components/ShortcutsMenu.vue'
import SplashScreen from './components/SplashScreen.vue'
import WelcomeScreen from './components/WelcomeScreen.vue'
import SimplifiedPanel from './components/SimplifiedPanel.vue'
import { goals, liveError, loadCatalog, loadPrices, loadSkills, loadStatus, specNames, platformModel, prices, runGoal, savePrices, simulateSpec, skills, sourceUri } from './composables/useStudioData'
import { useModelCatalog } from './composables/useModelCatalog'
import { openStoredAgentSpec, type Report } from './composables/useSpecFiles'
import { installedGraph, loadedSpec } from './workspace/graph'
import { isTypingTarget } from './workspace/keys'
import { moneyText, runMeta } from './workspace/format'
import { KIND_COLOR, MODEL_ROLES, NODE_GLYPH, PLANNER_TYPES, TRUST_TIERS } from './workspace/model'
import {
  edges,
  nodes,
  plannerValue,
  setPlanner,
  state,
} from './composables/useWorkspace'
import type { EmbabelSmithNode, Kind, QueueItem, Run } from './workspace/model'

const RAIL: Array<['spec' | 'runs' | 'model', string, string]> = [
  ['spec', 'account_tree', 'This spec'],
  ['runs', 'history', 'Run history'],
  ['model', 'memory', 'Trust and skills'],
]
const PANEL_TITLE = { spec: 'Loaded spec', runs: 'Run history', model: 'Trust & skills', settings: 'Settings' } as const

const $q = useQuasar()
const route = useRoute()
const router = useRouter()
const search = ref('')
const queueOpen = ref(false)
const canvasRef = useTemplateRef<{ focus: (id: string) => void }>('canvas')

/** The settings rail's planner mirrors the selected agent's declared planner — the same field the
 * canvas inspector and the run panel edit — so a spec carries a single planner choice. */
const planner = computed(() => plannerValue())

// ---- Settings rail: what a step costs, per model ---------------------------
const { models: catalogModels } = useModelCatalog()

/** Every model the platform can run, plus the default it falls back to when a trace names none. */
const priceModels = computed<string[]>(() => {
  const names = new Set(catalogModels.value)
  if (platformModel.value) names.add(platformModel.value)
  return [...names].sort()
})

/** The form, as text: an empty box means an unpriced model, which is not the same as priced at 0. */
const priceDraft = ref<Record<string, string>>({})
const savingPrices = ref(false)

// Opening the panel shows the backend's prices, not whatever the last edit left in the boxes, so the
// draft is rebuilt from the loaded map every time that map changes (boot, panel open, save).
watch(
  prices,
  (loaded) => {
    priceDraft.value = Object.fromEntries(Object.entries(loaded).map(([model, price]) => [model, String(price)]))
  },
  { immediate: true },
)

/**
 * The map the boxes describe: a blank box drops the model from it, a number prices the model. The PUT
 * replaces the whole map, so a price held for a model this panel does not list is carried over.
 */
async function savePriceRows(): Promise<void> {
  const next: Record<string, number> = {}
  for (const [model, price] of Object.entries(prices.value)) if (!priceModels.value.includes(model)) next[model] = price
  for (const model of priceModels.value) {
    const raw = (priceDraft.value[model] ?? '').trim()
    if (!raw) continue
    const price = Number(raw)
    if (!Number.isFinite(price) || price < 0) {
      $q.notify({ type: 'warning', message: 'Not a price', caption: `${model}: enter a dollar amount or leave the box empty`, timeout: 4000 })
      return
    }
    next[model] = price
  }
  savingPrices.value = true
  try {
    await savePrices(next)
    $q.notify({ type: 'positive', message: 'Prices saved', caption: `${Object.keys(next).length} model(s) priced`, timeout: 3000 })
  } catch (e) {
    $q.notify({ type: 'negative', message: 'Could not save prices', caption: e instanceof Error ? e.message : String(e), timeout: 4000 })
  } finally {
    savingPrices.value = false
  }
}

// ---- Settings rail: storage (spec database + trace backend) ----------------
const TRACE_BACKENDS = [
  { label: 'JSONL file (default)', value: 'jsonl' },
  { label: 'Postgres — same as specs', value: 'postgres-same' },
  { label: 'Postgres — separate database', value: 'postgres-separate' },
]

const dbUrl = ref('')
const dbUser = ref('')
const dbPassword = ref('')
const traceType = ref('jsonl')
const traceUrl = ref('')
const traceUser = ref('')
const tracePassword = ref('')
const savingStorage = ref(false)
const storageError = ref<string | null>(null)

async function loadStorage(): Promise<void> {
  try {
    const s = await getStorageSettings()
    dbUrl.value = s.specDb.url ?? ''
    dbUser.value = s.specDb.user ?? ''
    // The password is never echoed back: a blank box means "unchanged", so a save without
    // retyping it keeps the stored one instead of wiping it.
    dbPassword.value = ''
    traceType.value = s.trace.type || 'jsonl'
    traceUrl.value = s.trace.url ?? ''
    traceUser.value = s.trace.user ?? ''
    tracePassword.value = ''
    storageError.value = null
  } catch {
    // Settings not readable; the form stays empty.
  }
}

async function saveStorage(): Promise<void> {
  if (dbUrl.value.trim() === '') {
    storageError.value = 'A JDBC endpoint is required.'
    return
  }
  savingStorage.value = true
  storageError.value = null
  try {
    const res = await saveStorageSettings({
      url: dbUrl.value.trim(),
      user: dbUser.value.trim(),
      password: dbPassword.value,
      traceType: traceType.value,
      traceUrl: traceType.value === 'postgres-separate' ? traceUrl.value.trim() : undefined,
      traceUser: traceType.value === 'postgres-separate' ? traceUser.value.trim() : undefined,
      tracePassword: traceType.value === 'postgres-separate' ? tracePassword.value : undefined,
    })
    if (!res.ok) {
      storageError.value = res.error ?? 'The studio kept its previous settings.'
      return
    }
    $q.notify({ type: 'positive', message: 'Storage saved', timeout: 3000 })
    void loadStorageStatus()
  } catch (e) {
    storageError.value = e instanceof Error ? e.message : String(e)
  } finally {
    savingStorage.value = false
  }
}

// ---- Settings rail: storage status and migration ---------------------------
const storageStatus = ref<StorageStatus | null>(null)
const migrateUrl = ref('')
const migrateUser = ref('')
const migratePassword = ref('')
const migrating = ref(false)
const migrateError = ref<string | null>(null)
const migrateMessage = ref<string | null>(null)

async function loadStorageStatus(): Promise<void> {
  try {
    storageStatus.value = await getStorageStatus()
  } catch {
    // Status not readable; the banner keeps its last known state.
  }
}

function openSettingsRail(): void {
  state.rail = 'settings'
  state.panelOpen = true
  void loadPrices()
  void loadStorage()
  void loadStorageStatus()
}

async function migrate(): Promise<void> {
  if (migrateUrl.value.trim() === '') {
    migrateError.value = 'A target JDBC endpoint is required.'
    return
  }
  migrating.value = true
  migrateError.value = null
  migrateMessage.value = null
  try {
    const res = await migrateStorage({ url: migrateUrl.value.trim(), user: migrateUser.value.trim(), password: migratePassword.value })
    if (!res.ok) {
      migrateError.value = res.error ?? 'The migration was refused; the previous database stays in effect.'
      return
    }
    migrateMessage.value = res.message ?? 'Migration complete.'
    $q.notify({ type: 'positive', message: 'Storage migrated', timeout: 3000 })
    await loadStorageStatus()
    await loadStorage()
  } catch (e) {
    migrateError.value = e instanceof Error ? e.message : String(e)
  } finally {
    migrating.value = false
  }
}

interface Entry {
  id: string
  kind: Kind
  title: string
  note: string
}

/** The installed graph's nodes once a spec is loaded, else the canvas's — the panel's source. */
const graphNodes = computed(() => installedGraph.value?.nodes ?? nodes.value)

const canvasAgents = computed(() =>
  graphNodes.value
    .filter((n) => n.data.kind === 'agent')
    .map((n) => ({ title: n.data.title, desc: n.data.desc }))
    .sort((a, b) => a.title.localeCompare(b.title)),
)

/** A type's note: the step that produces it when the graph names one, else the spec's own description. */
function typeNote(n: EmbabelSmithNode): string {
  const producer = n.data.meta.find(([k]) => k === 'produced by')?.[1]
  return producer && producer !== '—' ? `produced by ${producer}` : n.data.desc
}

const groups = computed(() => {
  const q = search.value.trim().toLowerCase()
  const keep = (e: Entry) => !q || e.title.toLowerCase().includes(q) || e.note.toLowerCase().includes(q)
  const raw: Array<{ title: string; items: Entry[] }> = [
    { title: 'Agents', items: canvasAgents.value.map((a) => ({ id: `agent:${a.title}`, kind: 'agent' as Kind, title: a.title, note: a.desc })) },
    {
      title: 'Steps',
      items: nodes.value
        .filter((n) => n.data.kind === 'step')
        .map((n) => ({ id: n.id, kind: 'step' as Kind, title: n.data.title, note: `${n.data.meta[0][1]} → ${n.data.meta[1][1]}` })),
    },
    {
      title: 'Skills',
      items: skills.value.map((s) => ({
        id: `skill:${s.name}`,
        kind: 'skill' as Kind,
        title: s.name,
        note: `${s.scripts} scripts`,
      })),
    },
    {
      title: 'Domain types',
      items: graphNodes.value
        .filter((n) => n.data.kind === 'type' || n.data.kind === 'entry')
        .map((n) => ({ id: n.id, kind: n.data.kind as Kind, title: n.data.title, note: typeNote(n) }))
        .sort((a, b) => a.title.localeCompare(b.title)),
    },
  ]
  return raw.map((g) => ({ ...g, items: g.items.filter(keep) })).filter((g) => g.items.length)
})

/** The shell's voice for a file report — what the toolbar says out loud, the selector and boot say too. */
function report(r: Report): void {
  $q.notify({ type: r.tone, message: r.message, caption: r.caption, timeout: 6000 })
}

/** The header's spec picker asks for a spec to work on, so the press lands on the canvas holding it. */
function selectSpec(spec: string): void {
  state.spec = spec
  state.view = 'canvas'
  void openStoredAgentSpec(spec).then(report)
}

onMounted(async () => {
  // Prices load with the rest of the boot data: the run list arrives from loadRuns and prices itself
  // against this map, so a run rendered before the settings panel was ever opened still shows a cost.
  // The storage status rides along so the fallback banner is up before the first screen renders.
  await Promise.all([loadStatus(), loadSkills(), loadCatalog(), loadPrices(), loadStorageStatus()])
})

function showView(view: 'canvas' | 'app'): void {
  state.view = view
}

function pickRail(rail: 'spec' | 'runs' | 'model' | 'settings'): void {
  if (state.rail === rail && state.panelOpen) state.panelOpen = false
  else {
    state.rail = rail
    state.panelOpen = true
    // Opening the panel re-reads what it shows — prices in case another tab changed them, storage
    // so the form holds what the backend holds rather than a stale draft, the status so the
    // migration subsection reflects what is bound right now.
    if (rail === 'settings') {
      void loadPrices()
      void loadStorage()
      void loadStorageStatus()
    }
  }
}

function pick(entry: Entry): void {
  if (entry.kind === 'agent') state.agent = entry.title
  focusNode(entry.id)
}

/** The drag carries the node id; the canvas turns the drop point into graph coordinates. */
function onDragStart(event: DragEvent, id: string): void {
  state.draggingType = id
  event.dataTransfer?.setData('application/x-embabel-smith-node', id)
  if (event.dataTransfer) event.dataTransfer.effectAllowed = 'copy'
}

function focusNode(id: string): void {
  canvasRef.value?.focus(id)
}

function pickAgent(agent: string): void {
  state.agent = agent
  focusNode(`agent:${agent}`)
}

function pickRun(id: string): void {
  state.activeRun = id
  const run = state.runs.find((r) => r.id === id) as Run | undefined
  if (run) focusNode(`agent:${run.agent.split('/')[1]}`)
}

async function start(source = 'canvas'): Promise<void> {
  const spec = loadedSpec.value
  const goal = goals.value[0]
  const viaSource = !spec && !!sourceUri.value && !!goal
  if (!spec && !viaSource) {
    $q.notify({ type: 'negative', message: 'Nothing to run', caption: liveError.value ?? 'No stored spec and no configured source', timeout: 4000 })
    return
  }
  const agent = spec ? spec.goal.name : goal ?? ''
  state.queue.push({ id: 'q' + Date.now().toString(36), agent, request: state.request, source })
  queueOpen.value = true
  // A run already in flight owns the queue, so this press only adds to it — that is what makes the
  // Queue button worth having while a run is going.
  if (state.running) return
  state.running = true
  state.progress = { ...state.progress, node: 'running' }
  let item: QueueItem | undefined = state.queue[0]
  try {
    while (item) {
      const out = spec
        ? await simulateSpec(spec, item.request, item)
        : await runGoal({ source: sourceUri.value, goal: item.agent, input: item.request, planner: state.planner, trustTier: state.trustTier, model: state.model, role: state.modelRole }, item)
      state.progress = { ...state.progress, pct: 100, node: out.verdict === 'pass' ? 'goal reached' : 'stopped' }
      $q.notify({
        type: out.verdict === 'pass' ? 'positive' : 'negative',
        message: out.verdict === 'pass' ? 'Goal reached' : 'Run stopped',
        caption: out.steps.length ? `${out.steps.join(' → ')} · ${out.ms} ms` : `${out.ms} ms`,
        timeout: 3000,
      })
      // Cancelling the head is the queue saying stop. The request already sent cannot be taken back,
      // so what the queue can still honour is not starting the next one, and the rest stays on screen.
      if (state.cancel) {
        state.cancel = false
        break
      }
      item = state.queue[0]
    }
  } catch (e) {
    $q.notify({ type: 'negative', message: 'Run failed', caption: e instanceof Error ? e.message : String(e), timeout: 4000 })
  } finally {
    state.running = false
    state.progress = { ...state.progress, node: 'idle' }
  }
}

function drop(id: string): void {
  if (state.queue[0]?.id === id) state.cancel = true
  else state.queue = state.queue.filter((q) => q.id !== id)
}

/**
 * The R the shortcuts menu advertises, bound to the same start() the Run buttons call. The guards
 * follow the canvas's own f/p rule — a letter typed into a field is text, not a shortcut — and add
 * the modifiers a browser already owns and a run already in flight, so one press starts one run.
 */
function onRunKey(event: KeyboardEvent): void {
  if (event.key !== 'r' && event.key !== 'R') return
  if (isTypingTarget(event.target)) return
  if (event.ctrlKey || event.metaKey || event.altKey) return
  if (state.running) return
  void start('key')
}

onMounted(() => window.addEventListener('keydown', onRunKey))
onBeforeUnmount(() => window.removeEventListener('keydown', onRunKey))

watch(
  () => state.view,
  () => {
    queueOpen.value = false
  },
)
</script>
