<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  One run's detail: the run head naming the run, its goal and its status, over the two ways
  of watching it — the step timeline and the studio-language canvas — switched by sub-tabs.
  The back link returns to the runs table the run was picked from.
-->
<template>
  <section class="run-detail" data-test="run-detail">
    <div class="runbar">
      <button class="backbtn" data-test="run-back" @click="$emit('back')">← Runs</button>
      <div v-if="flow" class="runhead" data-test="run-head">
        <span class="runhead__id">{{ flow.runId }}</span>
        <span v-if="flow.goal" class="runhead__goal">{{ flow.goal }}</span>
        <span class="runhead__status" :class="'runhead__status--' + flow.status" data-test="run-head-status">
          {{ flow.status }}
        </span>
        <span v-if="flow.live" class="runhead__live" data-test="run-head-live">live</span>
      </div>
      <div v-else class="runbar__loading" data-test="run-loading">Loading the run…</div>
    </div>

    <nav v-if="flow" class="subtabs" data-test="run-subtabs" aria-label="Run views">
      <button
        v-for="tab in SUBTABS"
        :key="tab.id"
        class="subtab"
        :class="{ 'subtab--on': subTab === tab.id }"
        data-test="run-subtab"
        :data-tab="tab.id"
        :aria-current="subTab === tab.id ? 'page' : undefined"
        @click="subTab = tab.id"
      >
        {{ tab.label }}
      </button>
    </nav>

    <div v-if="flow" class="run-stage">
      <StepTimeline v-if="subTab === 'timeline'" :view="flow" />
      <RunFlowCanvas v-else :view="flow" />
    </div>
  </section>
</template>

<script setup lang="ts">
import { ref } from 'vue'

import RunFlowCanvas from '../components/RunFlowCanvas.vue'
import StepTimeline from '../components/StepTimeline.vue'
import type { RunFlowView } from '../api/types'

defineProps<{ flow: RunFlowView | null }>()

defineEmits<{ back: [] }>()

const SUBTABS = [
  { id: 'timeline', label: 'Step timeline' },
  { id: 'canvas', label: 'Canvas' },
] as const

type SubTab = (typeof SUBTABS)[number]['id']

const subTab = ref<SubTab>('timeline')
</script>
