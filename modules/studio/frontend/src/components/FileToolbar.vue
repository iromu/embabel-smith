<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The file actions as the header's icon cluster: bring agents in from this computer, open a spec from
  the database, save the one on screen back to it, export it as a zip. The actions live in
  `composables/useSpecFiles`; this component only decides what a result sounds like and which button
  is allowed to be pressed.

  Save and Export are disabled against an empty workspace, and the reason has to reach the user
  without a click: a disabled button swallows hover events, so its tooltip would be a promise nothing
  can keep. The disabled pair therefore carries its tooltip on the slot around it, which a disabled
  button lets the pointer through to (see `.filetools__slot` in `assets/shell.css`).
-->
<template>
  <div class="filetools" role="group" aria-label="Spec files">
    <q-btn flat dense round icon="file_upload" class="hbtn" aria-label="Import agents from this computer" :loading="busy === 'import'" @click="pickFolder">
      <q-tooltip>Import agents from a folder on this computer</q-tooltip>
    </q-btn>

    <q-btn flat dense round icon="folder_open" class="hbtn" aria-label="Open a spec from the database" :loading="busy === 'open'">
      <q-tooltip>Open a stored spec</q-tooltip>
      <q-menu anchor="bottom end" self="top end" :offset="[0, 6]" style="min-width: 250px" @before-show="refresh">
        <q-list dense style="padding: 4px 0">
          <div class="eyebrow" style="padding: 6px 12px 4px">Stored specs</div>
          <q-item v-for="p in storedSpecs" :key="p.name" v-close-popup clickable :active="p.name === state.spec" @click="act(openSpec(p))">
            <q-item-section avatar>
              <q-icon :name="p.name === state.spec ? 'check_circle' : p.kind === 'multi-agent-spec' ? 'hub' : 'inventory_2'" size="18px" />
            </q-item-section>
            <q-item-section>
              <q-item-label>{{ p.name }}</q-item-label>
              <q-item-label caption>{{ statsOf(p) }}</q-item-label>
            </q-item-section>
          </q-item>
          <div v-if="!storedSpecs.length" class="note" style="padding: 6px 12px">{{ liveError ?? 'The database holds no specs yet.' }}</div>
        </q-list>
      </q-menu>
    </q-btn>

    <span class="filetools__slot" :data-off="specSaveable ? '0' : '1'">
      <q-btn flat dense round icon="save" class="hbtn" aria-label="Save the loaded spec to the database" :disable="!specSaveable" :loading="busy === 'save'" @click="act(saveLoadedSpec())">
        <q-tooltip v-if="specSaveable">Save {{ state.spec }} to the database</q-tooltip>
      </q-btn>
      <q-tooltip v-if="!specSaveable">{{ nothingLoaded }}</q-tooltip>
    </span>

    <span class="filetools__slot" :data-off="specLoaded ? '0' : '1'">
      <q-btn flat dense round icon="download" class="hbtn" aria-label="Export the loaded spec as a zip" :disable="!specLoaded" :loading="busy === 'export'" @click="act(exportLoadedSpec())">
        <q-tooltip v-if="specLoaded">Download {{ state.spec }} as a zip</q-tooltip>
      </q-btn>
      <q-tooltip v-if="!specLoaded">{{ nothingLoaded }}</q-tooltip>
    </span>
  </div>

  <!-- The folder picker the browser owns: one input, clicked by Import. `webkitdirectory` is what
       makes it a folder rather than a file, and it is the only way a picked folder's files arrive with
       their paths — which is what lets one pick carry several agents. -->
  <input ref="folder" type="file" webkitdirectory multiple class="filetools__input" @change="onPicked" />

  <ImportPreviewDialog :model-value="previewOpen" :preview="preview" @confirm="confirmImport" @cancel="cancelImport" />
</template>

<script setup lang="ts">
import { useQuasar } from 'quasar'
import { ref, shallowRef, useTemplateRef } from 'vue'

import type { StoredSpecInfo } from '../api/types'
import { loadStoredSpecs, liveError, storedSpecs } from '../composables/useStudioData'
import {
  busy,
  exportLoadedSpec,
  importFromFolder,
  openStoredMultiAgentSpec,
  openStoredAgentSpec,
  specLoaded,
  specSaveable,
  saveLoadedSpec,
  type Report,
} from '../composables/useSpecFiles'
import { state } from '../composables/useWorkspace'
import { buildImportPreview, type ImportPreview } from '../workspace/importPreview'
import ImportPreviewDialog from './ImportPreviewDialog.vue'

const $q = useQuasar()
const folderRef = useTemplateRef<HTMLInputElement>('folder')
const nothingLoaded = 'Nothing loaded — open a spec from the database first.'

const previewOpen = ref(false)
// shallowRef: the picked list is replaced whole, and onPicked compares it by identity after the
// await — a deep-wrapped reactive proxy would never compare equal to the array it was handed.
const previewFiles = shallowRef<File[]>([])
const preview = ref<ImportPreview | null>(null)

/** The action reports; the notification is the shell's voice for a report. */
function act(report: Promise<Report>): void {
  void report.then((r) => {
    $q.notify({ type: r.tone, message: r.message, caption: r.caption, timeout: 6000 })
  })
}

function pickFolder(): void {
  folderRef.value?.click()
}

// Clearing the field makes re-picking the same folder still fire a change event.
async function onPicked(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  previewFiles.value = files
  const built = await buildImportPreview(files)
  // A newer pick can land while these files' specs are being read; only the last one may open the
  // dialog, or the preview would describe files the toolbar no longer holds.
  if (previewFiles.value !== files) return
  preview.value = built
  previewOpen.value = true
}

function confirmImport(): void {
  const files = previewFiles.value
  previewOpen.value = false
  previewFiles.value = []
  preview.value = null
  act(importFromFolder(files))
}

function cancelImport(): void {
  previewOpen.value = false
  previewFiles.value = []
  preview.value = null
}

function refresh(): void {
  void loadStoredSpecs()
}

/** Which open path a stored spec takes: multi-agent-specs load as a multi-agent canvas, specs as one. */
function openSpec(p: StoredSpecInfo): Promise<Report> {
  return p.kind === 'multi-agent-spec' ? openStoredMultiAgentSpec(p.name) : openStoredAgentSpec(p.name)
}

/** The row's one caption: what the spec aims at, and how big it is. */
function statsOf(p: StoredSpecInfo): string {
  const goal = p.goal ? `goal ${p.goal}` : 'no exported goal'
  const steps = `${p.steps} ${p.steps === 1 ? 'step' : 'steps'}`
  const agents = `${p.agents} ${p.agents === 1 ? 'agent' : 'agents'}`
  const skills = `${p.skills} ${p.skills === 1 ? 'skill' : 'skills'}`
  return `${goal} · ${steps} · ${agents} · ${skills}`
}
</script>
