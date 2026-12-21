<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The admin surface: a topbar carrying the fleet's live reading, a tab bar switching the
  workspace between the overview, the agents table, the fleet-wide runs table, the registry
  and the metrics, and — when a run is picked — the run's detail as a drill-in under the runs
  tab. Read-only throughout — the surface never changes a runtime's state.
-->
<template>
  <div class="app">
    <header class="topbar" data-test="topbar">
      <div class="topbar__brand">
        <span class="topbar__name">Embabel Smith</span>
        <span class="topbar__surface">Admin</span>
      </div>
      <div class="topbar__stats" data-test="topbar-stats">
        <span class="topbar__stat" data-test="stat-runtimes">
          <b>{{ dashboard ? `${dashboard.runtimesUp}/${dashboard.runtimesTotal}` : '—' }}</b> runtimes up
        </span>
        <span class="topbar__stat" data-test="stat-active">
          <b>{{ dashboard?.activeRuns ?? 0 }}</b> active runs
        </span>
        <span class="topbar__stat" data-test="stat-events">
          <b>{{ metrics?.tiles.eventsPerMinute ?? 0 }}</b> events/min
        </span>
      </div>
      <div class="topbar__spacer" />
      <div v-if="dashboard" class="topbar__asof" data-test="topbar-asof">as of {{ formatTime(dashboard.asOf) }}</div>
    </header>

    <nav class="viewtabs" data-test="view-tabs">
      <button
        v-for="tab in TABS"
        :key="tab.id"
        class="viewtab"
        :class="{ 'viewtab--on': activeTab === tab.id }"
        data-test="view-tab"
        :data-tab="tab.id"
        @click="selectView(tab.id)"
      >
        {{ tab.label }}
      </button>
    </nav>

    <main class="view" :class="{ 'view--fill': view === 'run' }" data-test="view">
      <OverviewView
        v-if="view === 'overview'"
        :metrics="metrics"
        :runtimes="runtimes"
        :dashboard="dashboard"
        @open-fleet="selectView('fleet')"
      />
      <AgentsView
        v-else-if="view === 'agents'"
        :dashboard="dashboard"
        :runtimes="runtimes"
        @inspect="inspectAgent"
      />
      <RunsView
        v-else-if="view === 'runs'"
        :runs="fleetRuns"
        :runtimes="runtimes"
        :preset="runPreset"
        @open="openRun"
        @clear-preset="runPreset = null"
      />
      <RunDetailView
        v-else-if="view === 'run' && selectedRun"
        :flow="flow"
        @back="selectView('runs')"
      />
      <FleetView v-else-if="view === 'fleet'" :runtimes="runtimes" :dashboard="dashboard" @inspect="inspectAgent" />
      <FleetMetrics v-else-if="view === 'metrics'" :metrics="metrics" :tiles="false" />
      <div v-else class="view__hint" data-test="view-hint">Select a run to watch its flow</div>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

import FleetMetrics from './components/FleetMetrics.vue'
import AgentsView from './views/AgentsView.vue'
import FleetView from './views/FleetView.vue'
import OverviewView from './views/OverviewView.vue'
import RunDetailView from './views/RunDetailView.vue'
import RunsView from './views/RunsView.vue'
import * as api from './api/client'
import { formatTime } from './format'
import type {
  AgentView,
  DashboardView,
  FleetRun,
  MetricsView,
  RunFlowView,
  RuntimeEntry,
} from './api/types'

const TABS = [
  { id: 'overview', label: 'Overview' },
  { id: 'agents', label: 'Agents' },
  { id: 'runs', label: 'Runs' },
  { id: 'fleet', label: 'Fleet' },
  { id: 'metrics', label: 'Metrics' },
] as const

type ViewId = (typeof TABS)[number]['id']

// The run detail is a drill-in under the runs tab, not a tab of its own: picking a run from
// the runs table opens it with the runs tab lit and a back link home.

const view = ref<ViewId | 'run'>('overview')
const runtimes = ref<RuntimeEntry[]>([])
const dashboard = ref<DashboardView | null>(null)
const metrics = ref<MetricsView | null>(null)
const fleetRuns = ref<FleetRun[]>([])
const selectedRun = ref<{ identity: string; runId: string } | null>(null)
const flow = ref<RunFlowView | null>(null)
const runPreset = ref<{ runtime: string; goal: string } | null>(null)

const activeTab = computed<ViewId>(() => (view.value === 'run' ? 'runs' : view.value))

let pollTimer: number | undefined

async function refresh(): Promise<void> {
  // A failed poll keeps the last good view; the next tick tries again. The registry and the
  // dashboard land first — every view reads them, so a parallel first paint would flash the
  // empty states before any response arrives.
  await Promise.allSettled([loadRuntimes(), loadDashboard()])
  const tasks: Array<Promise<void>> = [loadMetrics()]
  if (view.value === 'runs') tasks.push(loadFleetRuns())
  if (view.value === 'run') tasks.push(loadFlow())
  await Promise.allSettled(tasks)
}

async function loadRuntimes(): Promise<void> {
  try {
    runtimes.value = await api.listRuntimes()
  } catch {
    // keep the last good view
  }
}

async function loadDashboard(): Promise<void> {
  try {
    dashboard.value = await api.dashboard()
  } catch {
    // keep the last good view
  }
}

async function loadMetrics(): Promise<void> {
  try {
    metrics.value = await api.metrics()
  } catch {
    // keep the last good view
  }
}

// The fleet-wide listing merges every runtime's board; one runtime failing to answer leaves
// the others' runs on the table.
async function loadFleetRuns(): Promise<void> {
  try {
    const boards = await Promise.allSettled(runtimes.value.map((runtime) => api.boardFor(runtime.identity)))
    const merged: FleetRun[] = []
    for (const board of boards) {
      if (board.status !== 'fulfilled') continue
      for (const run of board.value.runs) {
        merged.push({ ...run, runtime: board.value.runtime, pulled: board.value.pulled })
      }
    }
    fleetRuns.value = merged
  } catch {
    // keep the last good view
  }
}

async function loadFlow(): Promise<void> {
  const selected = selectedRun.value
  if (!selected) return
  try {
    flow.value = await api.flowFor(selected.identity, selected.runId)
  } catch {
    // keep the last good view
  }
}

function selectView(id: ViewId): void {
  view.value = id
  void refresh()
}

// Picking an agent presets the runs table with its runtime and goal.
function inspectAgent(agent: AgentView): void {
  runPreset.value = { runtime: agent.runtime, goal: agent.goal }
  selectView('runs')
}

function openRun(run: FleetRun): void {
  selectedRun.value = { identity: run.runtime, runId: run.runId }
  flow.value = null
  view.value = 'run'
  void refresh()
}

onMounted(() => {
  void refresh()
  pollTimer = window.setInterval(() => void refresh(), 2000)
})

onBeforeUnmount(() => {
  if (pollTimer !== undefined) window.clearInterval(pollTimer)
})
</script>
