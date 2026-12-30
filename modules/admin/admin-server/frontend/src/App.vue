<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The admin surface: a topbar carrying the fleet's live reading, a tab bar switching the
  workspace between the overview, the agents table, the fleet-wide runs table, the fleet's
  failure signals, the registry, the metrics and the control room — the POC's panel folded
  in as a view, reading the served endpoints and nothing else — and — when a run is picked —
  the run's detail as a drill-in under the runs tab, or a runtime's detail as a drill-in
  under the fleet tab. The view and the picks ride the hash, so a refresh keeps its place
  and a run or a runtime can be deep-linked; a failed poll marks the topbar stale, and a
  hidden tab polls nothing. Read-only throughout — the surface never changes a runtime's
  state. While the Control Room tab is lit the palette tokens are overridden in scope and
  the chrome fades into the POC's GitHub-dark ground, and back out on the return.
-->
<template>
  <div class="app" :class="{ 'app--control': activeTab === 'control' }">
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
      <span
        v-if="stale"
        class="topbar__stale"
        data-test="topbar-stale"
        role="status"
        title="The last poll failed — the figures shown are the last good view"
      >
        stale
      </span>
    </header>

    <nav class="viewtabs" data-test="view-tabs" aria-label="Admin workspace">
      <button
        v-for="tab in TABS"
        :key="tab.id"
        class="viewtab"
        :class="{ 'viewtab--on': activeTab === tab.id }"
        data-test="view-tab"
        :data-tab="tab.id"
        :aria-current="activeTab === tab.id ? 'page' : undefined"
        @click="selectView(tab.id)"
      >
        {{ tab.label }}
      </button>
    </nav>

    <main
      class="view"
      :class="{
        'view--fill': view === 'run',
        'view--tables': view === 'agents' || view === 'runs' || view === 'signals',
      }"
      data-test="view"
    >
      <OverviewView
        v-if="view === 'overview'"
        :metrics="metrics"
        :runtimes="runtimes"
        :dashboard="dashboard"
        @open-fleet="openFleet"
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
        @open="openRun($event.runtime, $event.runId)"
        @clear-preset="runPreset = null"
      />
      <SignalsView v-else-if="view === 'signals'" :signals="signals" @open="openRun" />
      <RunDetailView
        v-else-if="view === 'run' && selectedRun"
        :flow="flow"
        @back="selectView('runs')"
      />
      <RuntimeDetailView
        v-else-if="view === 'fleet' && selectedRuntime"
        :entry="fleetEntry"
        :runs="runtimeRuns"
        :transitions="transitions"
        @back="closeRuntime"
        @open="openRun($event.runtime, $event.runId)"
      />
      <FleetView
        v-else-if="view === 'fleet'"
        :runtimes="runtimes"
        :dashboard="dashboard"
        :focused="focusedRuntime"
        @inspect="inspectAgent"
        @open-runtime="openRuntime"
      />
      <FleetMetrics v-else-if="view === 'metrics'" :metrics="metrics" :tiles="false" />
      <ControlRoomView
        v-else-if="view === 'control'"
        :runtimes="runtimes"
        :dashboard="dashboard"
        :metrics="metrics"
        :runs="fleetRuns"
        :signals="signals"
        :flows="controlFlows"
        :transitions="controlTransitions"
        :degraded="controlDegraded"
        :stale="stale"
      />
      <div v-else class="view__hint" data-test="view-hint">Select a run to watch its flow</div>
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

import FleetMetrics from './components/FleetMetrics.vue'
import AgentsView from './views/AgentsView.vue'
import ControlRoomView from './views/ControlRoomView.vue'
import FleetView from './views/FleetView.vue'
import OverviewView from './views/OverviewView.vue'
import RunDetailView from './views/RunDetailView.vue'
import RuntimeDetailView from './views/RuntimeDetailView.vue'
import RunsView from './views/RunsView.vue'
import SignalsView from './views/SignalsView.vue'
import * as api from './api/client'
import { formatTime } from './format'
import type {
  AgentView,
  DashboardView,
  FleetRun,
  FleetSignal,
  MetricsView,
  ReachabilityTransition,
  RunBoard,
  RunFlowView,
  RuntimeEntry,
} from './api/types'

const TABS = [
  { id: 'overview', label: 'Overview' },
  { id: 'agents', label: 'Agents' },
  { id: 'runs', label: 'Runs' },
  { id: 'signals', label: 'Signals' },
  { id: 'fleet', label: 'Fleet' },
  { id: 'metrics', label: 'Metrics' },
  { id: 'control', label: 'Control Room' },
] as const

type ViewId = (typeof TABS)[number]['id']

// The run detail is a drill-in under the runs tab, and the runtime detail a drill-in under
// the fleet tab, neither a tab of its own: picking a run or a runtime opens it with its tab
// lit and a back link home.

const view = ref<ViewId | 'run'>('overview')
const runtimes = ref<RuntimeEntry[]>([])
const dashboard = ref<DashboardView | null>(null)
const metrics = ref<MetricsView | null>(null)
const fleetRuns = ref<FleetRun[]>([])
const signals = ref<FleetSignal[]>([])
const selectedRun = ref<{ identity: string; runId: string } | null>(null)
const selectedRuntime = ref<string | null>(null)
const transitions = ref<ReachabilityTransition[]>([])
const flow = ref<RunFlowView | null>(null)
const runPreset = ref<{ runtime: string; goal: string } | null>(null)
const stale = ref(false)
const focusedRuntime = ref<string | null>(null)
// The control room's suspicion material: every running run's flow and every runtime's
// transitions, keyed for the view's derivation; controlDegraded marks a poll in which a
// stage failed, so the view can say a suspicion is absent because its feed is, not because
// the fleet is healthy.
const controlFlows = ref<Record<string, RunFlowView>>({})
const controlTransitions = ref<Record<string, ReachabilityTransition[]>>({})
const controlDegraded = ref(false)

const activeTab = computed<ViewId>(() => (view.value === 'run' ? 'runs' : view.value))

const fleetEntry = computed(() =>
  selectedRuntime.value
    ? runtimes.value.find((entry) => entry.identity === selectedRuntime.value) ?? null
    : null,
)

const runtimeRuns = computed(() =>
  selectedRuntime.value ? fleetRuns.value.filter((run) => run.runtime === selectedRuntime.value) : [],
)

let pollTimer: number | undefined
// One cycle at a time: a refresh that lands while a cycle is in flight is coalesced into a
// trailing one, so overlapping polls can neither multiply the request volume nor write the
// shared refs out of completion order.
let refreshing = false
let refreshQueued = false

async function refresh(): Promise<void> {
  if (refreshing) {
    refreshQueued = true
    return
  }
  refreshing = true
  try {
    do {
      refreshQueued = false
      await refreshCycle()
    } while (refreshQueued)
  }
  finally {
    refreshing = false
  }
}

async function refreshCycle(): Promise<void> {
  // A failed poll keeps the last good view and marks the surface stale; the next tick tries
  // again. The registry and the dashboard land first — every view reads them, so a parallel
  // first paint would flash the empty states before any response arrives.
  const first = await Promise.allSettled([loadRuntimes(), loadDashboard()])
  const tasks: Array<Promise<boolean>> = [loadMetrics()]
  if ((view.value === 'runs') || (view.value === 'fleet')) tasks.push(loadFleetRuns())
  if (view.value === 'signals') tasks.push(loadSignals())
  if (view.value === 'run') tasks.push(loadFlow())
  if ((view.value === 'fleet') && selectedRuntime.value) tasks.push(loadTransitions())
  if (view.value === 'control') tasks.push(loadControlData(), loadSignals())
  const rest = await Promise.allSettled(tasks)
  stale.value = [...first, ...rest].some((result) => result.status !== 'fulfilled' || !result.value)
}

async function loadRuntimes(): Promise<boolean> {
  try {
    runtimes.value = await api.listRuntimes()
    return true
  } catch {
    // keep the last good view
    return false
  }
}

async function loadDashboard(): Promise<boolean> {
  try {
    dashboard.value = await api.dashboard()
    return true
  } catch {
    // keep the last good view
    return false
  }
}

async function loadMetrics(): Promise<boolean> {
  try {
    metrics.value = await api.metrics()
    return true
  } catch {
    // keep the last good view
    return false
  }
}

// The server merges the fleet's boards into one listing; the browser tags each run with the
// runtime whose board carried it.
function mergeBoards(boards: RunBoard[]): FleetRun[] {
  const merged: FleetRun[] = []
  for (const board of boards) {
    for (const run of board.runs) {
      merged.push({ ...run, runtime: board.runtime, pulled: board.pulled })
    }
  }
  return merged
}

async function loadFleetRuns(): Promise<boolean> {
  try {
    fleetRuns.value = mergeBoards(await api.fleetRuns())
    return true
  } catch {
    // keep the last good view
    return false
  }
}

// The control room suspects loops and flapping from served run and transition data, so while
// it is the active view the shell also pulls the fleet's boards, every running run's flow
// and every runtime's transitions. Each stage degrades on its own: a stage that fails
// contributes no alarms, and the view says so rather than reading the silence as health.
async function loadControlData(): Promise<boolean> {
  let ok = true
  try {
    fleetRuns.value = mergeBoards(await api.fleetRuns())
  } catch {
    ok = false
  }
  const flows: Record<string, RunFlowView> = {}
  const flowResults = await Promise.allSettled(
    fleetRuns.value
      .filter((run) => run.status === 'RUNNING')
      .map(async (run) =>
        [run.runtime + '/' + run.runId, await api.flowFor(run.runtime, run.runId)] as const),
  )
  for (const result of flowResults) {
    if (result.status === 'fulfilled') {
      flows[result.value[0]] = result.value[1]
    } else {
      ok = false
    }
  }
  controlFlows.value = flows
  const trans: Record<string, ReachabilityTransition[]> = {}
  const transResults = await Promise.allSettled(
    runtimes.value.map(async (entry) =>
      [entry.identity, await api.transitionsFor(entry.identity)] as const),
  )
  for (const result of transResults) {
    if (result.status === 'fulfilled') {
      trans[result.value[0]] = result.value[1]
    } else {
      ok = false
    }
  }
  controlTransitions.value = trans
  controlDegraded.value = !ok
  return ok
}

async function loadSignals(): Promise<boolean> {
  try {
    signals.value = await api.signals()
    return true
  } catch {
    // keep the last good view
    return false
  }
}

async function loadFlow(): Promise<boolean> {
  const selected = selectedRun.value
  if (!selected) return true
  try {
    flow.value = await api.flowFor(selected.identity, selected.runId)
    return true
  } catch {
    // keep the last good view
    return false
  }
}

async function loadTransitions(): Promise<boolean> {
  const identity = selectedRuntime.value
  if (!identity) return true
  try {
    transitions.value = await api.transitionsFor(identity)
    return true
  } catch {
    // keep the last good view
    return false
  }
}

// A malformed escape must not throw: an unguarded decodeURIComponent aborts whichever call
// reaches it — onHashChange mid-navigation, or onMounted on a cold load, which would leave
// the surface blank and polling never started. An undecodable segment is kept verbatim.
function safeDecode(segment: string): string {
  try {
    return decodeURIComponent(segment)
  } catch {
    return segment
  }
}

// The view and the picks ride the hash, so a refresh keeps its place and a run or a runtime
// can be deep-linked; a hash change from the back/forward buttons applies unless it names
// the state already on screen. Each segment is decoded on its own, after the raw hash has
// been split, so an identity carrying an encoded slash survives the round trip instead of
// breaking the [^/]+ match and snapping the drill-in back to the overview.
function viewFromHash(): {
  view: ViewId | 'run'
  run: { identity: string; runId: string } | null
  runtime: string | null
} {
  const hash = window.location.hash.replace(/^#/, '')
  const runMatch = /^run\/([^/]+)\/([^/]+)$/.exec(hash)
  if (runMatch) {
    return {
      view: 'run',
      run: { identity: safeDecode(runMatch[1]), runId: safeDecode(runMatch[2]) },
      runtime: null,
    }
  }
  const fleetMatch = /^fleet\/([^/]+)$/.exec(hash)
  if (fleetMatch) {
    return { view: 'fleet', run: null, runtime: safeDecode(fleetMatch[1]) }
  }
  const tab = TABS.find((candidate) => candidate.id === hash)
  return { view: tab ? tab.id : 'overview', run: null, runtime: null }
}

function writeHash(): void {
  const selected = selectedRun.value
  if (view.value === 'run' && selected) {
    window.location.hash = `run/${encodeURIComponent(selected.identity)}/${encodeURIComponent(selected.runId)}`
    return
  }
  window.location.hash = (view.value === 'fleet' && selectedRuntime.value)
    ? `fleet/${encodeURIComponent(selectedRuntime.value)}`
    : view.value
}

function onHashChange(): void {
  const target = viewFromHash()
  const sameRun = JSON.stringify(target.run) === JSON.stringify(selectedRun.value)
  const sameRuntime = target.runtime === selectedRuntime.value
  if ((target.view === view.value) && sameRun && sameRuntime) return
  view.value = target.view
  selectedRun.value = target.run
  selectedRuntime.value = target.runtime
  flow.value = null
  void refresh()
}

function selectView(id: ViewId): void {
  focusedRuntime.value = null
  selectedRuntime.value = null
  view.value = id
  writeHash()
  void refresh()
}

// The focus is set after the view change because selectView drops it.
function openFleet(identity: string): void {
  selectView('fleet')
  focusedRuntime.value = identity
}

// Picking an agent presets the runs table with its runtime and goal.
function inspectAgent(agent: AgentView): void {
  runPreset.value = { runtime: agent.runtime, goal: agent.goal }
  selectView('runs')
}

function openRun(runtime: string, runId: string): void {
  selectedRun.value = { identity: runtime, runId }
  flow.value = null
  view.value = 'run'
  writeHash()
  void refresh()
}

function openRuntime(identity: string): void {
  selectedRuntime.value = identity
  writeHash()
  void refresh()
}

function closeRuntime(): void {
  selectedRuntime.value = null
  writeHash()
  void refresh()
}

function startPolling(): void {
  if (pollTimer === undefined) {
    pollTimer = window.setInterval(() => void refresh(), 2000)
  }
}

function stopPolling(): void {
  if (pollTimer !== undefined) {
    window.clearInterval(pollTimer)
    pollTimer = undefined
  }
}

// A hidden tab polls nothing; the return to focus refreshes once and resumes the cadence.
function onVisibilityChange(): void {
  if (document.visibilityState === 'hidden') {
    stopPolling()
    return
  }
  void refresh()
  startPolling()
}

onMounted(() => {
  const initial = viewFromHash()
  view.value = initial.view
  selectedRun.value = initial.run
  selectedRuntime.value = initial.runtime
  void refresh()
  startPolling()
  window.addEventListener('hashchange', onHashChange)
  document.addEventListener('visibilitychange', onVisibilityChange)
})

onBeforeUnmount(() => {
  stopPolling()
  window.removeEventListener('hashchange', onHashChange)
  document.removeEventListener('visibilitychange', onVisibilityChange)
})
</script>
