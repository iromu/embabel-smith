<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0
-->
<template>
  <div class="empty-state" :data-test="dataTest">
    <div class="empty-state__icon">
      <q-icon :name="icon" size="30px" />
    </div>
    <div class="empty-state__title">{{ title }}</div>
    <p v-if="hint" class="empty-state__hint">{{ hint }}</p>
    <slot name="action" />
  </div>
</template>

<script setup lang="ts">
// A consistent, centered empty state: a tinted icon tile, a short title, an optional hint, and an
// optional action slot. Replaces the old bare "No X yet." caption lines so empty panes read as
// intentional rather than broken.
withDefaults(
  defineProps<{
    icon: string
    title: string
    hint?: string
    dataTest?: string
  }>(),
  { hint: '', dataTest: '' },
)
</script>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 40px 24px;
  text-align: center;
}

.empty-state__icon {
  width: 56px;
  height: 56px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 16px;
  background: var(--tint-soft);
  border: 1px solid var(--tint-line);
  color: var(--tint-text);
  margin-bottom: 6px;
}

.empty-state__title {
  /* 15.5px is the sheet's panel-title size (.gen__h h2); 15px was off the scale */
  font-size: 15.5px;
  font-weight: 600;
  color: var(--text-strong, #e2e8f0);
}

.empty-state__hint {
  font-size: 13px;
  color: var(--text-muted);
  max-width: 46ch;
  line-height: 1.5;
  margin: 0;
}
</style>
