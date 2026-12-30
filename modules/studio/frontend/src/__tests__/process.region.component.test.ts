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
    generate: vi.fn(),
  }
})

const listSources = api.listSources as Mock
const listModels = api.listModels as Mock
const listStoredAgentSpecs = api.listStoredAgentSpecs as Mock
const listDiscoveries = api.listDiscoveries as Mock
const generate = api.generate as Mock

const Blank = defineComponent({ render: () => null })

/**
 * The pane behind the router it really runs under, so "opening a panel changes no route" is a
 * statement about a real navigation guard rather than about nothing.
 */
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
  return { wrapper, router }
}

/** Whether a panel is showing, read off v-show's own inline style rather than its presence. */
function shown(wrapper: ReturnType<typeof mount>, hook: string): boolean {
  const panel = wrapper.find(`[data-test="${hook}"]`)
  return panel.exists() && !(panel.attributes('style') ?? '').includes('display: none')
}

beforeEach(() => {
  vi.clearAllMocks()
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listStoredAgentSpecs.mockResolvedValue([])
  listDiscoveries.mockResolvedValue([])
  generate.mockResolvedValue({ error: null, errorCode: null, spec: null })
})

afterEach(() => {
  vi.restoreAllMocks()
})

describe('process workspace surface structure', () => {
  it('gives the canvas a region and floats its panels over its surface', async () => {
    const { wrapper } = await mountWorkspace()

    const region = wrapper.find('[data-test="pw-region"]')
    expect(region.exists()).toBe(true)
    expect(region.classes()).toContain('studio-region')

    const surface = wrapper.find('.studio-surface')
    expect(surface.exists()).toBe(true)
    // The canvas lives inside the surface, and the panels and the chips that open them are contents
    // of the same region rather than cards stacked above and below the canvas.
    expect(surface.element.contains(wrapper.find('[data-test="pw-canvas"]').element)).toBe(true)
    for (const hook of ['pw-panel-blueprint', 'pw-panel-publish']) {
      expect(region.element.contains(wrapper.find(`[data-test="${hook}"]`).element)).toBe(true)
    }
    const tabs = wrapper.find('[data-test="pw-tabs"]')
    expect(tabs.classes()).toContain('studio-tabs')
    expect(region.element.contains(tabs.element)).toBe(true)
  })

  it('keeps the canvas mounted and the same node across a panel opening and closing', async () => {
    const { wrapper } = await mountWorkspace()
    const canvas = wrapper.find('[data-test="pw-canvas"]').element
    const flow = wrapper.findComponent({ name: 'VueFlow' }).element

    expect(shown(wrapper, 'pw-panel-blueprint')).toBe(false)

    await wrapper.find('[data-test="pw-tab-blueprint"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'pw-panel-blueprint')).toBe(true)
    // The claim the spec makes: the panel arrived, the surface did not move or re-render.
    expect(wrapper.find('[data-test="pw-canvas"]').element).toBe(canvas)
    expect(wrapper.findComponent({ name: 'VueFlow' }).element).toBe(flow)

    await wrapper.find('[data-test="pw-tab-blueprint"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'pw-panel-blueprint')).toBe(false)
    expect(wrapper.find('[data-test="pw-canvas"]').element).toBe(canvas)
  })

  it('hides a panel without unmounting it, so its fields still drive a generation', async () => {
    const { wrapper } = await mountWorkspace()

    await wrapper.find('[data-test="pw-tab-blueprint"]').trigger('click')
    await flushPromises()
    await wrapper.find('[data-test="pw-path"]').setValue('/docs/process')
    expect(shown(wrapper, 'pw-panel-blueprint')).toBe(true)

    await wrapper.find('[data-test="pw-tab-blueprint"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'pw-panel-blueprint')).toBe(false)

    // Closed, not destroyed: a v-if here would drop the field the description lives in, and the
    // generation would lose it rather than the panel.
    const path = wrapper.find('[data-test="pw-path"]')
    expect(path.exists()).toBe(true)
    expect((path.element as HTMLInputElement).value).toBe('/docs/process')

    await wrapper.find('[data-test="pw-generate"]').trigger('click')
    await flushPromises()
    expect(generate).toHaveBeenCalled()
    expect(generate.mock.calls[0][0]).toMatchObject({ path: '/docs/process' })
  })

  it('shows one panel at a time and closes each from its own control or with Escape', async () => {
    const { wrapper } = await mountWorkspace()

    await wrapper.find('[data-test="pw-tab-blueprint"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'pw-panel-blueprint')).toBe(true)
    expect(shown(wrapper, 'pw-panel-publish')).toBe(false)

    await wrapper.find('[data-test="pw-tab-publish"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'pw-panel-publish')).toBe(true)
    expect(shown(wrapper, 'pw-panel-blueprint')).toBe(false)
    // Both are still in the tree, so the import controls the pane suite drives never went away.
    expect(wrapper.find('[data-test="pw-import-path"]').exists()).toBe(true)

    await wrapper.find('[data-test="pw-panel-publish-close"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'pw-panel-publish')).toBe(false)
    expect(wrapper.find('[data-test="pw-canvas"]').exists()).toBe(true)

    await wrapper.find('[data-test="pw-tab-blueprint"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'pw-panel-blueprint')).toBe(true)
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await flushPromises()
    expect(shown(wrapper, 'pw-panel-blueprint')).toBe(false)
  })

  it('opens a panel without navigating or scrolling anything', async () => {
    const { wrapper, router } = await mountWorkspace()
    const before = router.currentRoute.value.fullPath
    const scrollTo = vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
    const scrollBy = vi.spyOn(window, 'scrollBy').mockImplementation(() => {})

    // Chips are buttons, not links: nothing here can push a route.
    const chips = wrapper.findAll('[data-test^="pw-tab-"]')
    expect(chips).toHaveLength(2)
    for (const chip of chips) expect(chip.element.tagName).toBe('BUTTON')

    await wrapper.find('[data-test="pw-tab-blueprint"]').trigger('click')
    await wrapper.find('[data-test="pw-tab-publish"]').trigger('click')
    await wrapper.find('[data-test="pw-panel-publish-close"]').trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe(before)
    expect(scrollTo).not.toHaveBeenCalled()
    expect(scrollBy).not.toHaveBeenCalled()
  })

  it('answers a window resize, which is the only way the region ever changes size', async () => {
    // The refit itself is geometry and the layout contract judges it; what jsdom can decide is that
    // the pane actually subscribes, rather than leaving Vue Flow to notice its box grew.
    const added = vi.spyOn(window, 'addEventListener').mockImplementation(() => {})
    await mountWorkspace()
    expect(added.mock.calls.map((c) => c[0])).toContain('resize')
    expect(added.mock.calls.map((c) => c[0])).toContain('keydown')
    added.mockRestore()
    window.dispatchEvent(new Event('resize'))
  })
})
