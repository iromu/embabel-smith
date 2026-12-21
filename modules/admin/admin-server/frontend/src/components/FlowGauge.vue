<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The run's flow gauge: event arrivals in the last minute on a needle dial. While the stream
  keeps feeding the run the needle sits high and the dial glows; a run gone quiet lets it fall
  back to rest. The scale is events per minute, full at `max`.
-->
<template>
  <div class="gauge" :class="{ 'gauge--flowing': flowing }" data-test="flow-gauge" :data-value="value">
    <svg viewBox="0 0 96 60" aria-hidden="true">
      <path class="gauge__track" :d="ARC" />
      <path class="gauge__value" :d="ARC" :stroke-dasharray="`${(fraction * ARC_LENGTH).toFixed(1)} ${ARC_LENGTH}`" />
      <line class="gauge__needle" :x1="CX" :y1="CY" :x2="needleX" :y2="needleY" />
      <circle class="gauge__hub" :cx="CX" :cy="CY" r="3" />
      <text class="gauge__num" :x="CX" y="40">{{ value }}</text>
      <text class="gauge__unit" :x="CX" y="52">ev/min</text>
    </svg>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(defineProps<{ value: number; max?: number; flowing?: boolean }>(), {
  max: 30,
  flowing: false,
})

// The dial: a half circle from rest (left) to full (right), the needle sweeping over it.
const CX = 48
const CY = 48
const R = 34
const ARC = `M ${CX - R} ${CY} A ${R} ${R} 0 0 1 ${CX + R} ${CY}`
const ARC_LENGTH = Math.PI * R

const fraction = computed(() => Math.max(0, Math.min(1, props.value / props.max)))

// The needle points from the hub: at rest it lies along the left rim, at full scale the right.
const needleX = computed(() => CX + Math.cos(Math.PI * (1 - fraction.value)) * 24)
const needleY = computed(() => CY - Math.sin(Math.PI * (1 - fraction.value)) * 24)
</script>
