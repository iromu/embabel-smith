<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  One run's step timeline: every step as a bar over a time axis — the completed and failed
  steps solid with their durations, the running step growing to the now cursor with the now
  mark riding its row, pending steps waiting without a bar until the stream gives them their
  start. The offsets come from the served StepView; the axis scales to the furthest moment
  the run has reached.
-->
<template>
  <div class="timeline" data-test="step-timeline">
    <div class="vizcap" data-test="viz-cap">
      <b>What it answers:</b> when each step ran, how long it took, and what is in flight right
      now.
    </div>
    <div class="timeline__stage">
      <div v-if="rows.length === 0" class="timeline__empty" data-test="timeline-empty">
        No plan steps observed yet
      </div>
      <template v-else>
        <div class="timeline__head">
          <span class="timeline__label-cell" />
          <div class="timeline__axis" data-test="timeline-axis">
            <span v-for="tick in ticks" :key="tick" class="timeline__tick" :style="{ left: pct(tick) }">
              {{ formatTick(tick) }}
            </span>
          </div>
        </div>
        <div
          v-for="row in rows"
          :key="row.name"
          class="timeline__row"
          data-test="timeline-row"
          :data-state="row.state"
        >
          <span class="timeline__label-cell timeline__label">
            <span class="timeline__dot" :style="{ background: STEP_STATE_COLOR[row.state] }" />
            {{ row.name }}
          </span>
          <div class="timeline__track">
            <span v-for="tick in ticks" :key="tick" class="timeline__grid" :style="{ left: pct(tick) }" />
            <span
              v-if="row.bar"
              class="timeline__bar"
              :class="'timeline__bar--' + row.state"
              :style="row.bar"
              data-test="timeline-bar"
            >
              <i v-if="row.state === 'running'" />
            </span>
            <span
              v-if="row.duration"
              class="timeline__dur"
              :class="{ 'timeline__dur--live': row.state === 'running' }"
              :style="{ left: row.durationLeft ?? undefined }"
            >
              {{ row.duration }}
            </span>
            <template v-if="row.state === 'running' && view.live">
              <span class="timeline__nowmark" :style="{ left: pct(view.elapsedMillis) }" data-test="timeline-now" />
              <span class="timeline__nowtag" :style="{ left: pct(view.elapsedMillis) }">
                now {{ formatElapsed(view.elapsedMillis) }}
              </span>
            </template>
          </div>
        </div>
        <div class="timeline__legend">
          <span><i class="timeline__sw timeline__sw--completed" /> completed</span>
          <span><i class="timeline__sw timeline__sw--running" /> running</span>
          <span><i class="timeline__sw timeline__sw--failed" /> failed</span>
          <span><i class="timeline__sw timeline__sw--now" /> now</span>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import { formatElapsed, stepState, STEP_STATE_COLOR, type StepState } from '../flow/model'
import type { RunFlowView } from '../api/types'

const props = defineProps<{ view: RunFlowView }>()

const TICK_STEPS = [500, 1000, 2000, 5000, 10000, 15000, 30000, 60000, 120000, 300000] as const

interface TimelineRow {
  name: string
  state: StepState
  bar: { left: string; width: string } | null
  duration: string | null
  durationLeft: string | null
}

const rawMax = computed(() => {
  let max = props.view.elapsedMillis
  for (const step of props.view.steps) {
    if (step.startMillis != null) max = Math.max(max, step.startMillis)
    if (step.endMillis != null) max = Math.max(max, step.endMillis)
  }
  return max
})

const tickInterval = computed(() => {
  for (const candidate of TICK_STEPS) {
    if ((rawMax.value * 1.15) / candidate <= 10) return candidate
  }
  return TICK_STEPS[TICK_STEPS.length - 1] ?? 300000
})

const axisMax = computed(() =>
  Math.max(tickInterval.value, Math.ceil((rawMax.value * 1.15) / tickInterval.value) * tickInterval.value),
)

const ticks = computed(() => {
  const out: number[] = []
  for (let tick = 0; tick <= axisMax.value; tick += tickInterval.value) out.push(tick)
  return out
})

const rows = computed<TimelineRow[]>(() =>
  props.view.steps.map((step) => {
    const state = stepState(step.state)
    const base = { name: step.name, state }
    if (step.startMillis == null) return { ...base, bar: null, duration: null, durationLeft: null }
    const start = step.startMillis
    // The running step grows to the now cursor; a finished step ends where the stream
    // or the trace put its end, and without an end there is no bar to draw.
    const end = state === 'running' ? Math.max(start, props.view.elapsedMillis) : (step.endMillis ?? null)
    if (end == null) return { ...base, bar: null, duration: null, durationLeft: null }
    const width = Math.max(0, end - start)
    return {
      ...base,
      bar: { left: pct(start), width: pct(width) },
      duration: formatElapsed(width),
      durationLeft: `calc(${pct(end)} + 6px)`,
    }
  }),
)

function pct(millis: number): string {
  return `${((millis / axisMax.value) * 100).toFixed(2)}%`
}

function formatTick(millis: number): string {
  const seconds = Math.floor(millis / 1000)
  if (seconds < 60) return `${seconds}s`
  const minutes = Math.floor(seconds / 60)
  const rest = seconds - minutes * 60
  return rest > 0 ? `${minutes}m ${rest}s` : `${minutes}m`
}
</script>
