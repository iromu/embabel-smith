<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  One runtime's runs: the merged listing, pulled while the runtime answers and pushed with
  its as-of stamp otherwise. The count of currently active runs heads the board.
-->
<template>
  <div class="board" data-test="board">
    <h2 class="board__title">Runs</h2>
    <div v-if="board" class="board__head">
      <span class="board__runtime">{{ board.runtime }}</span>
      <span class="board__source" :class="board.pulled ? 'board__source--pulled' : 'board__source--pushed'">
        {{ board.pulled ? 'pulled' : 'pushed' }}
      </span>
      <span v-if="!board.pulled && board.asOf" class="board__asof">as of {{ formatTime(board.asOf) }}</span>
      <span class="board__active" data-test="board-active">{{ activeCount }} active</span>
    </div>
    <div v-if="board && board.runs.length === 0" class="board__empty" data-test="board-empty">
      No runs listed
    </div>
    <button
      v-for="run in board?.runs ?? []"
      :key="run.runId"
      class="board__row"
      :class="{ 'board__row--selected': run.runId === selectedRun }"
      data-test="board-row"
      :data-run-id="run.runId"
      @click="$emit('select', run.runId)"
    >
      <span class="board__status" :class="'board__status--' + run.status">{{ run.status }}</span>
      <span class="board__goal">{{ run.goal ?? run.runId }}</span>
      <span class="board__when">{{ formatTime(run.startedAt) }}</span>
    </button>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import type { RunBoard } from '../api/types'

const props = defineProps<{ board: RunBoard | null; selectedRun: string | null }>()

defineEmits<{ select: [runId: string] }>()

const activeCount = computed(
  () => props.board?.runs.filter((run) => run.status === 'RUNNING').length ?? 0,
)

function formatTime(value: string | null): string {
  if (value === null) return ''
  return new Date(value).toLocaleTimeString()
}
</script>
