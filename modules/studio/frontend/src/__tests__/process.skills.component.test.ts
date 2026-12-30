// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { QLayout, QPageContainer, Quasar } from 'quasar'
import { RouterView, createMemoryHistory, createRouter } from 'vue-router'
import { defineComponent, h } from 'vue'

import ProcessWorkspace from '../panes/ProcessWorkspace.vue'
import * as api from '../api/client'

// jsdom has no ResizeObserver; Quasar's QResizeObserver and Vue Flow both need it to render.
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
    listSources: vi.fn(),
    listModels: vi.fn(),
    listStoredAgentSpecs: vi.fn(),
    listDiscoveries: vi.fn(),
    listSkills: vi.fn(),
    generate: vi.fn(),
  }
})

const listSources = api.listSources as Mock
const listModels = api.listModels as Mock
const listStoredAgentSpecs = api.listStoredAgentSpecs as Mock
const listDiscoveries = api.listDiscoveries as Mock
const listSkills = api.listSkills as Mock
const generate = api.generate as Mock

const Blank = defineComponent({ render: () => null })

async function mountWorkspace() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/process', name: 'process', component: ProcessWorkspace },
      { path: '/:pathMatch(.*)*', name: 'other', component: Blank },
    ],
  })
  await router.push('/process')
  await router.isReady()
  const wrapper = mount(
    defineComponent({ render: () => h(QLayout, () => h(QPageContainer, () => h(RouterView))) }),
    { global: { plugins: [Quasar, router] } },
  )
  await flushPromises()
  return wrapper
}

async function openPublishPanel() {
  const wrapper = await mountWorkspace()
  await wrapper.find('[data-test="pw-tab-publish"]').trigger('click')
  await flushPromises()
  return wrapper
}

beforeEach(() => {
  vi.clearAllMocks()
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listStoredAgentSpecs.mockResolvedValue([])
  listDiscoveries.mockResolvedValue([])
  listSkills.mockResolvedValue([])
  generate.mockResolvedValue({ error: null, errorCode: null, spec: null })
})

afterEach(() => {
  vi.restoreAllMocks()
})

describe('published skills listed in the workspace', () => {
  it('lists a published skill with its description and script count beside the saved specs', async () => {
    listSkills.mockResolvedValue([
      {
        name: 'notes-helper',
        description: 'Use when summarising notes.',
        scripts: 2,
      },
    ])

    const wrapper = await openPublishPanel()

    const rows = wrapper.findAll('[data-test="pw-skill"]')
    expect(rows).toHaveLength(1)
    expect(rows[0].text()).toContain('notes-helper')
    expect(rows[0].text()).toContain('Use when summarising notes.')
    expect(rows[0].text()).toContain('2 scripts')
    const region = wrapper.find('[data-test="pw-panel-publish"]')
    expect(region.exists()).toBe(true)
    expect(region.element.contains(wrapper.find('[data-test="pw-skills"]').element)).toBe(true)
  })

  it('says so when nothing is published, rather than rendering an empty heading', async () => {
    listSkills.mockResolvedValue([])

    const wrapper = await openPublishPanel()

    expect(wrapper.findAll('[data-test="pw-skill"]')).toHaveLength(0)
    expect(wrapper.find('[data-test="pw-skills"]').text()).toContain('No published skills')
  })

  it('offers the skills once on mount without repeating the call per panel opening', async () => {
    const wrapper = await openPublishPanel()

    expect(listSkills).toHaveBeenCalledTimes(1)

    await wrapper.find('[data-test="pw-panel-publish-close"]').trigger('click')
    await wrapper.find('[data-test="pw-tab-publish"]').trigger('click')
    await flushPromises()

    expect(listSkills).toHaveBeenCalledTimes(1)
  })

  it('still opens the panel when the skill listing fails', async () => {
    listSkills.mockRejectedValue(new Error('GET /api/skills failed with status 500'))

    const wrapper = await openPublishPanel()

    expect(shownPublish(wrapper)).toBe(true)
    expect(wrapper.findAll('[data-test="pw-skill"]')).toHaveLength(0)
  })
})

function shownPublish(wrapper: ReturnType<typeof mount>): boolean {
  const panel = wrapper.find('[data-test="pw-panel-publish"]')
  return panel.exists() && !(panel.attributes('style') ?? '').includes('display: none')
}
