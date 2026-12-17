<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The studio's first screen: the canvas's own field — the same dotted surface the canvas draws —
  left empty, with the studio's floating card over it offering the doors: author a spec from a
  description or documents, open one the store already holds, or step aside to the canvas. The
  shell keeps the voice: what an open found is emitted for the shell to report, and only a
  successful open leaves the screen.
-->
<template>
  <div class="start" data-test="start-splash">
    <!-- The canvas field, empty. `.canvas-bg` is the canvas's own layer, so the empty canvas and
         the loaded one read as the same room; nothing queries the class, so reusing it is safe. -->
    <div class="canvas-bg" data-grain="0" aria-hidden="true"></div>

    <div class="start__scroller">
      <div class="float start__card">
        <div class="start__eyebrow">
          <span class="brand__mark"></span>
          <span>Embabel studio</span>
        </div>

        <h1 class="start__title">Get started</h1>
        <p class="start__lede">
          The studio authors, builds and runs agent specs. Build one from a description or your own
          documents, open a pack the store already holds, or step aside to the canvas.
        </p>

        <div class="start__actions">
          <button class="cbtn cbtn--go" data-test="start-build" @click="build">
            <i class="material-icons">build</i>Build an agent or skill
          </button>
          <button class="cbtn start__plain" data-test="start-canvas" @click="toCanvas">
            <i class="material-icons">account_tree</i>Continue on the canvas
          </button>
        </div>

        <div class="start__store">
          <template v-if="storedPacks.length">
            <div class="eyebrow">Stored packs</div>
            <button
              v-for="p in storedPacks"
              :key="p.name"
              class="entry start__row"
              data-test="start-pack"
              :data-pack="p.name"
              :disabled="busy === 'open'"
              @click="open(p.name, false)"
            >
              <span class="entry__sw" style="background: color-mix(in srgb, var(--p-accent) 20%, transparent)">
                <i class="material-icons">inventory_2</i>
              </span>
              <span class="entry__t">
                <b>{{ p.name }}</b>
                <span>{{ p.goal ? `goal ${p.goal}` : 'no exported goal' }} · {{ p.steps }} {{ p.steps === 1 ? 'step' : 'steps' }}</span>
              </span>
              <i class="material-icons entry__go">open_in_new</i>
            </button>
          </template>

          <template v-if="storedAgentsPacks.length">
            <div class="eyebrow">Agents-packs</div>
            <button
              v-for="p in storedAgentsPacks"
              :key="p.name"
              class="entry start__row"
              data-test="start-agents-pack"
              :data-pack="p.name"
              :disabled="busy === 'open'"
              @click="open(p.name, true)"
            >
              <span class="entry__sw" style="background: color-mix(in srgb, var(--p-warn) 20%, transparent)">
                <i class="material-icons">hub</i>
              </span>
              <span class="entry__t">
                <b>{{ p.name }}</b>
                <span>{{ p.agentCount }} {{ p.agentCount === 1 ? 'agent' : 'agents' }} · multi-agent canvas</span>
              </span>
              <i class="material-icons entry__go">open_in_new</i>
            </button>
          </template>

          <div v-if="!storedPacks.length && !storedAgentsPacks.length" class="note" data-test="start-empty">
            The store holds no packs yet. Build one above, or bring agents in from this computer with
            the upload button in the header.
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router'

import { storedAgentsPacks, storedPacks } from '../composables/useStudioData'
import { busy, openStoredAgentsPack, openStoredPack, type Report } from '../composables/usePackFiles'
import { state } from '../composables/useWorkspace'

const emit = defineEmits<{ opened: [report: Report] }>()
const router = useRouter()

function build(): void {
  void router.push('/author')
}

function toCanvas(): void {
  state.view = 'canvas'
}

/** An open the user asked for reports like the selector's, good or bad; only a success leaves the screen. */
async function open(name: string, agentsPack: boolean): Promise<void> {
  const r = await (agentsPack ? openStoredAgentsPack(name) : openStoredPack(name))
  emit('opened', r)
  if (r.tone !== 'negative') state.view = 'canvas'
}
</script>

<style scoped>
.start {
  position: absolute;
  inset: 0;
}
.start__scroller {
  position: absolute;
  inset: 0;
  overflow-y: auto;
  display: flex;
  padding: 28px 20px;
}
/* The studio's floating card, centered in the field instead of anchored to a corner: `.float`
   keeps the look (blur, elevation, border), this keeps it in the scroll flow — a card taller than
   the window scrolls rather than clipping. */
.start__card {
  position: relative;
  margin: auto;
  width: 100%;
  max-width: 620px;
  padding: 26px 28px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.start__eyebrow {
  display: flex;
  align-items: center;
  gap: 9px;
  font-family: var(--mono);
  font-size: 11px;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: var(--p-ink-3);
}
.start__title {
  margin: 0;
  font-size: 24px;
  font-weight: 600;
  color: var(--p-ink);
}
.start__lede {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--p-ink-3);
  max-width: 58ch;
}
.start__actions {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 4px;
}
/* The shell's buttons are sized for toolbars; the splash gives them a hand's width more. */
.start__plain {
  height: 34px;
  padding: 0 14px;
  font-size: 13px;
  border-color: var(--p-line);
}
.start__actions .cbtn--go {
  height: 34px;
  font-size: 13px;
}
.start__store {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 10px;
}
.start__store .eyebrow {
  margin: 8px 0 2px;
}
/* The rail's entry rows, but a press opens rather than drags. */
.start__row {
  width: 100%;
  text-align: left;
  background: transparent;
  font: inherit;
  color: var(--p-ink);
  cursor: pointer;
}
.start__row:hover {
  background: var(--p-surface-2);
  border-color: var(--p-line);
}
.start__row:disabled {
  opacity: 0.55;
  cursor: default;
}
</style>
