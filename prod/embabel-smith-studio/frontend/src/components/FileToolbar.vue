<!--
  SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
  SPDX-License-Identifier: Apache-2.0

  The file actions as the header's icon cluster: bring agents in from this computer, open a pack from
  the database, save the one on screen back to it, export it as a zip. The actions live in
  `composables/usePackFiles`; this component only decides what a result sounds like and which button
  is allowed to be pressed.

  Save and Export are disabled against an empty workspace, and the reason has to reach the user
  without a click: a disabled button swallows hover events, so its tooltip would be a promise nothing
  can keep. The disabled pair therefore carries its tooltip on the slot around it, which a disabled
  button lets the pointer through to (see `.filetools__slot` in `assets/shell.css`).
-->
<template>
  <div class="filetools" role="group" aria-label="Pack files">
    <q-btn flat dense round icon="file_upload" class="hbtn" aria-label="Import agents from this computer" :loading="busy === 'import'" @click="pickFolder">
      <q-tooltip>Import agents from a folder on this computer</q-tooltip>
    </q-btn>

    <q-btn flat dense round icon="folder_open" class="hbtn" aria-label="Open a pack from the database" :loading="busy === 'open'">
      <q-tooltip>Open a stored pack</q-tooltip>
      <q-menu anchor="bottom end" self="top end" :offset="[0, 6]" style="min-width: 250px" @before-show="refresh">
        <q-list dense style="padding: 4px 0">
          <div class="eyebrow" style="padding: 6px 12px 4px">Stored packs</div>
          <q-item v-for="p in storedPacks" :key="p.name" v-close-popup clickable :active="p.name === state.pack" @click="act(openStoredPack(p.name))">
            <q-item-section avatar>
              <q-icon :name="p.name === state.pack ? 'check_circle' : 'inventory_2'" size="18px" />
            </q-item-section>
            <q-item-section>
              <q-item-label>{{ p.name }}</q-item-label>
              <q-item-label caption>{{ p.goal ? `goal ${p.goal}` : 'no exported goal' }} · {{ p.steps }} {{ p.steps === 1 ? 'step' : 'steps' }}</q-item-label>
            </q-item-section>
          </q-item>
          <div v-if="!storedPacks.length" class="note" style="padding: 6px 12px">{{ liveError ?? 'The database holds no packs yet.' }}</div>
        </q-list>
      </q-menu>
    </q-btn>

    <span class="filetools__slot" :data-off="packLoaded ? '0' : '1'">
      <q-btn flat dense round icon="save" class="hbtn" aria-label="Save the loaded pack to the database" :disable="!packLoaded" :loading="busy === 'save'" @click="act(saveLoadedPack())">
        <q-tooltip v-if="packLoaded">Save {{ state.pack }} to the database</q-tooltip>
      </q-btn>
      <q-tooltip v-if="!packLoaded">{{ nothingLoaded }}</q-tooltip>
    </span>

    <span class="filetools__slot" :data-off="packLoaded ? '0' : '1'">
      <q-btn flat dense round icon="download" class="hbtn" aria-label="Export the loaded pack as a zip" :disable="!packLoaded" :loading="busy === 'export'" @click="act(exportLoadedPack())">
        <q-tooltip v-if="packLoaded">Download {{ state.pack }} as a zip</q-tooltip>
      </q-btn>
      <q-tooltip v-if="!packLoaded">{{ nothingLoaded }}</q-tooltip>
    </span>
  </div>

  <!-- The folder picker the browser owns: one input, clicked by Import. `webkitdirectory` is what
       makes it a folder rather than a file, and it is the only way a picked folder's files arrive with
       their paths — which is what lets one pick carry several agents. -->
  <input ref="folder" type="file" webkitdirectory multiple class="filetools__input" @change="onPicked" />
</template>

<script setup lang="ts">
import { useQuasar } from 'quasar'
import { useTemplateRef } from 'vue'

import { loadStoredPacks, liveError, storedPacks } from '../composables/useStudioData'
import {
  busy,
  exportLoadedPack,
  importFromFolder,
  openStoredPack,
  packLoaded,
  saveLoadedPack,
  type Report,
} from '../composables/usePackFiles'
import { state } from '../composables/useWorkspace'

const $q = useQuasar()
const folderRef = useTemplateRef<HTMLInputElement>('folder')
const nothingLoaded = 'Nothing loaded — open a pack from the database first.'

/** The action reports; the notification is the shell's voice for a report. */
function act(report: Promise<Report>): void {
  void report.then((r) => {
    $q.notify({ type: r.tone, message: r.message, caption: r.caption, timeout: 6000 })
  })
}

function pickFolder(): void {
  folderRef.value?.click()
}

/**
 * The picker hands over every file under the folder, each carrying its path relative to that folder.
 * The field is cleared afterwards so picking the same folder twice in a row still reads as a change —
 * the files already collected here are unaffected by that.
 */
function onPicked(event: Event): void {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  act(importFromFolder(files))
}

function refresh(): void {
  void loadStoredPacks()
}
</script>
