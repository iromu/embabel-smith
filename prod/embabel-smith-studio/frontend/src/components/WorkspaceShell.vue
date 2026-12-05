<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  Pass-through kept for the panes that still wrap their surface in a shell; the workspace chrome
  lives in the app root (src/App.vue). Slots mirror the old contract so existing pane markup
  renders unchanged.
-->
<template>
  <div class="workspace-shell-passthrough">
    <slot name="stage" />
    <slot />
    <slot name="footer" />
    <slot name="rail-foot" :rail="rail" />
  </div>
</template>

<script setup lang="ts">
export type RailId = 'pack' | 'runs' | 'settings'

defineProps<{ rail?: RailId; open?: boolean }>()
defineEmits<{ (e: 'update:rail', rail: RailId): void; (e: 'update:open', open: boolean): void }>()
</script>

<style scoped>
.workspace-shell-passthrough {
  display: contents;
}
</style>
