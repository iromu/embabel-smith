<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The runs view: every run of every registered runtime, merged into one fleet-wide table —
  pulled listings and pushed entries alike, each row tagged with the runtime whose board
  carried it. Filters narrow by goal, runtime and status; an agent picked in the agents view
  arrives as a preset the row can clear. Picking a run opens its detail; the export button
  downloads the filtered rows as CSV.
-->
<template>
  <section data-test="runs-view">
    <div class="filterbar">
      <input
        class="filterbar__input"
        data-test="runs-search"
        type="search"
        aria-label="Filter runs by goal"
        placeholder="Filter by goal…"
        :value="search"
        @input="onSearch"
      >
      <select
        class="filterbar__select"
        data-test="runs-runtime"
        aria-label="Filter runs by runtime"
        :value="runtimeFilter"
        @change="onRuntime"
      >
        <option value="ALL">All runtimes</option>
        <option v-for="runtime in runtimes" :key="runtime.identity" :value="runtime.identity">
          {{ runtime.runtimeId ?? runtime.identity }}
        </option>
      </select>
      <select
        class="filterbar__select"
        data-test="runs-status"
        aria-label="Filter runs by status"
        :value="statusFilter"
        @change="onStatus"
      >
        <option value="ALL">All statuses</option>
        <option v-for="status in STATUSES" :key="status" :value="status">{{ status }}</option>
      </select>
      <span v-if="preset" class="filterbar__chip" data-test="runs-preset">
        {{ preset.goal }} · {{ preset.runtime }}
        <button
          class="filterbar__chip-x"
          data-test="runs-preset-clear"
          title="Clear the agent filter"
          @click="clearPreset"
        >
          ×
        </button>
      </span>
      <button
        class="filterbar__export"
        data-test="runs-export"
        title="Download the filtered rows as CSV"
        @click="exportCsv"
      >
        Export CSV
      </button>
      <span class="filterbar__count" data-test="runs-count">{{ rows.length }} of {{ runs.length }} runs</span>
    </div>

    <div class="table-wrap" data-test="runs-table-wrap">
      <table class="table">
        <thead>
          <tr>
            <th class="table__th">Runtime</th>
            <th class="table__th">Run</th>
            <th class="table__th">Goal</th>
            <th class="table__th">Status</th>
            <th class="table__th">Started</th>
            <th class="table__th">Refusal</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="run in rows"
            :key="run.runtime + '/' + run.runId"
            class="table__row"
            data-test="run-row"
            :data-run-id="run.runId"
            @click="$emit('open', run)"
          >
            <td><span class="rt-badge" :title="run.runtime">{{ run.runtime }}</span></td>
            <td class="mono">
              <button
                type="button"
                class="table__action"
                data-test="run-open"
                @click.stop="$emit('open', run)"
              >
                {{ run.runId }}
              </button>
            </td>
            <td class="table__strong">{{ run.goal ?? '—' }}</td>
            <td><span class="status" :class="'status--' + run.status">{{ run.status }}</span></td>
            <td class="num">
              {{ run.startedAt ? formatTime(run.startedAt) : '—' }}
              <span v-if="run.startedAt" class="num--muted">{{ formatAgo(run.startedAt) }}</span>
            </td>
            <td class="table__truncate num--muted" :title="run.refusalReason ?? ''">
              {{ run.refusalReason ?? '' }}
            </td>
          </tr>
        </tbody>
      </table>
      <div v-if="rows.length === 0" class="table__empty" data-test="runs-empty">
        {{ runs.length === 0 ? 'No runs listed yet' : 'No runs match the filters' }}
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'

import { runsToCsv } from '../export'
import { formatAgo, formatTime } from '../format'
import type { FleetRun, RunStatus, RuntimeEntry } from '../api/types'

const props = defineProps<{
  runs: FleetRun[]
  runtimes: RuntimeEntry[]
  preset: { runtime: string; goal: string } | null
}>()

const emit = defineEmits<{ open: [run: FleetRun]; 'clear-preset': [] }>()

const STATUSES: RunStatus[] = ['RUNNING', 'COMPLETED', 'FAILED', 'TERMINATED', 'REFUSED']

const search = ref('')
const runtimeFilter = ref('ALL')
const statusFilter = ref('ALL')

// An agent picked in the agents view arrives as a preset: it seeds the filters and shows a
// chip naming it; any manual filter change or the chip's own cross clears the preset.
watch(
  () => props.preset,
  (preset) => {
    if (!preset) return
    search.value = preset.goal
    runtimeFilter.value = preset.runtime
    statusFilter.value = 'ALL'
  },
  { immediate: true },
)

const rows = computed(() => {
  const query = search.value.trim().toLowerCase()
  return props.runs.filter((run) => {
    if (runtimeFilter.value !== 'ALL' && run.runtime !== runtimeFilter.value) return false
    if (statusFilter.value !== 'ALL' && run.status !== statusFilter.value) return false
    return !query || (run.goal ?? '').toLowerCase().includes(query)
  })
})

function onSearch(event: Event): void {
  const target = event.target
  if (target instanceof HTMLInputElement) search.value = target.value
  touch()
}

function onRuntime(event: Event): void {
  const target = event.target
  if (target instanceof HTMLSelectElement) runtimeFilter.value = target.value
  touch()
}

function onStatus(event: Event): void {
  const target = event.target
  if (target instanceof HTMLSelectElement) statusFilter.value = target.value
  touch()
}

function touch(): void {
  if (props.preset) emit('clear-preset')
}

function clearPreset(): void {
  search.value = ''
  runtimeFilter.value = 'ALL'
  statusFilter.value = 'ALL'
  emit('clear-preset')
}

// The export carries what the filters show, not the whole fleet: the button downloads the
// filtered rows as they stand.
function exportCsv(): void {
  const blob = new Blob([runsToCsv(rows.value)], { type: 'text/csv' })
  const url = URL.createObjectURL(blob)
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = 'admin-runs.csv'
  anchor.click()
  URL.revokeObjectURL(url)
}
</script>
