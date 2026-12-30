<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The agents view: every agent the dashboard carries across the fleet, as one sortable table —
  the status dot, the goal, the serving runtime, the run counts and the last run. Filters narrow
  by goal and runtime; picking an agent opens its runs in the runs view.
-->
<template>
  <section data-test="agents-view">
    <div class="filterbar">
      <input
        v-model="search"
        class="filterbar__input"
        data-test="agents-search"
        type="search"
        aria-label="Filter agents by goal"
        placeholder="Filter by goal…"
      >
      <select
        v-model="runtimeFilter"
        class="filterbar__select"
        data-test="agents-runtime"
        aria-label="Filter agents by runtime"
      >
        <option value="ALL">All runtimes</option>
        <option v-for="runtime in runtimes" :key="runtime.identity" :value="runtime.identity">
          {{ runtime.runtimeId ?? runtime.identity }}
        </option>
      </select>
      <span class="filterbar__count" data-test="agents-count">{{ rows.length }} of {{ agents.length }} agents</span>
    </div>

    <div class="table-wrap" data-test="agents-table-wrap">
      <table class="table">
        <thead>
          <tr>
            <th
              v-for="column in COLUMNS"
              :key="column.key"
              class="table__th table__th--sortable"
              :class="{ 'table__th--sorted': sortKey === column.key }"
              data-test="agents-th"
              :data-key="column.key"
              :aria-sort="sortKey === column.key ? (sortAsc ? 'ascending' : 'descending') : 'none'"
              tabindex="0"
              @click="toggleSort(column.key)"
              @keydown.enter.prevent="toggleSort(column.key)"
              @keydown.space.prevent="toggleSort(column.key)"
            >
              {{ column.label }}
              <span v-if="sortKey === column.key" class="table__arrow">{{ sortAsc ? '▲' : '▼' }}</span>
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="agent in rows"
            :key="agent.runtime + '/' + agent.goal"
            class="table__row"
            data-test="agent-row"
            :data-goal="agent.goal"
            @click="$emit('inspect', agent)"
          >
            <td>
              <span class="cell">
                <span class="dot" :class="dotClass(agent)" data-test="agent-dot"></span>
                <button
                  type="button"
                  class="table__action table__strong"
                  data-test="agent-open"
                  @click.stop="$emit('inspect', agent)"
                >
                  {{ agent.goal }}
                </button>
              </span>
            </td>
            <td><span class="rt-badge" :title="agent.runtime">{{ agent.runtime }}</span></td>
            <td class="num" :class="{ 'num--run': agent.running > 0 }" data-test="agent-running">{{ agent.running }}</td>
            <td class="num" :class="{ 'num--done': agent.completed > 0 }">{{ agent.completed }}</td>
            <td class="num" :class="{ 'num--fail': agent.failed > 0 }">{{ agent.failed }}</td>
            <td class="num num--muted">{{ agent.lastRunAt ? formatAgo(agent.lastRunAt) : 'never' }}</td>
          </tr>
        </tbody>
      </table>
      <div v-if="rows.length === 0" class="table__empty" data-test="agents-empty">
        {{ agents.length === 0 ? 'No agents served yet' : 'No agents match the filters' }}
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'

import { formatAgo } from '../format'
import type { AgentView, DashboardView, RuntimeEntry } from '../api/types'

const props = defineProps<{ dashboard: DashboardView | null; runtimes: RuntimeEntry[] }>()

defineEmits<{ inspect: [agent: AgentView] }>()

const COLUMNS = [
  { key: 'goal', label: 'Agent' },
  { key: 'runtime', label: 'Runtime' },
  { key: 'running', label: 'Running' },
  { key: 'completed', label: 'Completed' },
  { key: 'failed', label: 'Failed' },
  { key: 'lastRunAt', label: 'Last run' },
] as const

type ColumnKey = (typeof COLUMNS)[number]['key']

const search = ref('')
const runtimeFilter = ref('ALL')
const sortKey = ref<ColumnKey | null>(null)
const sortAsc = ref(true)

const agents = computed(() => props.dashboard?.agents ?? [])

const rows = computed(() => {
  const query = search.value.trim().toLowerCase()
  const filtered = agents.value.filter((agent) => {
    if (runtimeFilter.value !== 'ALL' && agent.runtime !== runtimeFilter.value) return false
    return !query || agent.goal.toLowerCase().includes(query)
  })
  const key = sortKey.value
  if (!key) return filtered
  const direction = sortAsc.value ? 1 : -1
  return [...filtered].sort((a, b) => compare(a, b, key) * direction)
})

function compare(a: AgentView, b: AgentView, key: ColumnKey): number {
  switch (key) {
    case 'goal':
      return a.goal.localeCompare(b.goal)
    case 'runtime':
      return a.runtime.localeCompare(b.runtime)
    case 'running':
      return a.running - b.running
    case 'completed':
      return a.completed - b.completed
    case 'failed':
      return a.failed - b.failed
    case 'lastRunAt':
      return lastRunTime(a) - lastRunTime(b)
  }
}

function lastRunTime(agent: AgentView): number {
  return agent.lastRunAt ? new Date(agent.lastRunAt).getTime() : 0
}

function toggleSort(key: ColumnKey): void {
  if (sortKey.value === key) {
    sortAsc.value = !sortAsc.value
  } else {
    sortKey.value = key
    sortAsc.value = true
  }
}

function dotClass(agent: AgentView): string {
  if (agent.running > 0) return 'dot--run'
  if (agent.reachable === false) return 'dot--down'
  return 'dot--idle'
}
</script>
