<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The fleet's telemetry: the sampled event flow as an area over the last ten minutes, and the
  run outcomes of those minutes as completed bars with the failures marked on top in red. The
  headline tiles ride above the charts when the caller asks for them — the overview shows them
  as the fleet's "right now"; the metrics view drops them and keeps only the history. The charts
  draw the served series; the server keeps the ring.
-->
<template>
  <div class="metrics" data-test="fleet-metrics">
    <div class="vizcap" data-test="viz-cap">
      <b>What it answers:</b> whether the fleet is healthy over time — event flow, run outcomes and
      failures — at a glance.
    </div>
    <div class="metrics__stage">
      <div v-if="!metrics || metrics.samples.length === 0" class="metrics__empty" data-test="metrics-empty">
        Collecting samples…
      </div>
      <template v-else>
        <div v-if="tiles" class="metrics__tiles" data-test="metrics-tiles">
          <div class="metrics__tile">
            <span class="metrics__key">Events / min</span>
            <span class="metrics__value metrics__value--accent">{{ metrics.tiles.eventsPerMinute }}</span>
            <span class="metrics__detail">fleet-wide</span>
          </div>
          <div class="metrics__tile">
            <span class="metrics__key">Active runs</span>
            <span class="metrics__value">{{ metrics.tiles.activeRuns }}</span>
            <span class="metrics__detail">in flight</span>
          </div>
          <div class="metrics__tile">
            <span class="metrics__key">Runtimes up</span>
            <span class="metrics__value">{{ metrics.tiles.runtimesUp }}/{{ metrics.tiles.runtimesTotal }}</span>
            <span class="metrics__detail">registered</span>
          </div>
          <div class="metrics__tile">
            <span class="metrics__key">Failed · 1h</span>
            <span class="metrics__value" :class="{ 'metrics__value--warn': metrics.tiles.failedLastHour > 0 }">
              {{ metrics.tiles.failedLastHour }}
            </span>
            <span class="metrics__detail">listed runs</span>
          </div>
        </div>

        <div class="metrics__chart" data-test="metrics-events-chart">
          <span class="metrics__chart-title">Events per minute — last {{ windowMinutes }} min</span>
          <svg viewBox="0 0 640 130" role="img" aria-label="Events per minute">
            <defs>
              <linearGradient id="metrics-events-fill" x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stop-color="rgba(56, 189, 248, 0.35)" />
                <stop offset="100%" stop-color="rgba(56, 189, 248, 0.02)" />
              </linearGradient>
            </defs>
            <line class="metrics__grid" x1="30" y1="25" x2="630" y2="25" />
            <line class="metrics__grid" x1="30" y1="62" x2="630" y2="62" />
            <line class="metrics__grid" x1="30" y1="100" x2="630" y2="100" />
            <text class="metrics__axis-label" x="4" y="28">{{ eventsMax }}</text>
            <text class="metrics__axis-label" x="4" y="65">{{ Math.round(eventsMax / 2) }}</text>
            <path v-if="eventsArea" :d="eventsArea" fill="url(#metrics-events-fill)" />
            <path v-if="eventsLine" class="metrics__line" :d="eventsLine" />
            <circle
              v-if="eventsHead"
              class="metrics__head"
              :cx="eventsHead.x"
              :cy="eventsHead.y"
              r="3.5"
            />
            <text class="metrics__axis-label" x="26" y="122">-{{ windowMinutes }}m</text>
            <text v-if="windowMinutes > 1" class="metrics__axis-label" x="310" y="122">
              -{{ midMinutes }}m
            </text>
            <text class="metrics__axis-label" x="596" y="122">now</text>
          </svg>
        </div>

        <div class="metrics__chart" data-test="metrics-runs-chart">
          <span class="metrics__chart-title">Run outcomes per minute — last {{ windowMinutes }} min</span>
          <svg viewBox="0 0 640 96" role="img" aria-label="Run outcomes per minute">
            <line class="metrics__grid" x1="30" y1="72" x2="630" y2="72" />
            <g v-for="(bar, index) in runBars" :key="index">
              <rect class="metrics__bar metrics__bar--completed" :x="bar.x" :y="bar.y" :width="bar.width" :height="bar.height" rx="2" />
              <rect v-if="bar.failed > 0" class="metrics__bar metrics__bar--failed" :x="bar.x" :y="bar.failedY" :width="bar.width" :height="bar.failedHeight" rx="2" />
            </g>
            <text class="metrics__axis-label" x="26" y="86">-{{ windowMinutes }}m</text>
            <text v-if="windowMinutes > 1" class="metrics__axis-label" x="310" y="86">-{{ midMinutes }}m</text>
            <text class="metrics__axis-label" x="596" y="86">now</text>
            <text v-if="runBars.length === 0" class="metrics__axis-label" x="30" y="50">No runs in the last ten minutes</text>
          </svg>
          <div class="metrics__legend">
            <span><i class="metrics__sw metrics__sw--completed" /> completed</span>
            <span><i class="metrics__sw metrics__sw--failed" /> failed</span>
          </div>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import type { MetricsView } from '../api/types'

const props = withDefaults(defineProps<{ metrics: MetricsView | null; tiles?: boolean }>(), {
  tiles: true,
})

const CHART_X0 = 30
const CHART_X1 = 630
const CHART_Y0 = 100
const CHART_Y1 = 25

const windowMinutes = computed(() => {
  const samples = props.metrics?.samples ?? []
  if (samples.length < 2) return 10
  const first = samples.at(0)
  const last = samples.at(-1)
  if (!first || !last) return 10
  const span = new Date(last.at).getTime() - new Date(first.at).getTime()
  return Math.max(1, Math.round(span / 60000))
})

const midMinutes = computed(() => Math.max(1, Math.round(windowMinutes.value / 2)))

const eventsMax = computed(() => {
  const samples = props.metrics?.samples ?? []
  const peak = samples.reduce((max, sample) => Math.max(max, sample.eventsPerMinute), 0)
  return Math.max(10, Math.ceil(peak / 5) * 5)
})

function sampleX(index: number, count: number): number {
  if (count <= 1) return CHART_X1
  return CHART_X0 + (index / (count - 1)) * (CHART_X1 - CHART_X0)
}

function eventY(value: number): number {
  return CHART_Y0 - (Math.min(value, eventsMax.value) / eventsMax.value) * (CHART_Y0 - CHART_Y1)
}

const eventsLine = computed(() => {
  const samples = props.metrics?.samples ?? []
  if (samples.length === 0) return ''
  return samples
    .map((sample, index) => `${index === 0 ? 'M' : 'L'} ${sampleX(index, samples.length).toFixed(1)} ${eventY(sample.eventsPerMinute).toFixed(1)}`)
    .join(' ')
})

const eventsArea = computed(() => {
  const samples = props.metrics?.samples ?? []
  if (samples.length === 0 || !eventsLine.value) return ''
  const lastX = sampleX(samples.length - 1, samples.length).toFixed(1)
  const firstX = sampleX(0, samples.length).toFixed(1)
  return `${eventsLine.value} L ${lastX} ${CHART_Y0} L ${firstX} ${CHART_Y0} Z`
})

const eventsHead = computed(() => {
  const samples = props.metrics?.samples ?? []
  const last = samples.at(-1)
  if (!last) return null
  return { x: sampleX(samples.length - 1, samples.length), y: eventY(last.eventsPerMinute) }
})

// The completed bars carry the minute's successes; a failure in the same minute marks the
// bar's foot in red, as in the mock. The axis keeps three fixed labels, not one per bucket.
const runBars = computed(() => {
  const runs = props.metrics?.runs ?? []
  const peak = runs.reduce((max, bucket) => Math.max(max, bucket.completed, bucket.failed), 0)
  const scale = Math.max(4, peak)
  const count = Math.max(runs.length, 1)
  const slot = (CHART_X1 - CHART_X0) / count
  const barWidth = Math.min(22, slot * 0.5)
  return runs.map((bucket, index) => {
    const height = (bucket.completed / scale) * 50
    const failedHeight = (bucket.failed / scale) * 50
    return {
      x: CHART_X0 + index * slot + (slot - barWidth) / 2,
      y: 72 - height,
      width: barWidth,
      height,
      failed: bucket.failed,
      failedY: 72 - failedHeight,
      failedHeight,
    }
  })
})
</script>
