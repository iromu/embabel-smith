<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The SKILL box's editor: every file a stored pack carries for one skill — its SKILL.md, the other
  markdown documents, the JavaScript scripts — listed with SKILL.md first and edited in a
  syntax-highlighted CodeMirror. The inspector is far too narrow to type code in, so this opens as a
  wide dialog. Files come from the database (captured at import), and Save writes one file back.
-->
<template>
  <q-dialog :model-value="modelValue" :persistent="dirty" @update:model-value="onDialogUpdate">
    <q-card class="skill-editor">
      <q-card-section class="row items-center q-py-sm">
        <q-icon name="menu_book" size="20px" color="primary" />
        <div class="q-ml-sm">
          <div class="text-subtitle1">{{ skill }}</div>
          <div class="text-caption text-grey">skill files · {{ pack }}</div>
        </div>
        <q-space />
        <q-badge v-if="dirty" color="warning" label="unsaved" />
        <q-btn flat dense round icon="close" color="negative" aria-label="Close skill file editor" @click="tryClose" />
      </q-card-section>
      <q-separator />

      <q-card-section class="q-pa-none skill-editor__fill">
        <div class="skill-editor__body">
          <div v-if="showEmptyState" class="skill-editor__empty">
            <EmptyState
              icon="folder_off"
              title="No files stored"
              hint="This pack carries no captured skill files. Re-import the pack from its folder to capture its skills/ directory."
            />
          </div>
          <template v-else>
            <div class="skill-editor__list" data-test="skill-file-list">
              <div v-if="loading" class="note q-pa-md">Loading…</div>
              <div v-else-if="loadError" class="skill-editor__error q-pa-md">{{ loadError }}</div>
              <template v-else>
                <button
                  v-for="f in sortedFiles"
                  :key="f.path"
                  class="skill-editor__file"
                  :class="{ 'skill-editor__file--active': f.path === activePath }"
                  :data-test="'skill-file:' + f.path"
                  @click="select(f)"
                >
                  <span class="skill-editor__file-name">{{ relativePath(f.path) }}</span>
                  <span class="skill-editor__file-ext">{{ extOf(f.path) }}</span>
                </button>
              </template>
            </div>

            <div class="skill-editor__code">
              <CodeEditor
                v-if="activePath !== null"
                :content="draft"
                :lang="lang"
                data-test="skill-code-editor"
                @update:content="onEdit"
              />
              <div v-else class="skill-editor__placeholder">Select a file to edit it.</div>
            </div>
          </template>
        </div>
      </q-card-section>
      <q-separator />

      <q-card-section class="row items-center q-py-sm q-gutter-sm">
        <template v-if="confirmDiscard">
          <span class="text-caption">Discard the unsaved changes to {{ relativePath(activePath ?? '') }}?</span>
          <q-space />
          <q-btn dense flat label="Keep editing" color="primary" @click="confirmDiscard = false" />
          <q-btn dense flat label="Discard" color="negative" @click="discardAndClose" />
        </template>
        <template v-else>
          <span v-if="saveError" class="text-caption text-negative">{{ saveError }}</span>
          <span v-else-if="savedFlash" class="text-caption text-positive">{{ savedFlash }}</span>
          <q-space />
          <q-btn
            label="Improve"
            color="primary"
            flat
            icon="auto_awesome"
            data-test="skill-file-improve"
            :disable="!canImprove"
            @click="improveOpen = true"
          />
          <q-btn
            label="Save"
            color="positive"
            data-test="skill-file-save"
            :disable="!dirty || saving || activePath === null"
            :loading="saving"
            @click="save"
          />
        </template>
      </q-card-section>
    </q-card>
  </q-dialog>

  <ImproveDialog
    v-model="improveOpen"
    :kind="improveKind"
    :original="draft"
    :title="'Improve ' + (activePath !== null ? relativePath(activePath) : 'file')"
    @accept="onImproveAccept"
  />
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'

import { getSkillFiles, saveSkillFile } from '../api/client'
import type { ImproveKind, SkillFile } from '../api/types'
import CodeEditor from './CodeEditor.vue'
import type { EditorLang } from './CodeEditor.vue'
import EmptyState from './EmptyState.vue'
import ImproveDialog from './ImproveDialog.vue'

const props = defineProps<{
  modelValue: boolean
  pack: string
  skill: string
}>()

const emit = defineEmits<{ 'update:modelValue': [value: boolean] }>()

const files = ref<SkillFile[]>([])
const activePath = ref<string | null>(null)
const draft = ref('')
const loading = ref(false)
const loadError = ref<string | null>(null)
const saving = ref(false)
const saveError = ref<string | null>(null)
const savedFlash = ref('')
const confirmDiscard = ref(false)
const improveOpen = ref(false)

/** SKILL.md leads the list; the rest follow in path order. */
const sortedFiles = computed(() =>
  [...files.value].sort((a, b) => {
    const aTop = baseName(a.path) === 'SKILL.md' ? 0 : 1
    const bTop = baseName(b.path) === 'SKILL.md' ? 0 : 1
    return aTop !== bTop ? aTop - bTop : a.path.localeCompare(b.path)
  }),
)

const active = computed(() => files.value.find((f) => f.path === activePath.value) ?? null)
const storedContent = computed(() => active.value?.content ?? '')
const dirty = computed(() => activePath.value !== null && draft.value !== storedContent.value)
const lang = computed<EditorLang>(() => (activePath.value === null ? 'text' : langForPath(activePath.value)))
// A pack with nothing captured is one centered message, not an empty list beside an empty editor.
const showEmptyState = computed(() => !loading.value && !loadError.value && sortedFiles.value.length === 0)
// JavaScript files are improved as scripts; markdown and plain text as skill documents.
const improveKind = computed<ImproveKind>(() => (lang.value === 'javascript' ? 'script' : 'skill'))
const canImprove = computed(() => activePath.value !== null && draft.value.trim() !== '')

function baseName(path: string): string {
  const cut = path.lastIndexOf('/')
  return cut === -1 ? path : path.slice(cut + 1)
}

function skillPrefix(): string {
  return `skills/${props.skill}/`
}

function relativePath(path: string): string {
  return path.startsWith(skillPrefix()) ? path.slice(skillPrefix().length) : path
}

function extOf(path: string): string {
  const name = baseName(path)
  const dot = name.lastIndexOf('.')
  return dot === -1 ? '' : name.slice(dot + 1)
}

function langForPath(path: string): EditorLang {
  const name = baseName(path).toLowerCase()
  if (name.endsWith('.md')) return 'markdown'
  if (name.endsWith('.js') || name.endsWith('.mjs') || name.endsWith('.cjs')) return 'javascript'
  return 'text'
}

function select(f: SkillFile): void {
  activePath.value = f.path
  draft.value = f.content
  confirmDiscard.value = false
  saveError.value = null
  savedFlash.value = ''
}

function onEdit(value: string): void {
  draft.value = value
  savedFlash.value = ''
}

// Accepting fills the draft in place; the author still saves the file themselves.
function onImproveAccept(text: string): void {
  draft.value = text
  savedFlash.value = ''
}

async function load(): Promise<void> {
  loading.value = true
  loadError.value = null
  saveError.value = null
  savedFlash.value = ''
  confirmDiscard.value = false
  try {
    const res = await getSkillFiles(props.pack)
    if (!res.ok) {
      loadError.value = res.error ?? "The pack's skill files could not be read."
      files.value = []
      activePath.value = null
      draft.value = ''
      return
    }
    files.value = res.files.filter((f) => f.path.startsWith(skillPrefix()))
    const preferred =
      sortedFiles.value.find((f) => baseName(f.path) === 'SKILL.md') ?? sortedFiles.value[0]
    if (preferred) select(preferred)
    else {
      activePath.value = null
      draft.value = ''
    }
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : String(e)
    files.value = []
    activePath.value = null
    draft.value = ''
  } finally {
    loading.value = false
  }
}

async function save(): Promise<void> {
  if (activePath.value === null || saving.value || !dirty.value) return
  saving.value = true
  saveError.value = null
  const path = activePath.value
  try {
    const res = await saveSkillFile(props.pack, path, draft.value)
    if (!res.ok) {
      saveError.value = res.error ?? 'The file could not be stored.'
      return
    }
    files.value = files.value.map((f) => (f.path === path ? { ...f, content: draft.value } : f))
    savedFlash.value = 'Saved'
  } catch (e) {
    saveError.value = e instanceof Error ? e.message : String(e)
  } finally {
    saving.value = false
  }
}

function tryClose(): void {
  if (dirty.value) {
    confirmDiscard.value = true
    return
  }
  emit('update:modelValue', false)
}

function discardAndClose(): void {
  confirmDiscard.value = false
  emit('update:modelValue', false)
}

function onDialogUpdate(value: boolean): void {
  // The dialog is persistent while dirty, so a backdrop or escape close cannot reach here with
  // unsaved edits; the guard is the second line of defence.
  if (!value && dirty.value) {
    confirmDiscard.value = true
    return
  }
  emit('update:modelValue', value)
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) void load()
  },
  { immediate: true },
)

watch(
  () => `${props.pack}|${props.skill}`,
  () => {
    if (props.modelValue) void load()
  },
)
</script>

<style scoped>
.skill-editor {
  width: 80vw;
  /* Quasar 2.36 clamps every non-maximized dialog card to 560px; mirroring width defeats the clamp */
  max-width: 80vw;
  height: 80vh;
  display: flex;
  flex-direction: column;
}

.skill-editor__fill {
  flex: 1;
  min-height: 0;
}

.skill-editor__body {
  display: flex;
  height: 100%;
  min-height: 0;
}

.skill-editor__empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
}

.skill-editor__list {
  width: 240px;
  flex: none;
  border-right: 1px solid var(--tint-line);
  overflow-y: auto;
  padding: 6px;
}

.skill-editor__file {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  padding: 7px 10px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  color: var(--text-strong, #e2e8f0);
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.skill-editor__file:hover {
  background: var(--tint-soft);
}

.skill-editor__file--active {
  background: var(--tint-soft);
  color: var(--tint-text);
}

.skill-editor__file-name {
  font-family: var(--mono);
  font-size: 12.5px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.skill-editor__file-ext {
  flex: none;
  font-size: 10px;
  text-transform: uppercase;
  letter-spacing: 0.04em;
  color: var(--text-muted);
}

.skill-editor__error {
  color: var(--p-hot);
  font-size: 13px;
}

.skill-editor__code {
  flex: 1;
  min-width: 0;
  min-height: 0;
}

.skill-editor__placeholder {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: var(--text-muted);
  font-size: 13px;
}
</style>
