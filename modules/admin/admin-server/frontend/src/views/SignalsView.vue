<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The fleet's failure signals: every listed run that failed or was refused, across every
  registered runtime, newest first — the kind, the detail that names it, and the tier a
  refusal was blocked by. Picking a row opens that run's detail.
-->
<template>
  <section data-test="signals-view">
    <div class="table-wrap" data-test="signals-table-wrap">
      <table class="table">
        <thead>
          <tr>
            <th class="table__th">When</th>
            <th class="table__th">Runtime</th>
            <th class="table__th">Run</th>
            <th class="table__th">Goal</th>
            <th class="table__th">Kind</th>
            <th class="table__th">Detail</th>
            <th class="table__th">Tier</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="entry in signals"
            :key="entry.runtime + '/' + entry.runId"
            class="table__row"
            data-test="signal-row"
            :data-run-id="entry.runId"
            @click="$emit('open', entry.runtime, entry.runId)"
          >
            <td class="num">
              {{ entry.at ? formatTime(entry.at) : '—' }}
              <span v-if="entry.at" class="num--muted">{{ formatAgo(entry.at) }}</span>
            </td>
            <td><span class="rt-badge" :title="entry.runtime">{{ entry.runtime }}</span></td>
            <td class="mono">
              <button
                type="button"
                class="table__action"
                data-test="signal-open"
                @click.stop="$emit('open', entry.runtime, entry.runId)"
              >
                {{ entry.runId }}
              </button>
            </td>
            <td class="table__strong">{{ entry.goal ?? '—' }}</td>
            <td>
              <span class="sigkind" :class="'sigkind--' + entry.kind.toLowerCase()">{{ kindLabel(entry.kind) }}</span>
            </td>
            <td class="table__truncate num--muted" :title="entry.detail ?? ''">{{ entry.detail ?? '—' }}</td>
            <td>{{ entry.tier ?? '—' }}</td>
          </tr>
        </tbody>
      </table>
      <div v-if="signals.length === 0" class="table__empty" data-test="signals-empty">
        No failure signals in the listed window
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { formatAgo, formatTime } from '../format'
import type { FleetSignal, SignalKind } from '../api/types'

defineProps<{ signals: FleetSignal[] }>()

defineEmits<{ open: [runtime: string, runId: string] }>()

const KIND_LABELS: Record<SignalKind, string> = {
  FAILED_STEP: 'Failed step',
  TIER_REFUSAL: 'Tier refusal',
  UNREGISTERED_TOOL_GROUP: 'Tool group',
  RUN_ERROR: 'Run error',
  LLM_WARNING: 'LLM warning',
}

function kindLabel(kind: SignalKind): string {
  return KIND_LABELS[kind]
}
</script>
