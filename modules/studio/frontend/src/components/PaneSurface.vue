<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The panes' route made visible inside the shell. Nothing rendered a router-view, so the thirteen
  panes were unreachable while still being the only UI for those capabilities; this is the surface
  that mounts one over the canvas. It exists only on a pane route — the canvas routes carry
  meta.canvas and show no surface element at all — and it is the shell's own chrome around the
  pane: the header and status bar stay the shell's, the pane scrolls inside the body.

  Styling is the proto's floating-surface vocabulary (.float carries the card, the blur, the
  elevation); the scoped block below adds only the geometry the proto has no rule for.
-->
<template>
  <section v-if="open" class="float psurface" role="region" :aria-label="'Pane: ' + label" tabindex="-1">
    <header class="psurface__h">
      <i class="material-icons" style="font-size: 16px; color: var(--p-ink-3)">dashboard</i>
      <b class="psurface__t">{{ label }}</b>
      <span class="psurface__p">{{ route.path }}</span>
      <button class="ib" aria-label="Close pane" @click="close">
        <i class="material-icons">close</i>
      </button>
    </header>
    <div class="psurface__b">
      <!-- Every pane is rooted in <q-page>, which renders nothing without a QLayout/QPageContainer
           above it (the pane tests wrap their subject in exactly this pair). `container` keeps the
           layout inside this box: it scrolls here rather than coupling to the window, which is the
           frame invariant the shell owns. -->
      <q-layout container>
        <q-page-container>
          <router-view />
        </q-page-container>
      </q-layout>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { state } from '../composables/useWorkspace'
import { isTypingTarget } from '../workspace/keys'

const route = useRoute()
const router = useRouter()

/** A matched route that is not one of the shell's canvas routes is a pane, and a pane gets a surface. */
const open = computed(() => route.matched.length > 0 && !route.meta.canvas)
const label = computed(() => String(route.name ?? route.path.replace(/^\//, '')))

function close(): void {
  void router.push('/')
}

/**
 * Escape is the dismissal the shell's other floating surfaces answer to. It stays with a focused
 * field, and it stays with the inspector while a node is selected — the canvas clears that first,
 * and one key closes one thing.
 */
function onEscape(event: KeyboardEvent): void {
  if (event.key !== 'Escape' || !open.value) return
  if (isTypingTarget(event.target)) return
  if (state.selected) return
  close()
}

onMounted(() => window.addEventListener('keydown', onEscape))
onBeforeUnmount(() => window.removeEventListener('keydown', onEscape))
</script>

<style scoped>
/* Anchored inside the stage, clear of the icon rail on the left, so the canvas keeps its rect and
   the rail stays reachable above it. z-index sits over the shell's floats; the route path in the
   header says which deep link this is, which is what the surface is for. */
.psurface {
  left: 66px;
  right: 14px;
  top: 14px;
  bottom: 14px;
  z-index: 26;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.psurface__h {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 8px 8px 11px;
  border-bottom: 1px solid var(--p-line);
}
.psurface__t {
  font-size: 12.5px;
  font-weight: 600;
}
.psurface__p {
  flex: 1;
  font-family: var(--mono);
  font-size: 10.5px;
  color: var(--p-ink-4);
}
.psurface__b {
  flex: 1;
  min-height: 0;
  overflow: auto;
}
</style>
