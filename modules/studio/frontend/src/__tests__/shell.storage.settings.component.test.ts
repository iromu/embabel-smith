// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0


import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { liveError } from '../composables/useStudioData'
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
    getCostSettings: vi.fn(),
    getStorageSettings: vi.fn(),
    saveStorageSettings: vi.fn(),
  }
})

const getCostSettings = api.getCostSettings as Mock
const getStatus = api.getStatus as Mock
const listModels = api.listModels as Mock
const listSources = api.listSources as Mock
const listSkills = api.listSkills as Mock
const listStoredPacks = api.listStoredPacks as Mock
const loadStoredPack = api.loadStoredPack as Mock
const getStorageSettings = api.getStorageSettings as Mock
const saveStorageSettings = api.saveStorageSettings as Mock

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

/** The value of one form field, found through its data-test hook. */
function fieldValue(wrapper: ReturnType<typeof mount>, testId: string): string {
  return (wrapper.find(`[data-test="${testId}"]`).element as HTMLInputElement).value
}

async function clickSave(wrapper: ReturnType<typeof mount>): Promise<void> {
  await wrapper.find('[data-test="storage-save"]').trigger('click')
  await flushPromises()
}

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true, model: 'gpt-4o', error: null })
  listModels.mockResolvedValue({ models: ['gpt-4.1', 'gpt-4o'], defaultModel: 'gpt-4o' })
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listSkills.mockResolvedValue([])
  listStoredPacks.mockResolvedValue([])
  loadStoredPack.mockResolvedValue({ pack: null, error: 'none' })
  getCostSettings.mockResolvedValue({ prices: {} })
  getStorageSettings.mockResolvedValue({
    packDb: { url: null, user: null, password: null },
    trace: { type: 'jsonl', url: null, user: null, password: null },
  })
  saveStorageSettings.mockResolvedValue({ ok: true, settings: null, error: null })
  liveError.value = null
  state.queue = []
  state.running = false
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  document.body.innerHTML = ''
})

describe('the settings rail: storage', () => {
  it('loads the stored settings into the form and saves the form back', async () => {
    getStorageSettings.mockResolvedValue({
      packDb: { url: 'jdbc:postgresql://localhost:5432/embabel_smith', user: 'embabel_smith', password: null },
      trace: { type: 'jsonl', url: null, user: null, password: null },
    })
    const wrapper = await mountShell()
    await openSettings(wrapper)

    expect(fieldValue(wrapper, 'storage-url')).toBe('jdbc:postgresql://localhost:5432/embabel_smith')

    await clickSave(wrapper)

    expect(saveStorageSettings).toHaveBeenCalledWith(
      expect.objectContaining({ url: 'jdbc:postgresql://localhost:5432/embabel_smith', traceType: 'jsonl' }),
    )
    expect(wrapper.find('[data-test="storage-error"]').exists()).toBe(false)
  })

  it('never echoes the stored password back into the form', async () => {
    getStorageSettings.mockResolvedValue({
      packDb: { url: 'jdbc:postgresql://localhost:5432/embabel_smith', user: 'embabel_smith', password: 'secret-echo' },
      trace: { type: 'jsonl', url: null, user: null, password: null },
    })
    const wrapper = await mountShell()
    await openSettings(wrapper)

    expect(fieldValue(wrapper, 'storage-password')).toBe('')

    await clickSave(wrapper)
    expect(saveStorageSettings).toHaveBeenCalledWith(expect.objectContaining({ password: '' }))
  })

  it('refuses to save without an endpoint instead of wiping the config', async () => {
    const wrapper = await mountShell()
    await openSettings(wrapper)

    await clickSave(wrapper)

    expect(saveStorageSettings).not.toHaveBeenCalled()
    expect(wrapper.find('[data-test="storage-error"]').text()).toContain('JDBC endpoint is required')
  })

  it('shows the connection-failure message when the endpoint is unreachable', async () => {
    saveStorageSettings.mockResolvedValue({
      ok: false,
      settings: null,
      error: 'Cannot connect to the storage database: connection refused',
    })
    const wrapper = await mountShell()
    await openSettings(wrapper)

    await wrapper.find('[data-test="storage-url"]').setValue('jdbc:postgresql://nowhere:5432/none')
    await clickSave(wrapper)

    expect(wrapper.find('[data-test="storage-error"]').text()).toContain('connection refused')
  })
})
