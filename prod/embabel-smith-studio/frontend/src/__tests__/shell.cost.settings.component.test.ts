// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The settings rail: what a step costs, per model.
 *
 * The rail entry used to be a disabled button that said so; it now opens a fourth rail panel through
 * the same mechanism as the pack/runs/model panels. What this pins down:
 *
 * 1. The panel loads the price map from /api/cost-settings and shows one row per model the platform
 *    can run. A model with no price shows an EMPTY box — a `0` in that box would read as "this model
 *    is free", which is a different claim from "nobody priced it".
 * 2. Saving PUTs the whole map, keyed by model, dropping the models whose boxes were left empty. The
 *    map the runs price themselves against afterwards is the one the save response carries under
 *    `settings`, not the one that was sent; a refusal (a 200 with ok:false) changes nothing at all.
 * 3. The panel says what the prices are attributed to. The backend stamps every listed run with this
 *    boot's default model at read time, so the panel must not read as per-run pricing precision.
 */

import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { liveError, prices } from '../composables/useStudioData'
import { state } from '../composables/useWorkspace'

vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

vi.mock('../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/client')>()
  return {
    ...actual,
    getStatus: vi.fn(),
    listModels: vi.fn(),
    listSources: vi.fn(),
    listSkills: vi.fn(),
    listStoredPacks: vi.fn(),
    loadStoredPack: vi.fn(),
    traces: vi.fn(),
    simulate: vi.fn(),
    run: vi.fn(),
    getCostSettings: vi.fn(),
    saveCostSettings: vi.fn(),
  }
})

const getCostSettings = api.getCostSettings as Mock
const saveCostSettings = api.saveCostSettings as Mock
const getStatus = api.getStatus as Mock
const listModels = api.listModels as Mock
const listSources = api.listSources as Mock
const listSkills = api.listSkills as Mock
const listStoredPacks = api.listStoredPacks as Mock
const loadStoredPack = api.loadStoredPack as Mock
const traces = api.traces as Mock

const mounted: ReturnType<typeof mount>[] = []

async function mountShell() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/', name: 'process', component: { render: () => null }, meta: { canvas: true } }],
  })
  router.push('/')
  await router.isReady()
  const wrapper = mount(App, { global: { plugins: [router, [Quasar, { plugins: { Notify } }]] } })
  mounted.push(wrapper)
  await flushPromises()
  state.view = 'canvas'
  state.rail = 'pack'
  state.panelOpen = false
  await flushPromises()
  return wrapper
}

async function openSettings(wrapper: ReturnType<typeof mount>): Promise<void> {
  const button = wrapper.findAll('.rail__b').find((b) => b.attributes('aria-label') === 'Settings')
  if (!button) throw new Error('no enabled Settings entry on the rail')
  await button.trigger('click')
  await flushPromises()
}

/** The price box of one model, found through the row that names it. */
function priceBox(wrapper: ReturnType<typeof mount>, model: string) {
  const row = wrapper.findAll('.kv').find((r) => r.text().startsWith(model))
  return row?.find('input')
}

function saveButton(wrapper: ReturnType<typeof mount>) {
  const button = wrapper.findAll('button').find((b) => b.text().includes('Save prices'))
  if (!button) throw new Error('no save control in the settings panel')
  return button
}

/** The save answer the backend gives for a price table it accepts: the stored map under settings. */
function saved(prices_: Record<string, number>): unknown {
  return { ok: true, settings: { prices: prices_ }, error: null }
}

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true, model: 'gpt-4o', error: null })
  listModels.mockResolvedValue({ models: ['gpt-4.1', 'gpt-4o'], defaultModel: 'gpt-4o' })
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listSkills.mockResolvedValue([])
  listStoredPacks.mockResolvedValue([])
  loadStoredPack.mockResolvedValue({ pack: null, error: 'none' })
  traces.mockResolvedValue([])
  getCostSettings.mockResolvedValue({ prices: { 'gpt-4.1': 0.01 } })
  saveCostSettings.mockResolvedValue(saved({ 'gpt-4.1': 0.01 }))
  prices.value = {}
  liveError.value = null
  state.queue = []
  state.running = false
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  document.body.innerHTML = ''
})

describe('the settings rail', () => {
  it('is a live rail entry, not a disabled promise', async () => {
    const wrapper = await mountShell()

    const settings = wrapper.findAll('.rail__b').find((b) => b.attributes('aria-label') === 'Settings')
    expect(settings).toBeDefined()
    expect(settings!.attributes('disabled')).toBeUndefined()

    await settings!.trigger('click')
    await flushPromises()
    expect(state.rail).toBe('settings')
    expect(state.panelOpen).toBe(true)
    // The panel re-reads the backend's prices when it opens, so the boxes are not a stale guess.
    expect(getCostSettings).toHaveBeenCalledTimes(2)
  })

  it('shows one box per model, with the saved price in the priced one and nothing in the other', async () => {
    const wrapper = await mountShell()
    await openSettings(wrapper)

    const priced = priceBox(wrapper, 'gpt-4.1')
    const unpriced = priceBox(wrapper, 'gpt-4o')
    expect(priced).toBeDefined()
    expect(unpriced).toBeDefined()
    expect(priced!.element.value).toBe('0.01')

    // The honesty case: an unpriced model is an empty box, not a 0 a run would then print as $0.000.
    expect(unpriced!.element.value).toBe('')
    expect(wrapper.text()).not.toContain('0.000')

    // The box is reachable and named, since it is the only way to set the figure.
    expect(priced!.attributes('aria-label')).toBe('Price per step for gpt-4.1')
  })

  it('says what the prices are attributed to instead of implying per-run precision', async () => {
    const wrapper = await mountShell()
    await openSettings(wrapper)

    const text = wrapper.find('.panel__b').text()
    expect(text).toMatch(/default model/i)
    expect(text.toLowerCase()).toContain('attribut')
  })

  it('PUTs the whole price map, keyed by model, with the emptied models left out', async () => {
    saveCostSettings.mockResolvedValue(saved({ 'gpt-4.1': 0.01, 'gpt-4o': 0.002 }))
    const wrapper = await mountShell()
    await openSettings(wrapper)

    await priceBox(wrapper, 'gpt-4o')!.setValue('0.002')
    await flushPromises()
    await saveButton(wrapper).trigger('click')
    await flushPromises()

    expect(saveCostSettings).toHaveBeenCalledTimes(1)
    expect(saveCostSettings).toHaveBeenCalledWith({ prices: { 'gpt-4.1': 0.01, 'gpt-4o': 0.002 } })
    expect(prices.value).toEqual({ 'gpt-4.1': 0.01, 'gpt-4o': 0.002 })
  })

  it('adopts the map the save response carries, not the one it asked for', async () => {
    // The backend answers with what it stored; that is the map the runs must be priced against, so a
    // normalisation or a partial write on the server shows up here rather than being papered over.
    saveCostSettings.mockResolvedValue(saved({ 'gpt-4.1': 0.01, 'gpt-4o': 0.0015 }))
    const wrapper = await mountShell()
    await openSettings(wrapper)

    await priceBox(wrapper, 'gpt-4o')!.setValue('0.002')
    await flushPromises()
    await saveButton(wrapper).trigger('click')
    await flushPromises()

    expect(prices.value).toEqual({ 'gpt-4.1': 0.01, 'gpt-4o': 0.0015 })
    // And the boxes redraw from the stored map, so the panel cannot show a figure nothing holds.
    expect(priceBox(wrapper, 'gpt-4o')!.element.value).toBe('0.0015')
  })

  it('keeps a price for a model the panel does not list, because the PUT replaces the whole map', async () => {
    // A price the backend holds for a model the catalog no longer names: the panel has no row for it,
    // so saving must carry that entry through rather than silently drop it.
    getCostSettings.mockResolvedValue({ prices: { 'gpt-4.1': 0.01, 'retired-model': 0.05 } })
    const wrapper = await mountShell()
    await openSettings(wrapper)

    await saveButton(wrapper).trigger('click')
    await flushPromises()

    expect(saveCostSettings).toHaveBeenCalledWith({ prices: { 'gpt-4.1': 0.01, 'retired-model': 0.05 } })
  })

  it('refuses to send a box that is not a usable price', async () => {
    const wrapper = await mountShell()
    await openSettings(wrapper)

    await priceBox(wrapper, 'gpt-4.1')!.setValue('-1')
    await flushPromises()
    await saveButton(wrapper).trigger('click')
    await flushPromises()

    expect(saveCostSettings).not.toHaveBeenCalled()
    expect(prices.value).toEqual({ 'gpt-4.1': 0.01 })
  })

  it('does not adopt a price table the studio refused, so the runs keep the old figures', async () => {
    // A refusal is a 200 carrying ok:false and a null settings, not a 4xx, so the only honest reading
    // of that answer is that nothing changed.
    saveCostSettings.mockResolvedValue({ ok: false, settings: null, error: 'Price for that model must be a non-negative number.' })
    const wrapper = await mountShell()
    await openSettings(wrapper)

    await priceBox(wrapper, 'gpt-4o')!.setValue('0.002')
    await flushPromises()
    await saveButton(wrapper).trigger('click')
    await flushPromises()

    expect(prices.value).toEqual({ 'gpt-4.1': 0.01 })
    expect(liveError.value).toContain('non-negative')
  })
})
