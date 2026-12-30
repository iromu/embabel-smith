// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The studio's first screen: the shell hands off to directions rather than onto a canvas holding a
 * spec nobody asked for. The welcome offers the doors — author a spec, open one the store holds, or
 * step aside to the canvas — and nothing opens by itself at boot.
 */

import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar, QPage } from 'quasar'
import { defineComponent, h } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { storedSpecs } from '../composables/useStudioData'
import { state } from '../composables/useWorkspace'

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
    listSkills: vi.fn(),
    listStoredSpecs: vi.fn(),
    loadStoredAgentSpec: vi.fn(),
    getCostSettings: vi.fn(),
  }
})

const getStatus = api.getStatus as Mock
const listModels = api.listModels as Mock
const listSources = api.listSources as Mock
const listSkills = api.listSkills as Mock
const listStoredSpecs = api.listStoredSpecs as Mock
const loadStoredAgentSpec = api.loadStoredAgentSpec as Mock
const getCostSettings = api.getCostSettings as Mock

// The pane stub is rooted in <q-page>, like every real pane is; the claim under test is the door,
// not the pane's own content.
const AuthorStub = defineComponent({
  name: 'AuthorStub',
  render: () => h(QPage, () => h('div', { class: 'author-stub' }, 'Build')),
})

const mounted: VueWrapper[] = []

async function mountShell(): Promise<VueWrapper> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'process', component: { render: () => null }, meta: { canvas: true } },
      { path: '/author', name: 'author', component: AuthorStub },
    ],
  })
  router.push('/')
  await router.isReady()
  const wrapper = mount(App, { global: { plugins: [router, [Quasar, { plugins: { Notify } }]] } })
  mounted.push(wrapper)
  await flushPromises()
  return wrapper
}

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true, model: 'gpt-4o', error: null })
  listModels.mockResolvedValue({ models: ['gpt-4.1', 'gpt-4o'], defaultModel: 'gpt-4o' })
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listSkills.mockResolvedValue([])
  listStoredSpecs.mockResolvedValue([])
  loadStoredAgentSpec.mockResolvedValue({ spec: null, error: 'none' })
  getCostSettings.mockResolvedValue({ prices: {} })
  state.queue = []
  state.running = false
  // The workspace state is module-level and outlives one mount; every test starts from the boot.
  state.view = 'welcome'
  // The store listing is module-level too, and an empty listing leaves the current one standing —
  // so a test that means "the store holds nothing" has to empty it outright.
  storedSpecs.value = []
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  document.body.innerHTML = ''
})

describe('the welcome screen the studio hands off to', () => {
  it('stands in for the canvas, hides the rail, and opens nothing by itself', async () => {
    listStoredSpecs.mockResolvedValue([
      { name: 'pipeline', kind: 'spec', goal: 'Ship it', steps: 2, agents: 1, skills: 0, savedAt: '2026-12-03T18:04:12Z' },
    ])
    const wrapper = await mountShell()

    expect(wrapper.find('[data-test="welcome-screen"]').exists()).toBe(true)
    expect(wrapper.find('.rail').exists()).toBe(false)
    // The canvas is mounted but shown off: v-show parks it behind the welcome screen.
    expect(wrapper.find('.stage__view').attributes('style')).toContain('display: none')
    expect(wrapper.find('.fhere').text()).toBe('Get started')
    // Booting loads the store's listing but opens no spec: the canvas would hold one nobody asked for.
    expect(loadStoredAgentSpec).not.toHaveBeenCalled()
  })

  it('offers the build door, which floats the author pane over the screen', async () => {
    const wrapper = await mountShell()
    await wrapper.find('[data-test="welcome-build"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('.psurface').exists()).toBe(true)
    expect(wrapper.find('.author-stub').exists()).toBe(true)
    // The door does not consume the screen: closing the pane lands back on it.
    expect(wrapper.find('[data-test="welcome-screen"]').exists()).toBe(true)
  })

  it('steps aside for the canvas when told to continue', async () => {
    const wrapper = await mountShell()
    await wrapper.find('[data-test="welcome-canvas"]').trigger('click')
    await flushPromises()

    expect(state.view).toBe('canvas')
    expect(wrapper.find('[data-test="welcome-screen"]').exists()).toBe(false)
    expect(wrapper.find('.rail').exists()).toBe(true)
    expect(wrapper.find('.fhere').text()).toBe('Canvas')
  })

  it('keeps the store behind its door and lists it when opened', async () => {
    listStoredSpecs.mockResolvedValue([
      { name: 'pipeline', kind: 'spec', goal: 'Ship it', steps: 2, agents: 1, skills: 1, savedAt: '2026-12-03T18:04:12Z' },
      { name: 'lonely', kind: 'spec', goal: null, steps: 1, agents: 1, skills: 0, savedAt: '2026-12-03T18:04:12Z' },
    ])
    const wrapper = await mountShell()

    // The wall of specs is not on the screen: the door is what keeps the first screen short.
    expect(document.querySelectorAll('[data-test="welcome-spec"]').length).toBe(0)
    await wrapper.find('[data-test="welcome-open"]').trigger('click')
    await flushPromises()

    const rows = [...document.querySelectorAll('[data-test="welcome-spec"]')]
    expect(rows.length).toBe(2)
    // The store lists alphabetically, whatever order the endpoint answered in, and every row
    // carries the same four counts: goal, steps, agents, skills.
    expect(rows[0].getAttribute('data-spec')).toBe('lonely')
    expect(rows[0].textContent).toContain('no exported goal · 1 step · 1 agent · 0 skills')
    expect(rows[1].getAttribute('data-spec')).toBe('pipeline')
    expect(rows[1].textContent).toContain('goal Ship it · 2 steps · 1 agent · 1 skill')
  })

  it('lists multi-agent specs beside the agent specs in the one dialog', async () => {
    listStoredSpecs.mockResolvedValue([
      { name: 'crew', kind: 'multi-agent-spec', goal: 'decision', steps: 5, agents: 3, skills: 2, savedAt: '2026-12-04T09:17:04Z' },
    ])
    const wrapper = await mountShell()
    await wrapper.find('[data-test="welcome-open"]').trigger('click')
    await flushPromises()

    const row = document.querySelector('[data-test="welcome-spec"][data-spec="crew"]')
    expect(row).not.toBeNull()
    expect(row?.getAttribute('data-kind')).toBe('multi-agent-spec')
    expect(row?.textContent).toContain('goal decision · 5 steps · 3 agents · 2 skills')
  })

  it('says what to do when the store holds nothing', async () => {
    const wrapper = await mountShell()

    const note = wrapper.find('[data-test="welcome-empty"]')
    expect(note.exists()).toBe(true)
    expect(note.text()).toContain('no specs yet')
    // With nothing to open, the door says so instead of inviting a click.
    expect((wrapper.find('[data-test="welcome-open"]').element as HTMLButtonElement).disabled).toBe(true)
  })
})
