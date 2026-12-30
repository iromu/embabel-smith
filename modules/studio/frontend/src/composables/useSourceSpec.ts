/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * Shared picker state for the panes that operate on a spec from a source (change 06): loads the
 * studio's configured sources, then the specs of the selected source. Pure logic (no DOM) so it is
 * trivially unit-testable and shared by every pane that needs a source + spec.
 */

import { computed, onMounted, ref, watch } from 'vue'
import type { ComputedRef, Ref } from 'vue'

import { listSpecs, listSources } from '../api/client'
import type { SpecInfo, SourceInfo } from '../api/types'

export interface SourceSpecState {
  sources: Ref<SourceInfo[]>
  source: Ref<string>
  specs: Ref<SpecInfo[]>
  spec: Ref<string>
  loading: Ref<boolean>
  /** Set when a read of the sources or the specs fails, so a pane never shows an empty state for it. */
  error: Ref<string | null>
  sourceOptions: ComputedRef<string[]>
  specOptions: ComputedRef<string[]>
  loadSources: () => Promise<void>
  loadSpecs: () => Promise<void>
}

export function useSourceSpec(): SourceSpecState {
  const sources = ref<SourceInfo[]>([])
  const source = ref('')
  const specs = ref<SpecInfo[]>([])
  const spec = ref('')
  const loading = ref(false)
  const error = ref<string | null>(null)

  const sourceOptions = computed(() => sources.value.map((s) => s.uri).sort((a, b) => a.localeCompare(b)))
  const specOptions = computed(() => specs.value.map((s) => s.name).sort((a, b) => a.localeCompare(b)))

  async function loadSources() {
    try {
      sources.value = await listSources()
    } catch {
      // A failed read must not masquerade as "no sources" — the panes would show their empty state.
      sources.value = []
      error.value = 'Could not load the configured sources.'
      return
    }
    if (sources.value.length > 0 && source.value === '') {
      source.value = sources.value[0].uri
    }
    if (source.value !== '') {
      await loadSpecs()
    }
  }

  let loadGeneration = 0

  async function loadSpecs() {
    specs.value = []
    if (source.value === '') {
      return
    }
    loading.value = true
    const generation = ++loadGeneration
    try {
      const result = await listSpecs(source.value)
      if (generation === loadGeneration) {
        specs.value = result
      }
    } catch {
      if (generation === loadGeneration) {
        specs.value = []
        error.value = `Could not load the specs of ${source.value}.`
      }
    } finally {
      if (generation === loadGeneration) {
        loading.value = false
      }
    }
  }

  watch(source, () => {
    spec.value = ''
    void loadSpecs()
  })

  onMounted(() => {
    void loadSources()
  })

  return {
    sources,
    source,
    specs,
    spec,
    loading,
    error,
    sourceOptions,
    specOptions,
    loadSources,
    loadSpecs,
  }
}
