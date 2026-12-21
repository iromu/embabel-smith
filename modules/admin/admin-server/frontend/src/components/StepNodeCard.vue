<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  One plan step as the studio draws its nodes: the kind's colour bar on top, the glyph and the
  name in the head, the state as a chip, and the completion as the thin progress rail. The card
  carries the run's own states — nothing the stream has not taught it.
-->
<template>
  <div class="node" :data-state="data.state">
    <span class="node__top"></span>
    <div class="node__head">
      <svg class="node__glyph" viewBox="0 0 24 24" aria-hidden="true">
        <path d="M11 21h-1l1-7H7.5c-.58 0-.57-.32-.38-.66c.19-.34.05-.08.07-.12C8.48 10.94 10.42 7.54 13 3h1l-1 7h3.5c.49 0 .56.33.47.51l-.07.15C12.96 17.55 11 21 11 21" />
      </svg>
      <b :title="data.name">{{ data.name }}</b>
      <span class="node__kind">step</span>
    </div>
    <div class="node__foot">
      <span class="node__badge">{{ BADGES[data.state] }}</span>
      <span class="node__prog"><i :style="{ width: data.state === 'completed' ? '100%' : '0%' }"></i></span>
    </div>
    <Handle type="target" :position="Position.Left" />
    <Handle type="source" :position="Position.Right" />
  </div>
</template>

<script setup lang="ts">
import { Handle, Position } from '@vue-flow/core'

import type { StepNodeData } from '../flow/model'

const BADGES: Record<StepNodeData['state'], string> = {
  pending: 'pending',
  running: 'running',
  completed: 'done',
  failed: 'failed',
}

defineProps<{ data: StepNodeData }>()
</script>
