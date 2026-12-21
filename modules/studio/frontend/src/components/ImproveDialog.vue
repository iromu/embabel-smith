<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The preview dialog behind every Improve button: it revises the text it was opened with on the
  chosen model and shows the result beside the original, so the author decides before anything is
  filled in. Accepting emits the revision; the caller decides where it lands. Changing the model
  re-runs, so the two panes always agree with the selector.
-->
<template>
  <q-dialog :model-value="modelValue" @update:model-value="emit('update:modelValue', $event)">
    <q-card class="improve">
      <q-card-section class="row items-center q-py-sm q-gutter-sm">
        <q-icon name="auto_awesome" size="20px" color="primary" />
        <div>
          <div class="text-subtitle1">{{ title }}</div>
          <div class="text-caption text-grey">review the revision, then accept or discard it</div>
        </div>
        <q-space />
        <ModelSelect v-model="model" data-test="improve-model" />
        <q-btn flat dense round icon="close" color="negative" aria-label="Close improve dialog" @click="close" />
      </q-card-section>
      <q-separator />

      <q-card-section class="improve__body">
        <div class="improve__pane">
          <div class="improve__pane-h">current</div>
          <pre class="improve__text" data-test="improve-original">{{ original }}</pre>
        </div>
        <div class="improve__pane improve__pane--new">
          <div class="improve__pane-h">
            <span>improved</span>
            <q-btn
              flat
              dense
              size="12px"
              icon="refresh"
              aria-label="Improve again"
              :loading="loading"
              :disable="loading"
              @click="run"
            />
          </div>
          <div v-if="loading" class="improve__state">
            <q-spinner color="primary" size="1.6em" />
            <span>revising…</span>
          </div>
          <div v-else-if="error" class="improve__state improve__state--error" data-test="improve-error">
            {{ error }}
          </div>
          <pre v-else class="improve__text" data-test="improve-result">{{ improved }}</pre>
        </div>
      </q-card-section>
      <q-separator />

      <q-card-section class="row items-center q-py-sm q-gutter-sm">
        <q-space />
        <q-btn flat label="Discard" color="grey" data-test="improve-discard" @click="close" />
        <q-btn
          label="Accept"
          color="positive"
          :disable="improved === null || loading"
          data-test="improve-accept"
          @click="accept"
        />
      </q-card-section>
    </q-card>
  </q-dialog>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue'

import { improveText } from '../api/client'
import type { ImproveKind } from '../api/types'
import ModelSelect from './ModelSelect.vue'

const props = defineProps<{
  modelValue: boolean
  kind: ImproveKind
  original: string
  title: string
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  accept: [text: string]
}>()

const model = ref<string | undefined>(undefined)
const improved = ref<string | null>(null)
const loading = ref(false)
const error = ref<string | null>(null)

async function run(): Promise<void> {
  loading.value = true
  error.value = null
  improved.value = null
  try {
    const res = await improveText({ text: props.original, kind: props.kind, model: model.value })
    if (res.improved !== null) improved.value = res.improved
    else error.value = res.error ?? 'The model returned no revision.'
  } catch (e) {
    error.value = e instanceof Error ? e.message : String(e)
  } finally {
    loading.value = false
  }
}

function close(): void {
  emit('update:modelValue', false)
}

function accept(): void {
  if (improved.value === null) return
  emit('accept', improved.value)
  close()
}

// Opening previews the revision straight away; a model change re-runs so the panes stay truthful.
watch(
  () => props.modelValue,
  (open) => {
    if (open) void run()
  },
)

watch(model, () => {
  if (props.modelValue) void run()
})
</script>

<style scoped>
.improve {
  width: 80vw;
  /* Quasar clamps non-maximized dialog cards; mirroring the width defeats the clamp */
  max-width: 80vw;
  height: 70vh;
  display: flex;
  flex-direction: column;
}

.improve__body {
  flex: 1;
  min-height: 0;
  display: flex;
  gap: 12px;
}

.improve__pane {
  flex: 1;
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid var(--tint-line);
  border-radius: 8px;
  overflow: hidden;
}

.improve__pane--new {
  border-color: color-mix(in srgb, var(--q-primary) 45%, var(--tint-line));
}

.improve__pane-h {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 6px 10px;
  font-size: 11px;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--text-muted);
  border-bottom: 1px solid var(--tint-line);
  background: var(--tint-soft);
}

.improve__text {
  flex: 1;
  min-height: 0;
  margin: 0;
  padding: 10px 12px;
  overflow: auto;
  font-family: var(--mono);
  font-size: 12.5px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--text-strong);
}

.improve__state {
  flex: 1;
  min-height: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  color: var(--text-muted);
  font-size: 13px;
}

.improve__state--error {
  color: var(--p-hot);
  padding: 12px;
  text-align: center;
}
</style>
