// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * What a run costs, computed rather than invented.
 *
 * The studio has no token or cost figure from the backend — no run or trace DTO reports money. What
 * it does have is a step count, the model the run is attributed to, and a price map the user
 * configures, so the honest cost is steps x price and nothing else. Two claims matter here:
 *
 * 1. With a price configured, a run carries that product — the money the shell prints is arithmetic,
 *    not a placeholder.
 * 2. Without one, the run carries NO cost at all. A `$0.000` that came from nothing being configured
 *    would be the same kind of lie as the `0 tok` the shell used to print, so `cost` stays undefined
 *    and the row prints no money, exactly as an absent token count does.
 *
 * Attribution caveat, from the backend: a trace row's model is the boot's current default, applied at
 * read time, because the trace record names no model. That is a pricing input, not a claim that the
 * studio knows which model each historical run used — see the note the settings panel prints.
 */

import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { loadPrices, loadRuns, loadStatus, platformModel, prices, runGoal, savePrices, simulatePack } from '../composables/useStudioData'
import { state } from '../composables/useWorkspace'
import type { ComposePack } from '../compose/model'
import type { TraceInfo } from '../api/types'

/** Route the studio's endpoints to their own bodies; a call to anything unlisted fails the test. */
function stubEndpoints(routes: Record<string, unknown>): void {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string) => {
      const key = Object.keys(routes).find((path) => url.startsWith(path))
      if (key === undefined) throw new Error(`unstubbed endpoint: ${url}`)
      return { ok: true, status: 200, json: async () => routes[key] } as unknown as Response
    }),
  )
}

const SIMULATED = {
  success: true,
  output: 'done',
  error: null,
  errorCode: null,
  steps: [
    { name: 'draft', status: 'DONE', durationMs: 10, outputExcerpt: null },
    { name: 'check', status: 'DONE', durationMs: 10, outputExcerpt: null },
  ],
}

function trace(partial: Partial<TraceInfo>): TraceInfo {
  return {
    runId: 'r-1',
    timestamp: '2026-12-04T10:00:00Z',
    sourceUri: null,
    sourceRef: null,
    resolvedAt: null,
    pack: 'coding-agent',
    goal: null,
    input: 'add a flag',
    planner: null,
    trustTier: null,
    model: null,
    steps: [
      { name: 'locate', status: 'DONE', durationMs: 100, outputExcerpt: null },
      { name: 'patch', status: 'DONE', durationMs: 100, outputExcerpt: null },
      { name: 'check', status: 'DONE', durationMs: 100, outputExcerpt: null },
    ],
    success: true,
    error: null,
    outputExcerpt: null,
    ...partial,
  }
}

const PACK: ComposePack = {
  manifest: { name: 'pipeline', version: '1.0.0' },
  goal: { stepType: 'goal', name: 'pipeline', description: '', outputTypeName: 'Result', export: true },
  steps: [],
  types: [],
}

beforeEach(() => {
  state.runs.splice(0, state.runs.length)
  state.activeRun = null
  // Both are module-level singletons, so a loader that ran in an earlier test would otherwise leak its
  // answer into this one — the simulate cases in particular depend on whether a default model is known.
  prices.value = {}
  platformModel.value = null
})

afterEach(() => {
  vi.unstubAllGlobals()
})

describe('a trace row priced from the settings map', () => {
  it('costs steps x price when the row names a priced model', async () => {
    stubEndpoints({ '/api/traces': [trace({ model: 'gpt-4.1' })] })
    prices.value = { 'gpt-4.1': 0.01 }

    await loadRuns('coding-agent')

    expect(state.runs[0].cost).toBeCloseTo(0.03, 10)
  })

  it('falls back to the platform default model when the row names none', async () => {
    stubEndpoints({
      '/api/status': { configured: true, model: 'gpt-4o', error: null },
      '/api/models': { models: ['gpt-4o'], defaultModel: 'gpt-4o' },
      '/api/traces': [trace({ model: null })],
    })
    prices.value = { 'gpt-4o': 0.002 }

    await loadStatus()
    await loadRuns('coding-agent')

    expect(state.runs[0].cost).toBeCloseTo(0.006, 10)
  })

  it('carries no cost at all for a model nobody priced, not a zero', async () => {
    stubEndpoints({ '/api/traces': [trace({ model: 'unpriced-model' })] })
    prices.value = { 'gpt-4.1': 0.01 }

    await loadRuns('coding-agent')

    expect(state.runs[0].cost).toBeUndefined()
  })

  it('reads an empty settings map as nothing configured', async () => {
    stubEndpoints({
      '/api/cost-settings': { prices: {} },
      '/api/traces': [trace({ model: 'gpt-4.1' })],
    })

    await loadPrices()
    await loadRuns('coding-agent')

    expect(prices.value).toEqual({})
    expect(state.runs[0].cost).toBeUndefined()
  })

  it('prices runs again against the map the studio stored on save', async () => {
    const saved: unknown[] = []
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: string, init?: RequestInit) => {
        if (url.startsWith('/api/cost-settings') && init?.method === 'PUT') {
          const body = JSON.parse(String(init.body)) as { prices: Record<string, number> }
          saved.push(body)
          // The save response nests the stored map under `settings`, like the storage-settings one.
          return { ok: true, status: 200, json: async () => ({ ok: true, settings: body, error: null }) } as unknown as Response
        }
        if (url.startsWith('/api/cost-settings')) {
          return { ok: true, status: 200, json: async () => ({ prices: {} }) } as unknown as Response
        }
        throw new Error(`unstubbed endpoint: ${url}`)
      }),
    )

    await loadPrices()
    await savePrices({ 'gpt-4.1': 0.02 })

    // The PUT body is the whole map, keyed by model, in dollars per step-call.
    expect(saved).toEqual([{ prices: { 'gpt-4.1': 0.02 } }])
    expect(prices.value).toEqual({ 'gpt-4.1': 0.02 })

    stubEndpoints({ '/api/traces': [trace({ model: 'gpt-4.1' })] })
    await loadRuns('coding-agent')
    expect(state.runs[0].cost).toBeCloseTo(0.06, 10)
  })
})

describe('a run the studio just performed', () => {
  it('shows no cost when the platform default is unknown, so there is no key to price under', async () => {
    stubEndpoints({ '/api/simulate': SIMULATED })
    prices.value = { 'gpt-4o': 0.015 }

    const run = await simulatePack(PACK, 'do the thing')

    // /api/simulate takes no model, so with no default resolved the map has nothing to look up.
    expect(run.cost).toBeUndefined()
  })

  it('prices those steps once the default model is known', async () => {
    stubEndpoints({
      '/api/status': { configured: true, model: 'gpt-4o', error: null },
      '/api/models': { models: ['gpt-4o'], defaultModel: 'gpt-4o' },
      '/api/simulate': SIMULATED,
    })
    await loadStatus()
    prices.value = { 'gpt-4o': 0.015 }

    const run = await simulatePack(PACK, 'do the thing')

    expect(run.cost).toBeCloseTo(0.03, 10)
  })

  it('shows no cost for a /api/run that reported no steps, priced model or not', async () => {
    stubEndpoints({ '/api/run': { success: true, output: 'done', error: null, errorCode: null, runId: 'r-9' } })
    prices.value = { 'gpt-4.1': 0.01 }

    const run = await runGoal({ source: 'folder:/s', goal: 'g', input: 'i', model: 'gpt-4.1' })

    // The response reports no steps, so there is no step count to multiply; the row prints no money
    // rather than the $0.000 that 0 x price would have produced.
    expect(run.cost).toBeUndefined()
  })
})
