<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  One runtime's drill-in under the fleet tab: the registry entry's head — how it got here and
  whether it answers — over the reachability transitions the probe recorded, newest first,
  what the runtime serves as chips, and its listed runs. The back link returns to the fleet
  view; picking a run opens its detail.
-->
<template>
  <section class="rt-detail" data-test="runtime-detail">
    <div class="runbar">
      <button class="backbtn" data-test="runtime-back" @click="$emit('back')">← Fleet</button>
      <div v-if="entry" class="runhead" data-test="runtime-head">
        <span class="dot" :class="dotClass" data-test="runtime-dot"></span>
        <span class="runhead__id">{{ entry.runtimeId ?? entry.identity }}</span>
        <span class="regcard__reach" :class="reachClass" data-test="runtime-reach">{{ reachText }}</span>
      </div>
    </div>

    <div v-if="!entry" class="view__hint" data-test="runtime-gone">
      This runtime is no longer registered
    </div>

    <template v-else>
      <div class="regcard__url rt-detail__url" data-test="runtime-url">
        {{ entry.url ? shortUrl(entry.url) : 'push-only' }}
      </div>

      <h3 class="section-title">Reachability</h3>
      <ul v-if="transitions.length" class="rt-transitions" data-test="runtime-transitions">
        <li v-for="(transition, index) in newestFirst" :key="index" class="rt-transition">
          <span class="dot" :class="transition.reachable ? 'dot--up' : 'dot--down'"></span>
          <span class="rt-transition__verdict">{{ transition.reachable ? 'up' : 'down' }}</span>
          <span class="rt-transition__at">{{ formatTime(transition.at) }}</span>
        </li>
      </ul>
      <div v-else class="table__empty" data-test="runtime-transitions-empty">
        No transitions recorded yet — the runtime has answered the same way since the server started
      </div>

      <h3 class="section-title">Serves</h3>
      <div v-if="entry.inventory" class="rt-detail__inv">
        <div v-for="group in INVENTORY_GROUPS" :key="group.key" class="chipgroup">
          <span class="chipgroup__label">{{ group.label }}</span>
          <span v-for="item in items(group.key)" :key="item" class="chip" :class="'chip--' + group.key">
            {{ item }}
          </span>
          <span v-if="items(group.key).length === 0" class="chipgroup__none">none</span>
        </div>
      </div>
      <div v-else class="table__empty" data-test="runtime-inv-empty">No inventory probed yet</div>

      <h3 class="section-title">Runs</h3>
      <div class="table-wrap" data-test="runtime-runs-wrap">
        <table class="table">
          <thead>
            <tr>
              <th class="table__th">Run</th>
              <th class="table__th">Goal</th>
              <th class="table__th">Status</th>
              <th class="table__th">Started</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="run in runs"
              :key="run.runId"
              class="table__row"
              data-test="runtime-run-row"
              :data-run-id="run.runId"
              @click="$emit('open', run)"
            >
              <td class="mono">
                <button
                  type="button"
                  class="table__action"
                  data-test="runtime-run-open"
                  @click.stop="$emit('open', run)"
                >
                  {{ run.runId }}
                </button>
              </td>
              <td class="table__strong">{{ run.goal ?? '—' }}</td>
              <td><span class="status" :class="'status--' + run.status">{{ run.status }}</span></td>
              <td class="num">{{ run.startedAt ? formatTime(run.startedAt) : '—' }}</td>
            </tr>
          </tbody>
        </table>
        <div v-if="runs.length === 0" class="table__empty" data-test="runtime-runs-empty">
          No runs listed yet
        </div>
      </div>
    </template>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import { formatTime, shortUrl } from '../format'
import type { FleetRun, ReachabilityTransition, RuntimeEntry } from '../api/types'

const props = defineProps<{
  entry: RuntimeEntry | null
  runs: FleetRun[]
  transitions: ReachabilityTransition[]
}>()

defineEmits<{ back: []; open: [run: FleetRun] }>()

const INVENTORY_GROUPS = [
  { key: 'goals', label: 'Goals' },
  { key: 'actions', label: 'Actions' },
  { key: 'models', label: 'Models' },
  { key: 'toolGroups', label: 'Tool groups' },
  { key: 'skills', label: 'Skills' },
] as const

type InventoryKey = (typeof INVENTORY_GROUPS)[number]['key']

function items(key: InventoryKey): string[] {
  return props.entry?.inventory ? props.entry.inventory[key] : []
}

// The probe records oldest first; the drill-in shows the flips that matter most first.
const newestFirst = computed(() => [...props.transitions].reverse())

const dotClass = computed(() => {
  if (!props.entry) return 'dot--unknown'
  if (props.entry.reachable === true) return 'dot--up'
  if (props.entry.reachable === false) return 'dot--down'
  return 'dot--unknown'
})

const reachClass = computed(() => {
  if (!props.entry) return 'regcard__reach--unknown'
  if (props.entry.reachable === true) return 'regcard__reach--up'
  if (props.entry.reachable === false) return 'regcard__reach--down'
  return 'regcard__reach--unknown'
})

const reachText = computed(() => {
  if (!props.entry) return ''
  if (props.entry.reachable === true) return 'reachable'
  if (props.entry.reachable === false) return 'unreachable'
  return 'not probed yet'
})
</script>
