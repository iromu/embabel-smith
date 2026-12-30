// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The shell's voice for what opening a spec found. The boot opens nothing — the studio starts on
 * the welcome screen — so the open these tests drive is the one the welcome screen's spec row asks for: its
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
import { loadedSpec } from '../workspace/graph'
import { state } from '../composables/useWorkspace'
import type { ComposeAgentSpec } from '../compose/model'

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
    listSpecs: vi.fn(),
    listGoals: vi.fn(),
    listSkills: vi.fn(),
    listStoredSpecs: vi.fn(),
    loadStoredAgentSpec: vi.fn(),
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
const listStoredSpecs = api.listStoredSpecs as Mock
const loadStoredAgentSpec = api.loadStoredAgentSpec as Mock
const traces = api.traces as Mock

const SPEC: ComposeAgentSpec = {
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

const STORED = [
  { name: 'pipeline', kind: 'spec', goal: 'Ship it', steps: 2, agents: 1, skills: 0, savedAt: '2026-12-03T18:04:12Z' },
]

const mounted: Array<ReturnType<typeof mount>> = []

/** The shell as the app runs it: booted on the welcome screen with the store holding one spec. */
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

/** The stored spec's row, reached through the welcome screen's door: the wall of specs lives behind it. */
async function specRow(wrapper: ReturnType<typeof mount>): Promise<HTMLButtonElement> {
  await wrapper.find('[data-test="welcome-open"]').trigger('click')
  await flushPromises()
  const row = document.querySelector<HTMLButtonElement>('[data-test="welcome-spec"][data-spec="pipeline"]')
  if (!row) throw new Error('the stored-spec dialog does not list the stored spec')
  return row
}

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true })
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listSkills.mockResolvedValue([])
  listStoredSpecs.mockResolvedValue(STORED)
  loadStoredAgentSpec.mockResolvedValue({ spec: SPEC, error: null, warnings: [] })
  traces.mockResolvedValue([])
  loadedSpec.value = null
  state.queue = []
  state.running = false
  state.spec = 'coding-agent'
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

describe('the welcome screen reports what opening a spec found', () => {
  it('surfaces the validation findings of the opened spec as a warning', async () => {
    loadStoredAgentSpec.mockResolvedValue({
      spec: SPEC,
      error: null,
      warnings: ['Ghost type is not declared'],
    })
    const wrapper = await mountShell()
    const row = await specRow(wrapper)
    row.click()
    await flushPromises()

    expect(said()).toContain('spec issue')
    expect(said()).toContain('Ghost type is not declared')
    expect(state.view).toBe('canvas')
  })

  it('says the clean spec opened and steps aside for the canvas', async () => {
    const wrapper = await mountShell()
    const row = await specRow(wrapper)
    row.click()
    await flushPromises()

    expect(said()).toContain('Opened from the database')
    expect(state.view).toBe('canvas')
  })

  it('says a failed open aloud and keeps the user on the welcome screen', async () => {
    loadStoredAgentSpec.mockResolvedValue({ spec: null, error: 'No saved spec.' })
    const wrapper = await mountShell()
    const row = await specRow(wrapper)
    row.click()
    await flushPromises()

    expect(said()).toContain('Could not open pipeline')
    expect(state.view).toBe('welcome')
  })
})
