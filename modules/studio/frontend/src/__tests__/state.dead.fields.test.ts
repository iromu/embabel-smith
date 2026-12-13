// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { loadRuns } from '../composables/useStudioData'
import { state } from '../composables/useWorkspace'
import type { TraceInfo } from '../api/types'

function stubFetch(body: unknown): void {
  vi.stubGlobal(
    'fetch',
    vi.fn(async () => ({ ok: true, status: 200, json: async () => body }) as unknown as Response),
  )
}

const TRACE: TraceInfo = {
  runId: 'r-1',
  timestamp: '2026-12-02T10:00:00Z',
  sourceUri: null,
  sourceRef: null,
  resolvedAt: null,
  pack: 'coding-agent',
  goal: null,
  input: 'add a flag',
  planner: null,
  trustTier: null,
  model: null,
  steps: [{ name: 'locate', status: 'DONE', durationMs: 120, outputExcerpt: null }],
  success: true,
  error: null,
  outputExcerpt: null,
}

beforeEach(() => {
  state.runs.splice(0, state.runs.length)
  state.activeRun = null
})

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('workspace state holds only what something writes', () => {
  it('has no transcript or artifacts field for the panel to read as an always-empty run', () => {
    expect('transcript' in state).toBe(false)
    expect('artifacts' in state).toBe(false)
  })

  it('starts with no endpoint and no request, so nothing prints a host or a task no one entered', () => {
    expect(state.endpoint).toBe('')
    expect(state.request).toBe('')
    expect(state.savedAt).toBe('—')
  })
})

describe('a trace row mapped into a Run', () => {
  it('carries neither a token count nor a cost the trace never reported', async () => {
    stubFetch([TRACE])
    await loadRuns('coding-agent')

    const run = state.runs[0]
    expect(run).toBeDefined()
    expect(run.tokens).toBeUndefined()
    expect(run.cost).toBeUndefined()
  })

  it('still carries every figure a run row computes from, so the run is renderable', async () => {
    stubFetch([TRACE])
    await loadRuns('coding-agent')

    const run = state.runs[0]
    // The header row prints hhmm(r.at) and (r.ms / 1000).toFixed(1); the bar reads verdict and steps.
    expect(run.at instanceof Date).toBe(true)
    expect(Number.isFinite(run.ms)).toBe(true)
    expect((run.ms / 1000).toFixed(1)).toBe('0.1')
    expect(['pass', 'fail']).toContain(run.verdict)
    expect(run.steps).toEqual(['locate'])
    expect(Array.isArray(run.artifacts)).toBe(true)
    expect(Array.isArray(run.transcript)).toBe(true)
  })
})
