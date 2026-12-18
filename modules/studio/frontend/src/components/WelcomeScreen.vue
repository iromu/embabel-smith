<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The studio's welcome screen: the canvas's own field — the same dotted surface the canvas draws —
  left empty, with a floating card over it whose hero is a generated agent-graph the brand mark and
  heading rise out of, and whose three doors each read as a row: author a spec from a description, a
  repository or documents, open one the store already holds behind a dialog rather than a wall of
  rows, or step aside to the canvas. The shell keeps the voice: what an open found is emitted for the
  shell to report, and only a successful open leaves the screen.
-->
<template>
  <div class="welcome" data-test="welcome-screen">
    <!-- The canvas field, empty. `.canvas-bg` is the canvas's own layer, so the empty canvas and
         the loaded one read as the same room; nothing queries the class, so reusing it is safe. -->
    <div class="canvas-bg" data-grain="0" aria-hidden="true"></div>

    <div class="welcome__scroller">
      <div class="float welcome__card">
        <!-- The hero: the generated agent-graph is the card's own backdrop, and the brand mark and
             heading rise out of its base through a scrim, so image and message read as one piece
             rather than a banner stacked over a form. The graph is decorative — hidden from assistive
             tech; the words carry the meaning. -->
        <div class="welcome__hero">
          <img class="welcome__hero-img" src="/welcome-screen.webp" alt="" aria-hidden="true" draggable="false" />
          <div class="welcome__hero-scrim" aria-hidden="true"></div>
          <div class="welcome__hero-content">
            <div class="welcome__eyebrow">
              <span class="brand__mark"></span>
              <span>Embabel studio</span>
            </div>
            <h1 class="welcome__title">Get started</h1>
            <p class="welcome__lede">
              The studio authors, builds and runs agent specs. Pick a door below — or step aside to
              the canvas whenever you like.
            </p>
          </div>
        </div>

        <div class="welcome__body">
          <div class="welcome__doors">
            <button class="welcome__door welcome__door--primary" data-test="welcome-build" @click="build">
              <span class="welcome__door-sw" style="background: var(--p-accent-soft); color: var(--p-accent)">
                <i class="material-icons">build</i>
              </span>
              <span class="welcome__door-t">
                <b>Build an agent or skill</b>
                <span>Describe it, point at a repository, or upload your documents</span>
              </span>
              <i class="material-icons welcome__door-go">arrow_forward</i>
            </button>

            <button class="welcome__door" data-test="welcome-open" :disabled="storeEmpty" @click="storeOpen = true">
              <span class="welcome__door-sw">
                <i class="material-icons">folder_open</i>
              </span>
              <span class="welcome__door-t">
                <b>Open stored packs</b>
                <span>{{ storeEmpty ? 'The store holds no packs yet' : `${storeCount} ${storeCount === 1 ? 'pack' : 'packs'} in the store` }}</span>
              </span>
              <i class="material-icons welcome__door-go">arrow_forward</i>
            </button>

            <button class="welcome__door" data-test="welcome-canvas" @click="toCanvas">
              <span class="welcome__door-sw">
                <i class="material-icons">account_tree</i>
              </span>
              <span class="welcome__door-t">
                <b>Continue on the canvas</b>
                <span>Step aside to the canvas, as it is</span>
              </span>
              <i class="material-icons welcome__door-go">arrow_forward</i>
            </button>
          </div>

          <div v-if="storeEmpty" class="note" data-test="welcome-empty">
            The store holds no packs yet. Build one above, or bring agents in from this computer with
            the upload button in the header.
          </div>
        </div>
      </div>
    </div>

    <q-dialog v-model="storeOpen">
      <q-card class="welcome__store">
        <q-card-section class="row items-center q-py-sm">
          <q-icon name="folder_open" size="20px" color="primary" />
          <div class="q-ml-sm text-subtitle1">Stored packs</div>
          <q-space />
          <q-btn flat dense round icon="close" color="negative" aria-label="Close stored packs" data-test="welcome-close" @click="storeOpen = false" />
        </q-card-section>
        <q-separator />

        <q-card-section class="welcome__list">
          <template v-if="storedPacks.length">
            <div class="eyebrow">Packs</div>
            <button
              v-for="p in storedPacks"
              :key="p.name"
              class="entry welcome__row"
              data-test="welcome-pack"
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
              class="entry welcome__row"
              data-test="welcome-agents-pack"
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
        </q-card-section>
      </q-card>
    </q-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'

import { storedAgentsPacks, storedPacks } from '../composables/useStudioData'
import { busy, openStoredAgentsPack, openStoredPack, type Report } from '../composables/usePackFiles'
import { state } from '../composables/useWorkspace'

const emit = defineEmits<{ opened: [report: Report] }>()
const router = useRouter()

const storeOpen = ref(false)
const storeEmpty = computed(() => storedPacks.value.length === 0 && storedAgentsPacks.value.length === 0)
const storeCount = computed(() => storedPacks.value.length + storedAgentsPacks.value.length)

function build(): void {
  void router.push('/author')
}

function toCanvas(): void {
  state.view = 'canvas'
}

/** An open the user asked for reports like the selector's, good or bad; only a success leaves the screen. */
async function open(name: string, agentsPack: boolean): Promise<void> {
  const r = await (agentsPack ? openStoredAgentsPack(name) : openStoredPack(name))
  storeOpen.value = false
  emit('opened', r)
  if (r.tone !== 'negative') state.view = 'canvas'
}
</script>

<style scoped>
.welcome {
  position: absolute;
  inset: 0;
}
.welcome__scroller {
  position: absolute;
  inset: 0;
  overflow-y: auto;
  display: flex;
  padding: 28px 20px;
}
/* The studio's floating card, centered in the field instead of anchored to a corner: `.float`
   keeps the look (blur, elevation, border), this keeps it in the scroll flow — a card taller than
   the window scrolls rather than clipping. `overflow: hidden` lets the brand edge clip to the
   card's corners. */
.welcome__card {
  position: relative;
  overflow: hidden;
  margin: auto;
  width: 100%;
  max-width: 640px;
  padding: 0 0 24px;
  display: flex;
  flex-direction: column;
}
/* The hero: the generated graph is the card's backdrop. The image and scrim fill it; the brand mark
   and heading sit in content anchored to its base, so the two read as one composed piece. */
.welcome__hero {
  position: relative;
  flex: none;
  height: 280px;
}
.welcome__hero-img {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: center;
}
/* The scrim melts the image into the card body below: clear over the graph at the top, deepening to
   the card's own dark navy at the base so the heading is legible and the seam disappears. */
.welcome__hero-scrim {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    180deg,
    transparent 0%,
    transparent 30%,
    color-mix(in srgb, var(--p-bg) 45%, transparent) 56%,
    color-mix(in srgb, var(--p-canvas) 90%, transparent) 80%,
    color-mix(in srgb, var(--p-canvas) 98%, transparent) 100%
  );
}
.welcome__hero-content {
  position: relative;
  z-index: 2;
  height: 100%;
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  gap: 8px;
  padding: 24px 32px;
}
/* The solid panel below the hero: the three doors and the empty-store note. */
.welcome__body {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 20px 32px 0;
}
/* The brand's own spectrum as a two-pixel edge — the card's one flourish, above the hero image. */
.welcome__card::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 2px;
  z-index: 3;
  background: linear-gradient(90deg, var(--brand-spectrum));
}
.welcome__eyebrow {
  display: flex;
  align-items: center;
  gap: 9px;
  font-family: var(--mono);
  font-size: 11px;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: var(--p-ink-2);
}
.welcome__title {
  margin: 0;
  font-size: 30px;
  font-weight: 600;
  letter-spacing: -0.015em;
  color: var(--p-ink);
}
.welcome__lede {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--p-ink-2);
  max-width: 58ch;
}
/* The three doors, each a row: an icon tile, what it does, and where it goes. */
.welcome__doors {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.welcome__door {
  display: flex;
  align-items: center;
  gap: 14px;
  width: 100%;
  padding: 12px 14px;
  border-radius: var(--r-md);
  border: 1px solid var(--p-line);
  background: transparent;
  text-align: left;
  cursor: pointer;
  font: inherit;
  color: inherit;
  transition:
    background var(--dur) var(--ease),
    border-color var(--dur) var(--ease);
}
.welcome__door:hover:not(:disabled) {
  background: rgba(255, 255, 255, 0.03);
  border-color: var(--p-line-3);
}
.welcome__door:disabled {
  opacity: 0.35;
  cursor: not-allowed;
}
/* The build door carries the accent: it is the path the studio exists for. */
.welcome__door--primary {
  border-color: color-mix(in srgb, var(--p-accent) 35%, transparent);
  background: color-mix(in srgb, var(--p-accent) 7%, transparent);
}
.welcome__door--primary:hover:not(:disabled) {
  background: color-mix(in srgb, var(--p-accent) 12%, transparent);
  border-color: color-mix(in srgb, var(--p-accent) 50%, transparent);
}
.welcome__door-sw {
  flex: none;
  width: 38px;
  height: 38px;
  border-radius: 9px;
  display: grid;
  place-items: center;
  background: var(--p-surface-3);
  color: var(--p-ink-2);
}
.welcome__door-sw i {
  font-size: 20px;
}
.welcome__door-t {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.welcome__door-t b {
  font-weight: 550;
  font-size: 13.5px;
  color: var(--p-ink);
}
.welcome__door-t span {
  font-size: 12px;
  line-height: 1.45;
  color: var(--p-ink-3);
}
.welcome__door-go {
  flex: none;
  font-size: 18px;
  color: var(--p-ink-4);
  transition:
    transform var(--dur) var(--ease),
    color var(--dur) var(--ease);
}
.welcome__door:hover:not(:disabled) .welcome__door-go {
  transform: translateX(3px);
  color: var(--p-ink-2);
}
.welcome__door--primary .welcome__door-go {
  color: var(--p-accent);
}
/* The store's wall of rows lives behind a dialog; the list scrolls rather than stretching the card. */
.welcome__store {
  width: 520px;
  max-width: 92vw;
}
.welcome__list {
  max-height: 60vh;
  overflow-y: auto;
  padding-top: 6px;
}
.welcome__list .eyebrow {
  margin: 8px 0 2px;
}
/* The rail's entry rows, but a press opens rather than drags. */
.welcome__row {
  width: 100%;
  text-align: left;
  background: transparent;
  font: inherit;
  color: var(--p-ink);
  cursor: pointer;
}
.welcome__row:hover {
  background: var(--p-surface-2);
  border-color: var(--p-line);
}
.welcome__row:disabled {
  opacity: 0.55;
  cursor: default;
}
</style>
