// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { QLayout, QPageContainer, Quasar } from 'quasar'
import { RouterView, createMemoryHistory, createRouter } from 'vue-router'
import { defineComponent, h } from 'vue'

import ComposePane from '../panes/ComposePane.vue'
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
  return { ...actual, listSources: vi.fn(), compose: vi.fn() }
})

const listSources = api.listSources as Mock
const compose = api.compose as Mock

const Blank = defineComponent({ render: () => null })

/**
 * The pane behind the router it really runs under, so "opening a panel changes no route" is a
 * statement about a real navigation guard rather than about nothing.
 */
async function mountCompose() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/compose', name: 'compose', component: ComposePane },
      { path: '/:pathMatch(.*)*', name: 'other', component: Blank },
    ],
  })
  await router.push('/compose')
  await router.isReady()
  const wrapper = mount(
    defineComponent({ render: () => h(QLayout, () => h(QPageContainer, () => h(RouterView))) }),
    { global: { plugins: [Quasar, router] } },
  )
  await flushPromises()
  return { wrapper, router }
}

/**
 * The node payload Vue Flow hands `node-click`: its own wrapper around the pane's node. Built here
 * from the shape {@link ComposePane} adds, since jsdom never gets far enough into Vue Flow to emit
 * one itself.
 */
function flowNode(id: string, type: 'step' | 'goal') {
  const data =
    type === 'step'
      ? { name: id, description: '', inputTypeNames: ['UserInput'], outputTypeName: 'Out', prompt: '', toolGroups: [] }
      : { name: 'goal', description: '', outputTypeName: 'Result' };
  return { id, type, position: { x: 0, y: 0 }, data };
}

/** Whether a panel is showing, read off v-show's own inline style rather than its presence. */
function shown(wrapper: ReturnType<typeof mount>, hook: string): boolean {
  const panel = wrapper.find(`[data-test="${hook}"]`)
  return panel.exists() && !(panel.attributes('style') ?? '').includes('display: none')
}

beforeEach(() => {
  vi.clearAllMocks()
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  compose.mockResolvedValue({
    ok: true,
    packName: 'goal',
    goal: 'goal',
    published: { location: '/s/goal', pushed: false },
    lifecycle: { contentHash: 'h', baselinePassRate: 0, state: 'INCUBATING', updatedAt: 'now' },
    error: null,
  })
})

afterEach(() => {
  vi.restoreAllMocks()
})

describe('compose surface structure', () => {
  it('gives the canvas a region and floats its panels over its surface', async () => {
    const { wrapper } = await mountCompose()

    const region = wrapper.find('[data-test="compose-region"]')
    expect(region.exists()).toBe(true)
    expect(region.classes()).toContain('studio-region')

    const surface = wrapper.find('[data-test="compose-surface"]')
    expect(surface.classes()).toContain('studio-surface')

    // DOM containment, which jsdom decides. Whether the surface fills the region is geometry, and
    // belongs to `make layout-check`, where getBoundingClientRect actually measures something.
    expect(surface.element.contains(wrapper.find('[data-test="compose-canvas"]').element)).toBe(true)
    expect(wrapper.find('[data-test="compose-canvas"]').classes()).toContain('compose-canvas')

    for (const hook of ['compose-panel-step', 'compose-panel-export']) {
      expect(surface.element.contains(wrapper.find(`[data-test="${hook}"]`).element)).toBe(true)
    }
    const tabs = wrapper.find('[data-test="compose-tabs"]')
    expect(tabs.classes()).toContain('studio-tabs')
    expect(surface.element.contains(tabs.element)).toBe(true)
  })

  it('keeps the canvas mounted and the same node across a panel opening and closing', async () => {
    const { wrapper } = await mountCompose()
    const canvas = wrapper.find('[data-test="compose-canvas"]').element
    const flow = wrapper.findComponent({ name: 'VueFlow' }).element

    expect(shown(wrapper, 'compose-panel-step')).toBe(false)

    await wrapper.find('[data-test="compose-tab-step"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(true)
    expect(wrapper.find('[data-test="compose-canvas"]').element).toBe(canvas)
    expect(wrapper.findComponent({ name: 'VueFlow' }).element).toBe(flow)

    await wrapper.find('[data-test="compose-tab-step"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(false)
    expect(wrapper.find('[data-test="compose-canvas"]').element).toBe(canvas)
  })

  it('hides a panel without unmounting it, and the hidden field still drives the canvas', async () => {
    const { wrapper } = await mountCompose()

    // Focusing a step brings its fields over the canvas rather than asking for the chip first.
    await wrapper.find('[data-test="compose-add-step"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(true)
    expect(wrapper.find('[data-test="compose-step-name"]').exists()).toBe(true)

    await wrapper.find('[data-test="compose-tab-step"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(false)

    // Closed, not destroyed: a v-if here would drop the control the canvas is bound to, and the
    // pane suite that drives these hooks would go red.
    const name = wrapper.find('[data-test="compose-step-name"]')
    expect(name.exists()).toBe(true)
    await name.setValue('Renamed')
    await flushPromises()
    // The card's title slot (`.node__head b`) is what the name field drives.
    expect(wrapper.find('.compose-node--step .node__head b').text()).toBe('Renamed')
  })

  it('shows one panel at a time and closes it from its own control', async () => {
    const { wrapper } = await mountCompose()

    await wrapper.find('[data-test="compose-tab-step"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(true)
    expect(shown(wrapper, 'compose-panel-export')).toBe(false)

    await wrapper.find('[data-test="compose-tab-export"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-export')).toBe(true)
    expect(shown(wrapper, 'compose-panel-step')).toBe(false)
    expect(wrapper.find('[data-test="compose-source"]').exists()).toBe(true)

    await wrapper.find('[data-test="compose-panel-export-close"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-export')).toBe(false)
    expect(wrapper.find('[data-test="compose-canvas"]').exists()).toBe(true)
  })

  it('opens a panel without navigating anywhere', async () => {
    const { wrapper, router } = await mountCompose()
    const before = router.currentRoute.value.fullPath

    // Chips are buttons, not links: nothing here can push a route.
    const chips = wrapper.findAll('[data-test^="compose-tab-"]')
    expect(chips).toHaveLength(2)
    for (const chip of chips) expect(chip.element.tagName).toBe('BUTTON')

    await wrapper.find('[data-test="compose-tab-step"]').trigger('click')
    await wrapper.find('[data-test="compose-tab-export"]').trigger('click')
    await wrapper.find('[data-test="compose-panel-export-close"]').trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.fullPath).toBe(before)
  })

  it('answers a window resize, which is the only way the region ever changes size', async () => {
    // The refit itself is geometry and the layout contract judges it; what jsdom can decide is that
    // the pane actually subscribes, rather than leaving Vue Flow to notice its box grew.
    const added = vi.spyOn(window, 'addEventListener').mockImplementation(() => {})
    await mountCompose()
    expect(added.mock.calls.map((c) => c[0])).toContain('resize')
    expect(added.mock.calls.map((c) => c[0])).toContain('keydown')
    added.mockRestore()
    window.dispatchEvent(new Event('resize'))
  })

  it('opens the step editor when a node on the canvas is clicked', async () => {
    const { wrapper } = await mountCompose()
    await wrapper.find('[data-test="compose-add-step"]').trigger('click')
    await flushPromises()

    // Close it the way a chip does, so reopening it is a change rather than the initial state.
    await wrapper.find('[data-test="compose-tab-step"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(false)

    const canvas = wrapper.find('[data-test="compose-canvas"]').element
    const flow = wrapper.findComponent({ name: 'VueFlow' }).element
    // Vue Flow emits `node-click` with its own node wrapper; the pane reads `node.id` and
    // `node.type`, which is what a mounted step carries.
    wrapper.findComponent({ name: 'VueFlow' }).vm.$emit('node-click', {
      event: new MouseEvent('click'),
      node: flowNode('step-1', 'step'),
    })
    await flushPromises()

    // The defect this closes: a click selected the box without ever showing its fields.
    expect(shown(wrapper, 'compose-panel-step')).toBe(true)
    expect(wrapper.find('[data-test="compose-canvas"]').element).toBe(canvas)
    expect(wrapper.findComponent({ name: 'VueFlow' }).element).toBe(flow)

    // The chip still toggles: with a node selected, clicking Step closes its own panel.
    await wrapper.find('[data-test="compose-tab-step"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(false)
  })

  it('opens the goal editor from the canvas with one rule for any node', async () => {
    const { wrapper } = await mountCompose()
    await wrapper.find('[data-test="compose-add-step"]').trigger('click')
    await wrapper.find('[data-test="compose-add-goal"]').trigger('click')
    await flushPromises()

    await wrapper.find('[data-test="compose-tab-step"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(false)

    wrapper.findComponent({ name: 'VueFlow' }).vm.$emit('node-click', {
      event: new MouseEvent('click'),
      node: flowNode('goal', 'goal'),
    })
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(true)
    expect(wrapper.find('[data-test="compose-goal-name"]').exists()).toBe(true)
  })

  it('keeps the panel open over an empty editor after a pane click followed by a node click', async () => {
    const { wrapper } = await mountCompose()
    await wrapper.find('[data-test="compose-add-step"]').trigger('click')
    await flushPromises()

    // A pane click deselects; the panel's own empty state takes over rather than the surface moving.
    wrapper.findComponent({ name: 'VueFlow' }).vm.$emit('pane-click', { event: new MouseEvent('click') })
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(true)
    expect(wrapper.find('[data-test="compose-no-selection"]').exists()).toBe(true)

    const canvas = wrapper.find('[data-test="compose-canvas"]').element
    wrapper.findComponent({ name: 'VueFlow' }).vm.$emit('node-click', {
      event: new MouseEvent('click'),
      node: flowNode('step-1', 'step'),
    })
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-step')).toBe(true)
    expect(wrapper.find('[data-test="compose-no-selection"]').exists()).toBe(false)
    expect(wrapper.find('[data-test="compose-canvas"]').element).toBe(canvas)
  })

  it('still exports from inside a closed panel', async () => {
    const { wrapper } = await mountCompose()
    await wrapper.find('[data-test="compose-add-step"]').trigger('click')
    await wrapper.find('[data-test="compose-step-output"]').setValue('Result')
    await wrapper.find('[data-test="compose-add-goal"]').trigger('click')
    await flushPromises()

    await wrapper.find('[data-test="compose-tab-export"]').trigger('click')
    await wrapper.find('[data-test="compose-panel-export-close"]').trigger('click')
    await flushPromises()
    expect(shown(wrapper, 'compose-panel-export')).toBe(false)

    await wrapper.find('[data-test="compose-export"]').trigger('click')
    await flushPromises()
    expect(compose).toHaveBeenCalled()
    expect(wrapper.find('[data-test="compose-exported"]').exists()).toBe(true)
  })
})
