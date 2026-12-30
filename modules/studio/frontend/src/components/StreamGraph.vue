<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The model's stream as the canvas would draw it: each draft the extractor found off the stream,
  through the canvas's own graph builders and node cards — the graph the finished spec gets,
  assembling as the tokens land. The Flow view above is the chain at a glance; this is the canvas.
-->
<template>
  <div class="stream-graph" data-test="build-graph">
    <div v-if="drafts.length === 0" class="stream-graph__empty text-caption text-grey-6">
      The model is writing — the graph appears as its pieces take shape.
    </div>
    <div v-for="(draft, di) in drafts" :key="di" class="stream-graph__draft">
      <div class="stream-graph__head">
        <i class="material-icons">{{ draft.kind === 'multi-agent-spec' ? 'hub' : 'smart_toy' }}</i>
        <span class="stream-graph__label">{{ draftLabel(draft) }}</span>
        <span v-if="writing && !draft.complete" class="stream-graph__writing">
          <i class="material-icons stream-graph__spin">progress_activity</i>writing…
        </span>
      </div>
      <StreamDraftGraph :draft="draft" :writing="writing" :rewriting-step="rewritingStep" />
    </div>
  </div>
</template>

<script setup lang="ts">
import StreamDraftGraph from './StreamDraftGraph.vue'
import type { Draft } from '../build/streamDraft'

withDefaults(
  defineProps<{ drafts: Draft[]; writing?: boolean; rewritingStep?: string | null }>(),
  { writing: true, rewritingStep: null },
)

function draftLabel(draft: Draft): string {
  if (draft.kind === 'multi-agent-spec') {
    return draft.name ? `multi-agent · ${draft.name}` : 'multi-agent'
  }
  return draft.name ?? 'agent'
}
</script>

<style scoped>
.stream-graph {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.stream-graph__empty {
  font-size: 12px;
}

.stream-graph__draft {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.stream-graph__head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--p-ink-4);
}
.stream-graph__head .material-icons {
  font-size: 14px;
}
.stream-graph__label {
  font-weight: 600;
}
.stream-graph__writing {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--p-ink-3);
  text-transform: none;
  letter-spacing: 0;
}
.stream-graph__spin {
  font-size: 13px;
  animation: stream-graph-spin 1.1s linear infinite;
}
@keyframes stream-graph-spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
