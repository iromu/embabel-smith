/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The file toolbar's four actions: bring agents in from the local computer, open a pack from the
 * database, save the loaded pack back to it, export it as a zip.
 *
 * Module-level state, the way the rest of the shell's composables are: the header's cluster and any
 * other surface that asks for a file action are looking at the same loaded pack and the same in-flight
 * flag. Nothing here notifies — an action returns the {@link Report} it wants said, so the reporting
 * stays in the view that owns Quasar and a failing backend can be asserted without one.
 *
 * Two rules hold throughout. An action never throws: a file action that failed is a state the toolbar
 * shows, not an exception escaping a loader. And an action never acts on an empty state silently —
 * {@link packLoaded} is what the buttons disable on, and each action says the same thing when called
 * anyway.
 */

import { computed, ref } from 'vue'

import { downloadPackZip, savePack, uploadPackFiles } from '../api/client'
import { loadedPack, loadAgentsPackGraph, loadPackGraph } from '../workspace/graph'
import { errorMessage } from '../workspace/errors'
import { buildUploadForm } from '../workspace/upload'
import { goalOf, goals, liveError, loadRuns, loadStoredPacks } from './useStudioData'
import { state } from './useWorkspace'

/** What a file action wants the user told: how to colour it, what it says, and the detail under it. */
export interface Report {
  tone: 'positive' | 'negative' | 'warning' | 'info'
  message: string
  caption: string
}

/** Which file action is in flight, so its button shows the wait and cannot be pressed twice. */
export const busy = ref<'' | 'import' | 'open' | 'save' | 'export'>('')

/**
 * Whether there is a pack to save or export. This is the pack the canvas holds, not `state.pack`,
 * which carries a placeholder name before the first pack has loaded — disabling on the name would
 * enable both buttons against an empty workspace.
 */
export const packLoaded = computed(() => loadedPack.value !== null)

const EMPTY = 'Nothing loaded'
const LOAD_FIRST = 'Open a pack from the database first.'

/**
 * The failures, one line each, as the backend named them. A partial import is the interesting case, so
 * the paths and reasons survive rather than collapsing into a count — but only the first few, because a
 * notification is not a log.
 */
function failureText(failed: Array<{ path: string; reason: string }>): string {
  const shown = failed.slice(0, 3).map((f) => `${f.path}: ${f.reason}`)
  const rest = failed.length - shown.length
  return rest > 0 ? `${shown.join(' · ')} · and ${rest} more` : shown.join(' · ')
}

/** The pack stored under `name` becomes the workspace: its graph, the goal it exports, its run history. */
export async function openStoredPack(name: string): Promise<Report> {
  busy.value = 'open'
  try {
    if (!(await loadPackGraph(name))) {
      return { tone: 'negative', message: `Could not open ${name}`, caption: liveError.value ?? 'The store returned no pack.' }
    }
    const goal = goalOf(name)
    goals.value = goal ? [goal] : []
    void loadRuns(name)
    return { tone: 'positive', message: 'Opened from the database', caption: goal ? `${name} · goal ${goal}` : name }
  } finally {
    busy.value = ''
  }
}

/**
 * The agents-pack stored under `name` becomes the workspace: its members and their hand-offs drawn
 * as one multi-agent canvas. An agents-pack exports no single goal the Run pane reads, so the goal
 * list is cleared rather than left holding the previous pack's.
 */
export async function openStoredAgentsPack(name: string): Promise<Report> {
  busy.value = 'open'
  try {
    if (!(await loadAgentsPackGraph(name))) {
      return { tone: 'negative', message: `Could not open ${name}`, caption: liveError.value ?? 'The store returned no agents-pack.' }
    }
    goals.value = []
    void loadRuns(name)
    return { tone: 'positive', message: 'Opened agents-pack from the database', caption: name }
  } finally {
    busy.value = ''
  }
}

/** Save the pack on screen back to the database under its own name. */
export async function saveLoadedPack(): Promise<Report> {
  const pack = loadedPack.value
  if (!pack) return { tone: 'negative', message: EMPTY, caption: LOAD_FIRST }
  busy.value = 'save'
  try {
    const res = await savePack({ pack })
    if (!res.ok || res.error) {
      return { tone: 'negative', message: 'The database refused the save', caption: res.error ?? 'It gave no reason.' }
    }
    // The header prints a saved-at time, and a save just happened, so it says so; the edited badge
    // goes with it, because what it marked — work not yet written — is now written.
    state.dirty = false
    state.savedAt = 'just now'
    await loadStoredPacks()
    return { tone: 'positive', message: 'Saved to the database', caption: res.name ?? pack.manifest.name }
  } catch (e) {
    return { tone: 'negative', message: 'Save failed', caption: errorMessage(e) }
  } finally {
    busy.value = ''
  }
}

/** The loaded pack as a zip the browser downloads, with the byte count the response actually carried. */
export async function exportLoadedPack(): Promise<Report> {
  if (!packLoaded.value) return { tone: 'negative', message: EMPTY, caption: LOAD_FIRST }
  const name = state.pack
  busy.value = 'export'
  try {
    const blob = await downloadPackZip(name)
    const filename = `${name}.zip`
    saveToDisk(filename, blob)
    return { tone: 'positive', message: 'Exported as a zip', caption: `${filename} · ${blob.size} bytes` }
  } catch (e) {
    return { tone: 'negative', message: 'Export failed', caption: errorMessage(e) }
  } finally {
    busy.value = ''
  }
}

/**
 * The anchor a browser needs to download a blob: the zip exists only as bytes this page made, so it
 * gets a temporary object URL, one click, and the URL back. Exported because the process workspace
 * hands a stored pack's zip to the same anchor — one download path, two callers.
 */
export function saveToDisk(filename: string, blob: Blob): void {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}

/**
 * Upload a folder picked on the local computer. One pick can hold several agents, and the backend
 * reports each one it brought in plus every path it could not use, so the counts here are the
 * backend's: nothing is claimed that the response did not confirm. The first pack that landed is the
 * one opened, because the point of importing is to look at what arrived.
 */
export async function importFromFolder(files: File[]): Promise<Report> {
  if (!files.length) return { tone: 'info', message: 'No folder picked', caption: 'Pick a folder holding one or more agent specs.' }
  busy.value = 'import'
  try {
    const res = await uploadPackFiles(buildUploadForm(files))
    const imported = res.imported ?? []
    const failed = res.failed ?? []
    await loadStoredPacks()
    if (imported.length) {
      const first = imported[0]
      await (first.agentsPack ? openStoredAgentsPack(first.name) : openStoredPack(first.name))
      const names = imported.map((p) => p.name).join(', ')
      if (!failed.length) {
        return { tone: 'positive', message: `Imported ${imported.length} agent${imported.length === 1 ? '' : 's'}`, caption: names }
      }
      return {
        tone: 'warning',
        message: `Imported ${imported.length} agent${imported.length === 1 ? '' : 's'} · ${failed.length} not imported`,
        caption: `${names} — ${failureText(failed)}`,
      }
    }
    if (failed.length) return { tone: 'negative', message: 'Nothing imported', caption: failureText(failed) }
    return { tone: 'negative', message: 'Nothing found in that folder', caption: res.error ?? 'No agent spec the store recognised.' }
  } catch (e) {
    return { tone: 'negative', message: 'Import failed', caption: errorMessage(e) }
  } finally {
    busy.value = ''
  }
}
