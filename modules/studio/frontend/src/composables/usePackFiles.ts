/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

import { computed, ref } from 'vue'

import { downloadPackZip, saveAgentsPack, savePack, uploadPackFiles } from '../api/client'
import {
  loadedAgentsPack,
  loadedPack,
  loadAgentsPackGraph,
  loadPackGraph,
  loadWarnings,
  syncGraphToPack,
} from '../workspace/graph'
import { errorMessage } from '../workspace/errors'
import { buildUploadForm } from '../workspace/upload'
import { goalOf, goals, liveError, loadRuns, loadStoredSpecs } from './useStudioData'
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

/**
 * Whether there is a pack to save. Unlike export — which zips a single spec and so gates on
 * {@link packLoaded} — a save writes whichever kind the canvas holds, a single spec or an
 * agents-pack, so it enables for either.
 */
export const packSaveable = computed(() => loadedPack.value !== null || loadedAgentsPack.value !== null)

const EMPTY = 'Nothing loaded'
const LOAD_FIRST = 'Open a pack from the database first.'

/**
 * A list as one caption line, as the backend named its items. The first few survive rather than
 * collapsing into a count, because a notification is not a log.
 */
function listText(items: string[]): string {
  const shown = items.slice(0, 3)
  const rest = items.length - shown.length
  return rest > 0 ? `${shown.join(' · ')} · and ${rest} more` : shown.join(' · ')
}

/**
 * The failures, one line each, as the backend named them. A partial import is the interesting case, so
 * the paths and reasons survive rather than collapsing into a count — but only the first few, because a
 * notification is not a log.
 */
function failureText(failed: Array<{ path: string; reason: string }>): string {
  return listText(failed.map((f) => `${f.path}: ${f.reason}`))
}

/** The open report a loaded pack's validation findings decide: a warning while any stand. */
function openReport(name: string, opened: string, goal: string | null): Report {
  const warnings = loadWarnings.value
  if (warnings.length) {
    return {
      tone: 'warning',
      message: `Opened ${name} with ${warnings.length} spec issue${warnings.length === 1 ? '' : 's'}`,
      caption: listText(warnings),
    }
  }
  return { tone: 'positive', message: opened, caption: goal ? `${name} · goal ${goal}` : name }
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
    return openReport(name, 'Opened from the database', goal)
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
    return openReport(name, 'Opened agents-pack from the database', null)
  } finally {
    busy.value = ''
  }
}

/** Save the pack on screen back to the database under its own name, be it a spec or an agents-pack. */
export async function saveLoadedPack(): Promise<Report> {
  const single = loadedPack.value
  const agents = loadedAgentsPack.value
  if (!single && !agents) return { tone: 'negative', message: EMPTY, caption: LOAD_FIRST }
  // The canvas holds the edits and the pack holds what a save writes, so the edits land on the
  // pack before it goes.
  syncGraphToPack()
  busy.value = 'save'
  try {
    const res = single
      ? await savePack({ pack: single })
      : await saveAgentsPack({ pack: agents! })
    if (!res.ok || res.error) {
      return { tone: 'negative', message: 'The database refused the save', caption: res.error ?? 'It gave no reason.' }
    }
    // The header prints a saved-at time, and a save just happened, so it says so; the edited badge
    // goes with it, because what it marked — work not yet written — is now written.
    state.dirty = false
    state.savedAt = 'just now'
    await loadStoredSpecs()
    return { tone: 'positive', message: 'Saved to the database', caption: res.name ?? state.pack }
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

export async function importFromFolder(files: File[]): Promise<Report> {
  if (!files.length) return { tone: 'info', message: 'No folder picked', caption: 'Pick a folder holding one or more agent specs.' }
  busy.value = 'import'
  try {
    const res = await uploadPackFiles(buildUploadForm(files))
    const imported = res.imported ?? []
    const failed = res.failed ?? []
    await loadStoredSpecs()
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
