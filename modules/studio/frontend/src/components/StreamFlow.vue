<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The model's stream read as the flow it is writing: each draft the extractor found off the
  stream, drawn the way the canvas draws a spec — the agent, its steps in order, the goal — with
  the same glyphs and colours the node cards use. The piece the model is writing appears as it
  fills in and pulses; the settled pieces around it rest, so the diagram assembles itself as the
  tokens land.
-->
<template>
  <div class="stream-flow" data-test="build-flow">
    <div v-if="drafts.length === 0" class="stream-flow__empty text-caption text-grey-6">
      The model is writing — the flow appears as its pieces take shape.
    </div>
    <div v-for="(draft, di) in drafts" :key="di" class="stream-draft">
      <div class="stream-draft__head">
        <i class="material-icons">{{ draft.kind === 'multi-agent-spec' ? 'hub' : 'smart_toy' }}</i>
        <span class="stream-draft__label">{{ draftLabel(draft) }}</span>
        <span v-if="writing && !draft.complete" class="stream-draft__writing">
          <i class="material-icons stream-draft__spin">progress_activity</i>writing…
        </span>
      </div>
      <div v-for="(agent, ai) in draft.agents" :key="ai" class="stream-agent">
        <div v-if="draft.agents.length > 1" class="stream-agent__name">{{ agent.name ?? 'agent' }}</div>
        <div class="stream-chain">
          <template v-for="(node, ni) in chainOf(agent)" :key="node.id">
            <span v-if="ni > 0" class="stream-arrow">
              <i class="material-icons">arrow_forward</i>
            </span>
            <div class="stream-node" :class="{ 'stream-node--writing': writing && (node.writing || isRewriting(node)) }" :style="{ '--cat': KIND_COLOR[node.kind] }" :data-test="node.test">
              <i class="material-icons">{{ NODE_GLYPH[node.kind] }}</i>
              <b>{{ node.title }}</b>
              <span v-if="node.desc" class="stream-node__desc">{{ node.desc }}</span>
            </div>
          </template>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { KIND_COLOR, NODE_GLYPH } from '../workspace/model'
import type { Kind } from '../workspace/model'
import type { Draft, DraftAgent } from '../build/streamDraft'

const props = withDefaults(
  defineProps<{ drafts: Draft[]; writing?: boolean; rewritingStep?: string | null }>(),
  { writing: true, rewritingStep: null },
)

/** True while the refine phase rewrites this step's prompt — the chip pulses for it too. */
function isRewriting(node: FlowNode): boolean {
  const rewriting = props.rewritingStep
  return rewriting !== null && node.kind === 'step' && node.title === rewriting
}

interface FlowNode {
  id: string
  kind: Kind
  title: string
  desc?: string
  /** True while the model is writing this piece — the one chip the view pulses. */
  writing?: boolean
  test: string
}

/** The agent, its steps in order, then the goal — the chain the canvas would lay out left to right. */
function chainOf(agent: DraftAgent): FlowNode[] {
  const nodes: FlowNode[] = []
  if (agent.name !== null) {
    nodes.push({ id: 'agent', kind: 'agent', title: agent.name, test: 'stream-agent-node' })
  }
  agent.steps.forEach((step, i) => {
    nodes.push({
      id: `step-${i}`,
      kind: 'step',
      title: step.name,
      desc: step.description,
      writing: step.writing,
      test: 'stream-step',
    })
  })
  if (agent.goal !== null) {
    nodes.push({
      id: 'goal',
      kind: 'goal',
      title: agent.goal.name,
      desc: agent.goal.outputTypeName,
      writing: agent.goal.writing,
      test: 'stream-goal',
    })
  }
  return nodes
}

function draftLabel(draft: Draft): string {
  if (draft.kind === 'multi-agent-spec') {
    return draft.name ? `multi-agent · ${draft.name}` : 'multi-agent'
  }
  return draft.name ?? 'agent'
}
</script>

<style scoped>
.stream-flow {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.stream-flow__empty {
  font-size: 12px;
}

.stream-draft {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.stream-draft__head {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--p-ink-4);
}
.stream-draft__head .material-icons {
  font-size: 14px;
}
.stream-draft__label {
  font-weight: 600;
}
.stream-draft__writing {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--p-ink-3);
  text-transform: none;
  letter-spacing: 0;
}
.stream-draft__spin {
  font-size: 13px;
  animation: stream-spin 1.1s linear infinite;
}
@keyframes stream-spin {
  to {
    transform: rotate(360deg);
  }
}

.stream-agent {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.stream-agent__name {
  font-size: 11.5px;
  font-weight: 600;
  color: var(--p-ink-2);
}

.stream-chain {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
}
.stream-node {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 10px;
  border-radius: 8px;
  border: 1px solid color-mix(in srgb, var(--cat) 32%, transparent);
  background: color-mix(in srgb, var(--cat) 10%, transparent);
  max-width: 100%;
}
.stream-node .material-icons {
  font-size: 15px;
  color: var(--cat);
  flex-shrink: 0;
}
.stream-node b {
  font-size: 12px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.stream-node__desc {
  font-size: 10.5px;
  color: var(--p-ink-4);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 180px;
}
/* The stream's Flow view pulses the one chip the model is writing; it settles once that piece closes. */
.stream-node--writing {
  animation: stream-node-writing 1.3s ease-in-out infinite;
}
@keyframes stream-node-writing {
  0%,
  100% {
    border-color: color-mix(in srgb, var(--cat) 32%, transparent);
    box-shadow: none;
  }
  50% {
    border-color: var(--p-accent);
    box-shadow:
      0 0 0 1px color-mix(in srgb, var(--p-accent) 65%, transparent),
      0 0 20px -4px color-mix(in srgb, var(--p-accent) 55%, transparent);
  }
}
.stream-arrow {
  display: inline-flex;
  color: var(--p-ink-4);
}
.stream-arrow .material-icons {
  font-size: 15px;
}
</style>
