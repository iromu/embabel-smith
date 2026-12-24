<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The overview: the fleet's health tiles and its two charts over the registered runtimes as
  status cards — the dot, how each got here, where it lives and how many runs it carries in
  flight. A card opens the fleet view with that runtime's registry entry focused.
-->
<template>
  <section data-test="overview-view">
    <FleetMetrics :metrics="metrics" />

    <h3 class="section-title">Runtimes</h3>
    <div class="rtgrid" data-test="runtime-cards">
      <button
        v-for="runtime in runtimes"
        :key="runtime.identity"
        class="rtcard"
        data-test="rtcard"
        :data-identity="runtime.identity"
        @click="$emit('open-fleet', runtime.identity)"
      >
        <div class="rtcard__head">
          <span class="dot" :class="dotClass(runtime)" data-test="rtcard-dot"></span>
          <span class="rtcard__name">{{ runtime.runtimeId ?? runtime.identity }}</span>
          <span v-for="source in runtime.registeredVia" :key="source" class="via">{{ viaLabel(source) }}</span>
        </div>
        <div class="rtcard__url">{{ runtime.url ? shortUrl(runtime.url) : 'push-only' }}</div>
        <div class="rtcard__stats">
          <span>{{ runtime.inventory ? `${runtime.inventory.goals.length} goals` : 'no inventory' }}</span>
          <span class="rtcard__active" :class="{ 'rtcard__active--on': activeRuns(runtime) > 0 }" data-test="rtcard-active">
            {{ activeRuns(runtime) }} active
          </span>
        </div>
      </button>
      <div v-if="runtimes.length === 0" class="table__empty" data-test="overview-empty">
        No runtimes registered
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import FleetMetrics from '../components/FleetMetrics.vue'
import { shortUrl } from '../format'
import type { DashboardView, MetricsView, RuntimeEntry } from '../api/types'

const props = defineProps<{
  metrics: MetricsView | null
  runtimes: RuntimeEntry[]
  dashboard: DashboardView | null
}>()

defineEmits<{ 'open-fleet': [identity: string] }>()

function activeRuns(runtime: RuntimeEntry): number {
  return (props.dashboard?.agents ?? [])
    .filter((agent) => agent.runtime === runtime.identity)
    .reduce((sum, agent) => sum + agent.running, 0)
}

function dotClass(runtime: RuntimeEntry): string {
  if (runtime.reachable === true) return 'dot--up'
  if (runtime.reachable === false) return 'dot--down'
  return 'dot--unknown'
}

function viaLabel(source: string): string {
  return source === 'SELF' ? 'pushed' : 'pulled'
}
</script>
