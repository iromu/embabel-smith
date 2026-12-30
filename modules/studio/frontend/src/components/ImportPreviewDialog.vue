<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  What a picked folder will store, before anything is stored: the folder's tree with every directory
  the upload endpoint will read as a multi-agent-spec or a single agent marked, the counts behind those
  marks, and the confirm the import waits on. Nothing here uploads — the toolbar acts on `confirm`.
-->
<template>
  <q-dialog :model-value="modelValue" @update:model-value="onDialogUpdate">
    <q-card class="import-preview">
      <q-card-section class="row items-center q-py-sm">
        <q-icon name="upload_file" size="20px" color="primary" />
        <div class="q-ml-sm text-subtitle1 row items-center q-gutter-xs">
          <span>{{ preview?.root.name ?? 'Folder' }}</span>
          <q-badge v-if="rootAnnotation !== undefined" :color="rootAnnotation === 'multi-agent-spec' ? 'primary' : 'secondary'" :label="kindLabel(rootAnnotation)" />
        </div>
        <q-space />
        <q-btn flat dense round icon="close" color="negative" aria-label="Close import preview" @click="cancel" />
      </q-card-section>
      <q-separator />

      <div class="import-preview__body">
        <div class="import-preview__tree" data-test="import-preview-tree">
          <template v-for="row in rows" :key="row.node.path">
            <button
              v-if="row.node.kind === 'dir'"
              class="import-preview__row import-preview__row--dir"
              :style="{ paddingLeft: `${12 + row.depth * 18}px` }"
              @click="toggle(row.node.path)"
            >
              <q-icon :name="isCollapsed(row.node.path) ? 'chevron_right' : 'expand_more'" size="18px" />
              <q-icon name="folder" size="18px" />
              <span class="import-preview__name">{{ row.node.name }}</span>
              <q-badge
                v-if="row.node.annotation !== undefined"
                :color="row.node.annotation === 'multi-agent-spec' ? 'primary' : 'secondary'"
                :label="kindLabel(row.node.annotation)"
              />
            </button>
            <div v-else class="import-preview__row" :style="{ paddingLeft: `${12 + row.depth * 18}px` }">
              <span class="import-preview__indent" />
              <q-icon name="description" size="18px" />
              <span class="import-preview__name import-preview__name--file">{{ row.node.name }}</span>
            </div>
          </template>
        </div>
        <div class="import-preview__created">
          <div class="import-preview__created-title">What will be created</div>
          <div v-if="created.length > 0" class="import-preview__created-list">
            <div v-for="item in created" :key="item.path">
              <div class="import-preview__created-row">
                <q-badge :color="item.kind === 'multi-agent-spec' ? 'primary' : 'secondary'" :label="kindLabel(item.kind)" />
                <span class="import-preview__created-name">{{ item.name }}</span>
                <span v-if="item.kind === 'agent'" class="import-preview__created-meta">{{ metaOf(item.steps, item.hasSkills) }}</span>
              </div>
              <template v-if="item.kind === 'multi-agent-spec'">
                <div
                  v-for="(member, index) in item.members"
                  :key="index"
                  class="import-preview__created-row import-preview__created-row--member"
                >
                  <span class="import-preview__created-name">{{ member.name }}</span>
                  <span class="import-preview__created-meta">{{ metaOf(member.steps, member.hasSkills) }}</span>
                </div>
              </template>
            </div>
          </div>
          <div v-else class="import-preview__created-empty text-caption text-grey q-pa-md">Nothing will be created.</div>
          <div class="import-preview__totals text-caption text-grey" data-test="import-preview-summary">{{ summary }}</div>
        </div>
      </div>
      <q-separator />

      <q-card-section class="row items-center q-gutter-sm q-py-sm">
        <span v-if="nothingToImport" class="text-caption text-grey">No agent specs in this folder — there is nothing to import.</span>
        <q-space />
        <q-btn flat label="Cancel" color="negative" data-test="import-preview-cancel" @click="cancel" />
        <q-btn label="Import" color="positive" data-test="import-preview-confirm" :disable="nothingToImport" @click="emit('confirm')" />
      </q-card-section>
    </q-card>
  </q-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'

import type { ImportPreview, PreviewNode } from '../workspace/importPreview'

const props = defineProps<{
  modelValue: boolean
  preview: ImportPreview | null
}>()

const emit = defineEmits<{
  confirm: []
  cancel: []
}>()

interface PreviewRow {
  node: PreviewNode
  depth: number
}

// Dirs start expanded: the marks are the point of the preview, and hiding them behind clicks would
// hide the answer. Re-opening resets the set — a stale path would otherwise collapse a same-named
// dir in the new tree.
const collapsed = ref(new Set<string>())

const rows = computed<PreviewRow[]>(() => {
  const out: PreviewRow[] = []
  const walk = (node: PreviewNode, depth: number): void => {
    out.push({ node, depth })
    if (node.kind === 'dir' && !collapsed.value.has(node.path)) {
      for (const child of node.children) walk(child, depth + 1)
    }
  }
  const root = props.preview?.root
  if (root !== undefined && root.kind === 'dir') {
    for (const child of root.children) walk(child, 0)
  }
  return out
})

const summary = computed(() => {
  const p = props.preview
  if (p === null) return ''
  const specs = `${p.multiAgentSpecs} multi-agent${p.multiAgentSpecs === 1 ? '' : 's'}`
  const agents = `${p.agents} single agent${p.agents === 1 ? '' : 's'}`
  const total = `${p.totalAgents} agent${p.totalAgents === 1 ? '' : 's'} in total`
  const files = `${p.files} file${p.files === 1 ? '' : 's'}`
  return `${specs} · ${agents} · ${total} · ${files}`
})

const created = computed(() => props.preview?.created ?? [])

/** The badges and counts speak the user's words: the wire's 'multi-agent-spec' reads as multi-agent. */
function kindLabel(kind: 'multi-agent-spec' | 'agent'): string {
  return kind === 'multi-agent-spec' ? 'multi-agent' : kind
}

function metaOf(steps: number, hasSkills: boolean): string {
  return `${steps} step${steps === 1 ? '' : 's'} · ${hasSkills ? 'has skills' : 'no skills'}`
}

const nothingToImport = computed(
  () => props.preview === null || (props.preview.multiAgentSpecs === 0 && props.preview.agents === 0),
)

// The tree lists the root's children, so when the picked folder itself is the multi-agent-spec (or an
// agent) its mark would otherwise never render — the title carries it instead.
const rootAnnotation = computed(() => {
  const root = props.preview?.root
  return root !== undefined && root.kind === 'dir' ? root.annotation : undefined
})

function isCollapsed(path: string): boolean {
  return collapsed.value.has(path)
}

function toggle(path: string): void {
  if (collapsed.value.has(path)) collapsed.value.delete(path)
  else collapsed.value.add(path)
}

function cancel(): void {
  emit('cancel')
}

function onDialogUpdate(value: boolean): void {
  // Backdrop and escape are cancels: nothing was confirmed, so the pick is discarded.
  if (!value) emit('cancel')
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) collapsed.value = new Set()
  },
)
</script>

<style scoped>
.import-preview {
  width: 900px;
  /* Quasar 2.36 clamps every non-maximized dialog card to 560px; mirroring width defeats the clamp */
  max-width: 92vw;
}

.import-preview__body {
  display: flex;
  align-items: stretch;
}

.import-preview__tree {
  flex: 1 1 auto;
  min-width: 0;
  max-height: 55vh;
  overflow-y: auto;
  padding: 6px 0;
}

.import-preview__created {
  flex: 0 0 300px;
  display: flex;
  flex-direction: column;
  max-height: 55vh;
  border-left: 1px solid var(--tint-soft);
}

.import-preview__created-title {
  padding: 8px 12px 4px;
  font-size: 13px;
  font-weight: 600;
}

.import-preview__created-list {
  flex: 1;
  overflow-y: auto;
  padding: 2px 0;
}

.import-preview__created-row {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 3px 12px;
}

/* Members hang under the spec's row: the badge column is the spec's, the name column is shared. */
.import-preview__created-row--member {
  padding-left: 30px;
}

.import-preview__created-name {
  flex: 1;
  min-width: 0;
  font-family: var(--mono);
  font-size: 12.5px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.import-preview__created-meta {
  color: var(--text-muted);
  font-size: 12px;
  white-space: nowrap;
}

.import-preview__created-empty {
  flex: 1;
}

.import-preview__totals {
  padding: 8px 12px;
  border-top: 1px solid var(--tint-soft);
}

.import-preview__row {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  padding: 3px 12px;
  border: 0;
  background: transparent;
  color: var(--text-strong, #e2e8f0);
  font: inherit;
  text-align: left;
}

.import-preview__row--dir {
  cursor: pointer;
}

.import-preview__row--dir:hover {
  background: var(--tint-soft);
}

.import-preview__indent {
  flex: none;
  width: 18px;
}

.import-preview__name {
  font-family: var(--mono);
  font-size: 12.5px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.import-preview__name--file {
  color: var(--text-muted);
}
</style>
