<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The fleet: every registered runtime with how it got here, whether it answers, and what
  it serves. An unreachable runtime stays on the list marked, never dropped.
-->
<template>
  <div class="fleet" data-test="fleet">
    <h2 class="fleet__title">Fleet</h2>
    <div v-if="runtimes.length === 0" class="fleet__empty" data-test="fleet-empty">
      No runtimes registered
    </div>
    <button
      v-for="entry in runtimes"
      :key="entry.identity"
      class="fleet__item"
      :class="{ 'fleet__item--selected': entry.identity === selected }"
      data-test="fleet-item"
      :data-identity="entry.identity"
      @click="$emit('select', entry.identity)"
    >
      <div class="fleet__line">
        <span class="fleet__name">{{ entry.runtimeId ?? entry.identity }}</span>
        <span class="fleet__dot" :class="dotClass(entry)" :title="reachTitle(entry)"></span>
      </div>
      <div class="fleet__sub">
        <span v-for="source in entry.registeredVia" :key="source" class="fleet__via">{{ source }}</span>
        <span v-if="entry.url" class="fleet__url" :title="entry.url">{{ shortUrl(entry.url) }}</span>
        <span v-else class="fleet__url">push-only</span>
      </div>
      <div v-if="entry.inventory" class="fleet__inv">
        {{ entry.inventory.goals.length }} goals · {{ entry.inventory.actions.length }} actions ·
        {{ entry.inventory.models.length }} models · {{ entry.inventory.toolGroups.length }} tool groups
      </div>
    </button>
  </div>
</template>

<script setup lang="ts">
import type { RuntimeEntry } from '../api/types'

defineProps<{ runtimes: RuntimeEntry[]; selected: string | null }>()

defineEmits<{ select: [identity: string] }>()

function dotClass(entry: RuntimeEntry): string {
  if (entry.reachable === true) return 'fleet__dot--up'
  if (entry.reachable === false) return 'fleet__dot--down'
  return 'fleet__dot--unknown'
}

function reachTitle(entry: RuntimeEntry): string {
  if (entry.reachable === true) return 'reachable'
  if (entry.reachable === false) return 'unreachable'
  return 'not probed yet'
}

function shortUrl(url: string): string {
  return url.replace(/^https?:\/\//, '')
}
</script>
