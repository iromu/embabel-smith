<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The fleet view: the topology — runtimes over the goals they serve, the edge pouring into a
  goal with a run in flight animated — over the registry itself: one card per runtime carrying
  how it got here, whether it answers, what it serves as chips, and what it pushed. Picking a
  goal in the topology opens that agent's runs.
-->
<template>
  <section data-test="fleet-view">
    <AgentTopology :dashboard="dashboard" :runtimes="runtimes" @select="$emit('inspect', $event)" />

    <h3 class="section-title">Registry</h3>
    <div class="reggrid" data-test="registry-cards">
      <article
        v-for="runtime in runtimes"
        :key="runtime.identity"
        class="regcard"
        data-test="regcard"
        :data-identity="runtime.identity"
      >
        <div class="regcard__head">
          <span class="dot" :class="dotClass(runtime)" data-test="regcard-dot"></span>
          <span class="regcard__name">{{ runtime.runtimeId ?? runtime.identity }}</span>
          <span v-for="source in runtime.registeredVia" :key="source" class="via">{{ viaLabel(source) }}</span>
          <span class="regcard__reach" :class="reachClass(runtime)" data-test="regcard-reach">
            {{ reachText(runtime) }}
          </span>
        </div>
        <div class="regcard__url">{{ runtime.url ? shortUrl(runtime.url) : 'push-only' }}</div>

        <div v-if="runtime.inventory" class="regcard__inv">
          <div v-for="group in INVENTORY_GROUPS" :key="group.key" class="chipgroup">
            <span class="chipgroup__label">{{ group.label }}</span>
            <span
              v-for="item in items(runtime, group.key)"
              :key="item"
              class="chip"
              :class="'chip--' + group.key"
            >
              {{ item }}
            </span>
            <span v-if="items(runtime, group.key).length === 0" class="chipgroup__none">none</span>
          </div>
        </div>
        <div v-else class="regcard__inv regcard__inv--none">No inventory probed yet</div>

        <div class="regcard__pushed" data-test="regcard-pushed">
          {{ runtime.pushedRuns.length }} pushed runs<template v-if="runtime.pushedAt">
            · as of {{ formatTime(runtime.pushedAt) }}</template
          >
        </div>
      </article>
      <div v-if="runtimes.length === 0" class="table__empty" data-test="fleet-empty">
        No runtimes registered
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import AgentTopology from '../components/AgentTopology.vue'
import { formatTime, shortUrl } from '../format'
import type { AgentView, DashboardView, RuntimeEntry } from '../api/types'

defineProps<{ dashboard: DashboardView | null; runtimes: RuntimeEntry[] }>()

defineEmits<{ inspect: [agent: AgentView] }>()

const INVENTORY_GROUPS = [
  { key: 'goals', label: 'Goals' },
  { key: 'actions', label: 'Actions' },
  { key: 'models', label: 'Models' },
  { key: 'toolGroups', label: 'Tool groups' },
  { key: 'skills', label: 'Skills' },
] as const

type InventoryKey = (typeof INVENTORY_GROUPS)[number]['key']

function items(runtime: RuntimeEntry, key: InventoryKey): string[] {
  return runtime.inventory ? runtime.inventory[key] : []
}

function dotClass(runtime: RuntimeEntry): string {
  if (runtime.reachable === true) return 'dot--up'
  if (runtime.reachable === false) return 'dot--down'
  return 'dot--unknown'
}

function reachClass(runtime: RuntimeEntry): string {
  if (runtime.reachable === true) return 'regcard__reach--up'
  if (runtime.reachable === false) return 'regcard__reach--down'
  return 'regcard__reach--unknown'
}

function reachText(runtime: RuntimeEntry): string {
  if (runtime.reachable === true) return 'reachable'
  if (runtime.reachable === false) return 'unreachable'
  return 'not probed yet'
}

function viaLabel(source: string): string {
  return source === 'SELF' ? 'pushed' : 'pulled'
}
</script>
