<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The admin surface: the fleet on the left, the selected runtime's runs in the middle, and
  the selected run's observed flow on the right. Read-only throughout — the surface never
  changes a runtime's state.
-->
<template>
  <div class="shell">
    <fleet-registry :runtimes="runtimes" :selected="selectedRuntime" @select="selectRuntime" />
    <run-board :board="board" :selected-run="selectedRun" @select="selectRun" />
    <main class="shell__flow">
      <run-flow-canvas v-if="flow" :view="flow" />
      <div v-else class="shell__hint" data-test="shell-hint">Select a run to watch its flow</div>
    </main>
  </div>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'

import FleetRegistry from './components/FleetRegistry.vue'
import RunBoard from './components/RunBoard.vue'
import RunFlowCanvas from './components/RunFlowCanvas.vue'
import * as api from './api/client'
import type { RunBoard as Board, RunFlowView, RuntimeEntry } from './api/types'

const runtimes = ref<RuntimeEntry[]>([])
const selectedRuntime = ref<string | null>(null)
const board = ref<Board | null>(null)
const selectedRun = ref<string | null>(null)
const flow = ref<RunFlowView | null>(null)

let pollTimer: number | undefined

async function refresh(): Promise<void> {
  // A failed poll keeps the last good view; the next tick tries again.
  try {
    runtimes.value = await api.listRuntimes()
    if (selectedRuntime.value !== null) {
      board.value = await api.boardFor(selectedRuntime.value)
      if (selectedRun.value !== null) {
        flow.value = await api.flowFor(selectedRuntime.value, selectedRun.value)
      }
    }
  } catch {
    // keep the last good view
  }
}

function selectRuntime(identity: string): void {
  selectedRuntime.value = identity
  selectedRun.value = null
  flow.value = null
  void refresh()
}

function selectRun(runId: string): void {
  selectedRun.value = runId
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
