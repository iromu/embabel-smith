<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <q-btn flat dense round icon="help_outline" class="hbtn" aria-label="Keyboard shortcuts" :aria-expanded="open">
    <q-menu v-model="open" anchor="bottom end" self="top end" :offset="[0, 6]" style="width: 288px; padding: 12px 14px">
      <div class="eyebrow" style="margin-bottom: 8px">Shortcuts</div>
      <div v-for="k in SHORTCUTS" :key="k[0]" class="kv" style="margin-bottom: 3px">
        <span>{{ k[1] }}</span><b>{{ k[0] }}</b>
      </div>
    </q-menu>
  </q-btn>
</template>

<script setup lang="ts">
import { ref } from 'vue'

/** Owned so the trigger can say whether its menu is open, which Quasar's uncontrolled popup cannot. */
const open = ref(false)

const SHORTCUTS: Array<[string, string]> = [
  ['R', 'Run the selected agent'],
  ['P', 'Highlight the plan'],
  ['Esc', 'Deselect, or give back the window'],
  ['F', 'Fit the graph'],
  ['+ / −', 'Zoom in and out'],
  ['drag', 'Pan the canvas'],
]
</script>
