<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The fleet view: the topology — runtimes over the goals they serve, the edge pouring into a
  goal with a run in flight animated — over the registry itself: one card per runtime carrying
  how it got here, whether it answers, what it serves as chips, and what it pushed. Picking a
  goal in the topology opens that agent's runs; picking a card opens the runtime's drill-in;
  the overview's picked card arrives focused.
-->
<template>
  <section ref="registrySection" data-test="fleet-view">
    <AgentTopology :dashboard="dashboard" :runtimes="runtimes" @select="$emit('inspect', $event)" />

    <h3 class="section-title">Registry</h3>
    <div class="reggrid" data-test="registry-cards">
      <article
        v-for="runtime in runtimes"
        :key="runtime.identity"
        class="regcard"
        :class="{ 'regcard--focused': runtime.identity === focused }"
        data-test="regcard"
        :data-identity="runtime.identity"
        title="Open the runtime's detail"
        @click="$emit('open-runtime', runtime.identity)"
      >
        <div class="regcard__head">
          <span class="dot" :class="dotClass(runtime)" data-test="regcard-dot"></span>
          <button
            type="button"
            class="regcard__open"
            data-test="regcard-open"
            :data-identity="runtime.identity"
            @click.stop="$emit('open-runtime', runtime.identity)"
          >
            {{ runtime.runtimeId ?? runtime.identity }}
          </button>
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
import { onMounted, ref } from 'vue'

import AgentTopology from '../components/AgentTopology.vue'
import { formatTime, shortUrl } from '../format'
import type { AgentView, DashboardView, RuntimeEntry } from '../api/types'

const props = defineProps<{
  dashboard: DashboardView | null
  runtimes: RuntimeEntry[]
  focused?: string | null
}>()

defineEmits<{ inspect: [agent: AgentView]; 'open-runtime': [identity: string] }>()

// The overview's picked card arrives as the focus: its registry entry is marked and brought
// into view; jsdom has no scrollIntoView, so the call is optional there.
const registrySection = ref<HTMLElement | null>(null)

onMounted(() => {
  const focused = props.focused
  if (!focused || !registrySection.value) return
  for (const card of registrySection.value.querySelectorAll('[data-test="regcard"]')) {
    if (card.getAttribute('data-identity') === focused) {
      card.scrollIntoView?.({ block: 'nearest' })
      break
    }
  }
})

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
