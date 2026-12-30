// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar, QPage } from 'quasar'
import { defineComponent, h } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { liveError } from '../composables/useStudioData'
import { state } from '../composables/useWorkspace'

// jsdom has no ResizeObserver; Quasar's QResizeObserver — which QLayout runs — needs it to mount.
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
    listStoredAgentSpecs: vi.fn(),
    loadStoredAgentSpec: vi.fn(),
    getCostSettings: vi.fn(),
    getStorageSettings: vi.fn(),
    saveStorageSettings: vi.fn(),
  }
})

const getStatus = api.getStatus as Mock
const listModels = api.listModels as Mock
const listSources = api.listSources as Mock
const listSkills = api.listSkills as Mock
const listStoredAgentSpecs = api.listStoredAgentSpecs as Mock
const loadStoredAgentSpec = api.loadStoredAgentSpec as Mock
const getCostSettings = api.getCostSettings as Mock
const getStorageSettings = api.getStorageSettings as Mock
const saveStorageSettings = api.saveStorageSettings as Mock

// The pane stub is rooted in <q-page>, like every real pane is; the claim under test is the
// shell's door, not the pane's own content.
const AuthorStub = defineComponent({
  name: 'AuthorStub',
  render: () => h(QPage, () => h('div', { class: 'author-stub' }, 'Build')),
})

const mounted: ReturnType<typeof mount>[] = []

async function mountShell(): Promise<ReturnType<typeof mount>> {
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
  state.view = 'canvas'
  await flushPromises()
  return wrapper
}

function findDoor(wrapper: ReturnType<typeof mount>) {
  const button = wrapper.findAll('.rail__b').find((b) => b.attributes('aria-label') === 'Build — author an agent spec or a skill')
  if (!button) throw new Error('no Build entry on the rail')
  return button
}

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true, model: 'gpt-4o', error: null })
  listModels.mockResolvedValue({ models: ['gpt-4.1', 'gpt-4o'], defaultModel: 'gpt-4o' })
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listSkills.mockResolvedValue([])
  listStoredAgentSpecs.mockResolvedValue([])
  loadStoredAgentSpec.mockResolvedValue({ spec: null, error: 'none' })
  getCostSettings.mockResolvedValue({ prices: {} })
  getStorageSettings.mockResolvedValue({
    specDb: { url: null, user: null, password: null },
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

describe('the author door on the rail', () => {
  it('sits on the rail as a normal enabled button', async () => {
    const wrapper = await mountShell()
    const door = findDoor(wrapper)
    expect(door.attributes('disabled')).toBeUndefined()
  })

  it('routes to the author pane, floats it over the canvas, and marks itself on', async () => {
    const wrapper = await mountShell()
    const door = findDoor(wrapper)
    await door.trigger('click')
    await flushPromises()

    expect(wrapper.find('.psurface').exists()).toBe(true)
    expect(wrapper.find('.author-stub').exists()).toBe(true)
    expect(door.attributes('data-on')).toBe('1')
  })
})
