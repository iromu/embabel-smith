<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The run queue as a surface over the canvas, positioned by the shell it floats in.
-->
<template>
  <transition name="pop">
    <div v-if="open" class="float" style="right: 16px; top: 60px; width: 330px; padding: 10px 11px">
      <div class="eyebrow" style="margin-bottom: 8px">Run queue</div>
      <div v-if="!state.queue.length" class="note">Empty. Run adds the current agent to the queue.</div>
      <div v-for="(q, i) in state.queue" :key="q.id" class="kv" style="align-items: center; gap: 8px">
        <q-icon :name="i === 0 ? 'play_circle' : 'schedule'" size="18px" :color="i === 0 ? 'positive' : 'grey'" />
        <span style="flex: 1; min-width: 0">
          {{ q.agent }}
          <span class="num" style="display: block; color: var(--p-ink-4); font-size: 10px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap">{{ q.request }}</span>
        </span>
        <button class="ib" aria-label="Cancel" @click="$emit('drop', q.id)"><i class="material-icons" style="font-size: 15px">close</i></button>
      </div>
    </div>
  </transition>
</template>

<script setup lang="ts">
import { state } from '../composables/useWorkspace'

defineProps<{ open: boolean }>()
defineEmits<{ drop: [id: string] }>()
</script>
