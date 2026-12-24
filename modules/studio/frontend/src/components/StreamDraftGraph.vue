<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  One draft as the canvas draws it: the graph the stream's pieces assemble, through the canvas's
  own builders and node cards. Read-only — the canvas remains the place the graph is worked on;
  this is the same result, seen while the model writes it.
-->
<template>
  <div class="stream-draft-graph" data-test="stream-draft-graph">
    <VueFlow
      v-model:nodes="nodes"
      v-model:edges="edges"
      :nodes-draggable="false"
      :nodes-connectable="false"
      :elements-selectable="false"
      :delete-key-code="null"
      :zoom-on-scroll="true"
      :pan-on-scroll="false"
      :min-zoom="0.2"
      :max-zoom="2.2"
      :default-edge-options="{ type: 'default' }"
    >
      <template #node-embabel-smith="{ data }">
        <flow-node-card :data="data" :class="{ 'node--writing': writing && isWriting(data) }" />
      </template>
    </VueFlow>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useVueFlow, VueFlow } from '@vue-flow/core'
import FlowNodeCard from './FlowNodeCard.vue'
import { draftToGraph } from '../build/streamGraph'
import { writingPieceOf } from '../build/streamDraft'
import type { Draft } from '../build/streamDraft'
import type { EmbabelSmithEdge, EmbabelSmithNode, NodeData } from '../workspace/model'

// `writing` is whether the model is still producing output (the build streams); once it stops the
// pulse rests even on a document the extractor left open, since nothing more will be written.
const props = withDefaults(
  defineProps<{ draft: Draft; writing?: boolean; rewritingStep?: string | null }>(),
  { writing: true, rewritingStep: null },
)

// The pulse follows the model's live writing: the piece the extractor marked in flight, plus the
// step the refine phase is rewriting — each matched on the card's kind and title, the rest resting.
const frontier = computed(() => writingPieceOf(props.draft))
function isWriting(data: NodeData): boolean {
  const f = frontier.value
  if (f !== null && data.kind === f.kind && data.title === f.name) return true
  const rewriting = props.rewritingStep
  return rewriting !== null && data.kind === 'step' && data.title === rewriting
}

const graph = computed(() => draftToGraph(props.draft))
const nodes = ref<EmbabelSmithNode[]>([...graph.value.nodes])
const edges = ref<EmbabelSmithEdge[]>([...graph.value.edges])

const { fitView } = useVueFlow()

// The graph grows as the model writes; each growth re-frames the view, the way the canvas frames
// a pack when it opens.
watch(graph, (g) => {
  nodes.value = [...g.nodes]
  edges.value = [...g.edges]
  nextTick(() => fitView({ padding: 0.18, duration: 260 }))
})

onMounted(() => {
  setTimeout(() => fitView({ padding: 0.18, duration: 300 }), 80)
})
</script>

<style scoped>
.stream-draft-graph {
  height: 440px;
  width: 100%;
  border: 1px solid var(--p-line);
  border-radius: 12px;
  overflow: hidden;
  background: rgba(0, 0, 0, 0.18);
}
</style>
