<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The control room: the POC's panel folded into the workspace — fleet tiles, the Kiali-style
  topology with its drill-downs, the alarm queue mixing the served failure signals with the
  suspicions derived from served run and transition data, and the reachability strip. It
  reads what the shell already polls plus the runs, signals, flows and transitions the
  control room adds while it is the active view, and it adds no route: every number comes
  from the endpoints admin-server already serves. A goal opens as the step-plan canvas;
  Escape or the back link returns to the map.
-->
<template>
  <section class="cr-view" data-test="control-room-view">
    <div class="cr-tiles" data-test="control-tiles">
      <div class="cr-tile">
        <div class="cr-tile__v">{{ metrics?.tiles.eventsPerMinute ?? '—' }}</div>
        <div class="cr-tile__k">events / min</div>
      </div>
      <div class="cr-tile">
        <div class="cr-tile__v">{{ metrics?.tiles.activeRuns ?? '—' }}</div>
        <div class="cr-tile__k">active runs</div>
      </div>
      <div class="cr-tile">
        <div class="cr-tile__v">
          {{ metrics ? `${metrics.tiles.runtimesUp} / ${metrics.tiles.runtimesTotal}` : '—' }}
        </div>
        <div class="cr-tile__k">runtimes up</div>
      </div>
      <div class="cr-tile">
        <div class="cr-tile__v">{{ metrics?.tiles.failedLastHour ?? '—' }}</div>
        <div class="cr-tile__k">failed · 1h</div>
      </div>
    </div>

    <section class="cr-panel cr-mainpanel" :style="mainStyle" data-test="main-panel">
      <template v-if="!goalView">
      <h2 class="cr-panel__h">Topology · runtimes × goals</h2>
      <div class="cr-layout" :class="{ 'cr-layout--open': detailOpen }" :style="layoutStyle">
      <ControlRoomTopology
        v-if="dashboard && dashboard.agents.length > 0"
        :agents="dashboard.agents"
        :runtimes="runtimes"
        :selected="selected"
        :active-agent="agentDetail"
        @select="selectNode"
        @open-agent="openAgent"
        @open-goal="openGoal"
        @clear="clearSelection"
      />
      <div v-else class="cr-empty" data-test="control-topology-empty">
        {{ stale ? 'the feed is degraded — no agent graph' : 'the dashboard carries no agents' }}
      </div>
      <aside v-if="detailOpen" class="cr-detail" data-test="control-detail">
        <div class="cr-resize cr-resize--col" data-test="detail-resize" @mousedown="beginResize($event, 'detail')"></div>
        <template v-if="agentDetail">
          <button class="backbtn" data-test="agent-back" @click="closeAgent">← back</button>
          <div class="cr-detail__head">
            <span class="cr-detail__kind">AGENT</span>
            <button class="cr-detail__close" data-test="detail-close" title="clear the selection" @click="clearSelection">✕</button>
          </div>
          <div class="cr-detail__name">{{ agentDetail.goal }}</div>
          <div class="cr-detail__line">
            executed by <b>{{ agentDetail.runtime }}</b>
          </div>
          <div class="cr-detail__line">
            {{ agentDetail.reachable ? 'reachable' : 'unreachable' }}
            <template v-if="agentDetail.platform"> · {{ agentDetail.platform }}</template>
          </div>

          <div class="cr-sec">Last run</div>
          <div v-if="agentFlowLoading" class="cr-detail__line">reading the plan…</div>
          <template v-else-if="agentFlow">
            <div class="cr-detail__line">
              {{ agentFlow.runId }} · {{ agentFlow.status }} ·
              {{ agentFlow.steps.filter((step) => step.state === 'completed').length }}/{{ agentFlow.steps.length }}
              steps
            </div>
            <div
              v-for="(step, index) in agentFlow.steps"
              :key="index"
              class="cr-steprow"
              :class="'cr-steprow--' + step.state"
              data-test="agent-step"
            >
              <span class="cr-steprow__st">{{ step.state }}</span>
              <span class="cr-steprow__nm">{{ step.name }}</span>
            </div>
          </template>
          <div v-else class="cr-detail__line">no run recorded</div>

          <template v-if="agentInventory">
            <div class="cr-sec">Actions</div>
            <div class="cr-chips"><span v-for="action in agentInventory.actions" :key="action" class="chip chip--actions">{{ action }}</span></div>
            <div class="cr-sec">Tool groups</div>
            <div class="cr-chips"><span v-for="group in agentInventory.toolGroups" :key="group" class="chip chip--toolGroups">{{ group }}</span></div>
            <div class="cr-sec">Skills</div>
            <div class="cr-chips"><span v-for="skill in agentInventory.skills" :key="skill" class="chip">{{ skill }}</span></div>
            <div class="cr-sec">Models · {{ agentInventory.models.length }}</div>
            <div class="cr-chips cr-chips--scroll"><span v-for="model in agentInventory.models" :key="model" class="chip chip--models">{{ model }}</span></div>
          </template>
        </template>

        <template v-else-if="selected">
          <div class="cr-detail__head">
            <span class="cr-detail__kind">RUNTIME</span>
            <button class="cr-detail__close" data-test="detail-close" title="clear the selection" @click="clearSelection">✕</button>
          </div>
          <div class="cr-detail__name">{{ selected.id }}</div>
          <div class="cr-detail__line">
            {{ runtimeEntry == null ? 'not in the registry'
              : runtimeEntry.reachable == null ? 'probing…'
                : runtimeEntry.reachable ? 'reachable · probed ' + formatAgo(runtimeEntry.probedAt) : 'unreachable' }}
          </div>
          <div class="cr-detail__row"><span class="cr-detail__k">url</span><span class="cr-detail__v">{{ runtimeEntry?.url ?? '—' }}</span></div>
          <div class="cr-detail__row"><span class="cr-detail__k">goals served</span><span class="cr-detail__v">{{ servedAgents.length }}</span></div>
          <div class="cr-detail__row"><span class="cr-detail__k">runs in flight</span><span class="cr-detail__v">{{ sumOf('running') }}</span></div>
          <div class="cr-detail__row"><span class="cr-detail__k">completed</span><span class="cr-detail__v">{{ sumOf('completed') }}</span></div>
          <div class="cr-detail__row"><span class="cr-detail__k">failed</span><span class="cr-detail__v">{{ sumOf('failed') }}</span></div>
          <div class="cr-sec">Serves · click to inspect the agent</div>
          <button
            v-for="agent in servedAgents"
            :key="agent.goal"
            type="button"
            class="cr-conn"
            data-test="control-conn"
            :data-goal="agent.goal"
            @click="openAgent(selected.id, agent.goal)"
          >
            <span class="cr-conn__n">{{ agent.goal }}</span>
            <span class="cr-conn__c">{{ agent.running }} run · {{ agent.completed }} done · {{ agent.failed }} fail</span>
          </button>
        </template>
      </aside>
      </div>
      </template>
      <template v-else>
      <ControlRoomGoalCanvas
        :goal="goalView"
        :providers="goalProviders"
        :runtimes="runtimes"
        :flows="goalFlows"
        @close="closeGoal"
      />
      <div v-if="goalDegraded" class="cr-degraded" data-test="goal-degraded">
        partially degraded — a provider's plan could not be read
      </div>
      </template>
      <div class="cr-resize cr-resize--row" data-test="main-resize" title="drag to resize" @mousedown="beginResize($event, 'main')"></div>
    </section>

    <div class="cr-main" :style="mainRowStyle">
      <section class="cr-panel cr-alarmpanel">
        <h2 class="cr-panel__h">
          Alarm queue
          <span class="cr-panel__note">served failures + suspicions derived from served data</span>
          <span v-if="degraded" class="cr-degraded cr-degraded--inline" data-test="control-degraded">
            degraded — a feed stage failed this poll
          </span>
        </h2>
        <div class="cr-alarms" data-test="control-alarms">
          <div
            v-for="(alarm, index) in alarms"
            :key="index"
            class="cr-alarm"
            data-test="control-alarm"
            :data-kind="alarm.kind"
          >
            <span class="cr-sev" :class="'cr-sev--' + alarm.severity">{{ alarm.severity }}</span>
            <span class="cr-alarm__d">{{ alarm.kind }} — {{ alarm.detail }}</span>
            <span class="cr-alarm__m">{{ [alarm.runtime, alarm.runId].filter(Boolean).join(' · ') }}</span>
          </div>
          <div v-if="alarms.length === 0" class="cr-empty">no alarms</div>
        </div>
        <div class="cr-resize cr-resize--col cr-resize--split" data-test="split-resize" @mousedown="beginResize($event, 'split')"></div>
      </section>

      <section class="cr-panel">
        <h2 class="cr-panel__h">Fleet</h2>
        <div class="cr-strip" data-test="control-strip">
          <div v-for="entry in runtimes" :key="entry.identity" class="cr-rtrow" data-test="control-rtrow">
            <span class="dot" :class="entry.reachable == null ? 'dot--unknown' : entry.reachable ? 'dot--up' : 'dot--down'"></span>
            <span class="cr-rtrow__id">{{ entry.identity }}</span>
            <span class="cr-rtrow__u">{{ shortUrl(entry.url ?? '') }} · {{ formatAgo(entry.probedAt) }}</span>
          </div>
          <div v-if="runtimes.length === 0" class="cr-empty">no runtimes registered</div>
        </div>
      </section>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

import ControlRoomGoalCanvas from '../components/ControlRoomGoalCanvas.vue'
import ControlRoomTopology from '../components/ControlRoomTopology.vue'
import * as api from '../api/client'
import { formatAgo, shortUrl } from '../format'
import { deriveAlarms } from '../controlRoom'
import type {
  AgentView,
  DashboardView,
  FleetRun,
  FleetSignal,
  MetricsView,
  ReachabilityTransition,
  RunFlowView,
  RuntimeEntry,
  RuntimeInventory,
} from '../api/types'

const props = defineProps<{
  runtimes: RuntimeEntry[]
  dashboard: DashboardView | null
  metrics: MetricsView | null
  runs: FleetRun[]
  signals: FleetSignal[]
  flows: Record<string, RunFlowView>
  transitions: Record<string, ReachabilityTransition[]>
  degraded: boolean
  stale: boolean
}>()

const alarms = computed(() =>
  deriveAlarms({
    signals: props.signals,
    runs: props.runs,
    runtimeIdentities: props.runtimes.map((entry) => entry.identity),
    flowFor: (runtime, runId) => props.flows[runtime + '/' + runId] ?? null,
    transitionsFor: (identity) => props.transitions[identity] ?? null,
  }),
)

const selected = ref<{ kind: 'rt'; id: string } | null>(null)
const agentDetail = ref<(AgentView & { platform: string | null }) | null>(null)
const agentFlow = ref<RunFlowView | null>(null)
const agentFlowLoading = ref(false)
let detailToken = 0

const goalView = ref<string | null>(null)
const goalFlows = ref<Record<string, RunFlowView>>({})
const goalDegraded = ref(false)
let goalToken = 0

const detailOpen = computed(() => agentDetail.value != null || selected.value != null)

// The drag-resize state: each ref stays null until its handle is dragged, so the panels
// keep their filled defaults until the user takes one over.
const mainH = ref<number | null>(null)
const splitW = ref<number | null>(null)
const detailW = ref<number | null>(null)

const mainStyle = computed(() =>
  mainH.value != null ? { height: `${mainH.value}px`, flex: 'none' } : undefined)
const mainRowStyle = computed(() =>
  splitW.value != null ? { gridTemplateColumns: `${splitW.value}px 1fr` } : undefined)
const layoutStyle = computed(() =>
  detailOpen.value && detailW.value != null
    ? { gridTemplateColumns: `1fr ${detailW.value}px` }
    : undefined)

function beginResize(event: MouseEvent, kind: 'main' | 'split' | 'detail'): void {
  const panel = (event.currentTarget as HTMLElement)
    .closest(kind === 'main' ? '.cr-mainpanel' : kind === 'split' ? '.cr-panel' : '.cr-detail')
  if (!(panel instanceof HTMLElement)) return
  const rect = panel.getBoundingClientRect()
  const startX = event.clientX
  const startY = event.clientY
  const move = (e: MouseEvent): void => {
    if (kind === 'main') mainH.value = clamp(rect.height + e.clientY - startY, 240, window.innerHeight - 320)
    else if (kind === 'split') splitW.value = clamp(rect.width + e.clientX - startX, 260, window.innerWidth - 420)
    else detailW.value = clamp(rect.width - (e.clientX - startX), 240, 640)
  }
  const up = (): void => {
    window.removeEventListener('mousemove', move)
    window.removeEventListener('mouseup', up)
    document.body.style.userSelect = ''
  }
  window.addEventListener('mousemove', move)
  window.addEventListener('mouseup', up)
  document.body.style.userSelect = 'none'
  event.preventDefault()
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value))
}

const goalProviders = computed<AgentView[]>(() => {
  if (goalView.value == null || props.dashboard == null) return []
  return props.dashboard.agents.filter((agent) => agent.goal === goalView.value)
})

const runtimeEntry = computed(() =>
  selected.value
    ? props.runtimes.find((entry) => entry.identity === selected.value?.id) ?? null
    : null,
)

const servedAgents = computed<AgentView[]>(() =>
  selected.value ? props.dashboard?.agents.filter((agent) => agent.runtime === selected.value?.id) ?? [] : [],
)

const agentInventory = computed<RuntimeInventory | null>(() => {
  if (agentDetail.value == null) return null
  const entry = props.runtimes.find((candidate) => candidate.identity === agentDetail.value?.runtime)
  return entry?.inventory ?? null
})

function sumOf(field: 'running' | 'completed' | 'failed'): number {
  return servedAgents.value.reduce((sum, agent) => sum + agent[field], 0)
}

function selectNode(kind: 'rt', id: string): void {
  agentDetail.value = null
  detailToken++
  selected.value = selected.value?.id === id ? null : { kind, id }
}

// The POC's Escape ladder: the goal canvas closes first, then the standing selection.
function onKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Escape') return
  if (goalView.value != null) closeGoal()
  else clearSelection()
}

function clearSelection(): void {
  agentDetail.value = null
  detailToken++
  selected.value = null
}

onMounted(() => document.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => document.removeEventListener('keydown', onKeydown))

async function openAgent(runtime: string, goal: string): Promise<void> {
  // The standing selection stays: the agent's back link returns to it, as in the POC.
  const agent = props.dashboard?.agents.find((entry) => entry.runtime === runtime && entry.goal === goal)
  const entry = props.runtimes.find((candidate) => candidate.identity === runtime)
  agentDetail.value = { ...(agent ?? { runtime, goal, reachable: null, running: 0, completed: 0, failed: 0, lastRunAt: null, lastRunId: null }), platform: entry?.inventory?.name ?? null }
  agentFlow.value = null
  const token = ++detailToken
  if (!agent?.lastRunId) {
    agentFlowLoading.value = false
    return
  }
  agentFlowLoading.value = true
  try {
    const flow = await api.flowFor(runtime, agent.lastRunId)
    if (token === detailToken) agentFlow.value = flow
  }
  catch {
    if (token === detailToken) agentFlow.value = null
  }
  finally {
    if (token === detailToken) agentFlowLoading.value = false
  }
}

function closeAgent(): void {
  agentDetail.value = null
  detailToken++
}

async function openGoal(goal: string): Promise<void> {
  goalView.value = goal
  agentDetail.value = null
  selected.value = null
  const token = ++goalToken
  goalFlows.value = {}
  goalDegraded.value = false
  const providers = goalProviders.value
  const runnable = providers.filter((provider): provider is AgentView & { lastRunId: string } =>
    provider.lastRunId != null)
  const results = await Promise.allSettled(
    runnable.map(async (provider) =>
      [provider.runtime, await api.flowFor(provider.runtime, provider.lastRunId)] as const),
  )
  if (token !== goalToken) return
  const flows: Record<string, RunFlowView> = {}
  let degraded = false
  for (const result of results) {
    if (result.status === 'fulfilled') {
      flows[result.value[0]] = result.value[1]
    }
    else {
      degraded = true
    }
  }
  goalFlows.value = flows
  goalDegraded.value = degraded
}

function closeGoal(): void {
  goalView.value = null
  goalToken++
}
</script>
