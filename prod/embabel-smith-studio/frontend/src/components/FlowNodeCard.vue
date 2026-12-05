<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  One graph node: what it is (kind, title), what it does (desc), what it consumes and produces
  (its ports), and how it is currently doing (badge + progress). The ports are Vue Flow handles,
  so the edges land on the rows they describe rather than on the card's edge.
-->
<template>
  <div class="node" :data-state="data.state" :data-kind="data.kind" :style="{ '--cat': kindColor(data.kind) }">
    <span v-if="data.state === 'planned'" class="node__badge">planned</span>
    <span v-else-if="data.state === 'running'" class="node__badge node__badge--q">running</span>
    <div class="clip">
      <div class="node__top"></div>
      <div class="node__head">
        <span class="node__glyph"><i class="material-icons">{{ NODE_GLYPH[data.kind as Kind] }}</i></span>
        <b>{{ data.title }}</b>
        <span class="node__kind">{{ data.kind }}</span>
      </div>
      <div class="node__body">
        <div class="node__desc">{{ data.desc }}</div>
        <div v-for="[k, v] in data.meta" :key="k" class="meta-row">
          <span>{{ k }}</span><b>{{ v }}</b>
        </div>
        <div v-for="p in data.in" :key="p.id" class="node__row">
          <Handle :id="p.id" type="target" :position="Position.Left" :style="{ '--port': portColor(p.kind) }" />
          <label>{{ p.label }}</label>
        </div>
        <div v-for="p in data.out" :key="p.id" class="node__out">
          <Handle :id="p.id" type="source" :position="Position.Right" :style="{ '--port': portColor(p.kind) }" />
          <span>{{ p.label }}</span>
        </div>
        <div class="node__chips">
          <span v-for="c in data.chips" :key="c" class="nchip" :class="c === 'no tools' ? 'nchip--warn' : ''">{{ c }}</span>
        </div>
        <div v-if="data.warn" class="node__warn">
          <i class="material-icons">warning_amber</i>{{ data.warn }}
        </div>
      </div>
      <div class="node__prog"><i :style="{ width: Math.round(data.prog * 100) + '%' }"></i></div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { Handle, Position } from '@vue-flow/core'
import { NODE_GLYPH, PORT_COLOR, kindColor } from '../workspace/model'
import type { Kind, NodeData, PortKind } from '../workspace/model'

defineProps<{ data: NodeData }>()

function portColor(value: unknown): string {
  return typeof value === 'string' && value in PORT_COLOR ? PORT_COLOR[value as PortKind] : 'var(--p-ink-3)'
}
</script>
