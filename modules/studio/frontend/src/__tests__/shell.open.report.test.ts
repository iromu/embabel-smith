// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The shell's voice for what opening a pack found. The boot opens nothing — the studio starts on
 * the welcome screen — so the open these tests drive is the one the welcome screen's pack row asks for: its
 * validation findings surface as a warning, a clean open says so and steps aside for the canvas,
 * and a failed open says so and keeps the user on the screen that asked.
 */

import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { loadedPack } from '../workspace/graph'
import { state } from '../composables/useWorkspace'
import type { ComposePack } from '../compose/model'

// jsdom has no ResizeObserver; Quasar's QResizeObserver and Vue Flow both need it to render.
vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

// The shell loads its data through the api client on mount; nothing here is about the fetches.
vi.mock('../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/client')>()
  return {
    ...actual,
    getStatus: vi.fn(),
    listModels: vi.fn(),
    listSources: vi.fn(),
    listPacks: vi.fn(),
    listGoals: vi.fn(),
    listSkills: vi.fn(),
    listStoredPacks: vi.fn(),
    listStoredAgentsPacks: vi.fn(),
    loadStoredPack: vi.fn(),
    traces: vi.fn(),
    simulate: vi.fn(),
    run: vi.fn(),
    checkTrust: vi.fn(),
  }
})

const getStatus = api.getStatus as Mock
const listModels = api.listModels as Mock
const listSources = api.listSources as Mock
const listSkills = api.listSkills as Mock
const listStoredPacks = api.listStoredPacks as Mock
const listStoredAgentsPacks = api.listStoredAgentsPacks as Mock
const loadStoredPack = api.loadStoredPack as Mock
const traces = api.traces as Mock

const PACK: ComposePack = {
  manifest: { name: 'pipeline', version: '1.0.0' },
  goal: { stepType: 'goal', name: 'pipeline', description: '', outputTypeName: 'Result', export: true },
  steps: [
    {
      stepType: 'action',
      name: 'draft',
      description: '',
      inputTypeNames: ['UserInput'],
      outputTypeName: 'Draft',
      prompt: '',
    },
  ],
  types: [],
}

const STORED = [{ name: 'pipeline', goal: 'Ship it', steps: 2 }]

const mounted: Array<ReturnType<typeof mount>> = []

/** The shell as the app runs it: booted on the welcome screen with the store holding one pack. */
async function mountShell() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/', name: 'home', component: { render: () => null }, meta: { canvas: true } }],
  })
  router.push('/')
  await router.isReady()
  const wrapper = mount(App, { global: { plugins: [router, [Quasar, { plugins: { Notify } }]] } })
  mounted.push(wrapper)
  await flushPromises()
  return wrapper
}

/** Whatever the shell said out loud — a notification is how an open reports. */
function said(): string {
  return [...document.querySelectorAll('.q-notification')].map((n) => n.textContent ?? '').join(' ')
}

/** The stored pack's row, reached through the welcome screen's door: the wall of packs lives behind it. */
async function packRow(wrapper: ReturnType<typeof mount>): Promise<HTMLButtonElement> {
  await wrapper.find('[data-test="welcome-open"]').trigger('click')
  await flushPromises()
  const row = document.querySelector<HTMLButtonElement>('[data-test="welcome-pack"][data-pack="pipeline"]')
  if (!row) throw new Error('the stored-pack dialog does not list the stored pack')
  return row
}

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true })
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listSkills.mockResolvedValue([])
  listStoredPacks.mockResolvedValue(STORED)
  listStoredAgentsPacks.mockResolvedValue([])
  loadStoredPack.mockResolvedValue({ pack: PACK, error: null, warnings: [] })
  traces.mockResolvedValue([])
  loadedPack.value = null
  state.queue = []
  state.running = false
  state.pack = 'coding-agent'
  state.dirty = false
  // The workspace state is module-level and outlives one mount, and one test's open leaves the
  // screen — every test starts from the welcome screen.
  state.view = 'welcome'
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  // Notify keeps one #q-notify node for the life of the process; empty its list so one test's
  // report never reads as another's.
  document.querySelectorAll('#q-notify .q-notifications__list').forEach((n) => {
    n.innerHTML = ''
  })
})

describe('the welcome screen reports what opening a pack found', () => {
  it('surfaces the validation findings of the opened pack as a warning', async () => {
    loadStoredPack.mockResolvedValue({
      pack: PACK,
      error: null,
      warnings: ['Ghost type is not declared'],
    })
    const wrapper = await mountShell()
    const row = await packRow(wrapper)
    row.click()
    await flushPromises()

    expect(said()).toContain('spec issue')
    expect(said()).toContain('Ghost type is not declared')
    expect(state.view).toBe('canvas')
  })

  it('says the clean pack opened and steps aside for the canvas', async () => {
    const wrapper = await mountShell()
    const row = await packRow(wrapper)
    row.click()
    await flushPromises()

    expect(said()).toContain('Opened from the database')
    expect(state.view).toBe('canvas')
  })

  it('says a failed open aloud and keeps the user on the welcome screen', async () => {
    loadStoredPack.mockResolvedValue({ pack: null, error: 'No saved pack.' })
    const wrapper = await mountShell()
    const row = await packRow(wrapper)
    row.click()
    await flushPromises()

    expect(said()).toContain('Could not open pipeline')
    expect(state.view).toBe('welcome')
  })
})
