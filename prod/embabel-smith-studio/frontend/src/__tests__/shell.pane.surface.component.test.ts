// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { Quasar, QPage } from 'quasar'
import { defineComponent, h } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import type { Router } from 'vue-router'

import PaneSurface from '../components/PaneSurface.vue'
import { router as appRouter } from '../router'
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

const CanvasStub = defineComponent({ name: 'CanvasStub', render: () => h('div', { class: 'canvas-stub' }) })
// The pane stub is rooted in <q-page>, like every real pane is.
const EvalStub = defineComponent({
  name: 'EvalStub',
  render: () => h(QPage, () => h('div', { class: 'eval-stub' }, 'Evaluate a spec')),
})

function testRouter(start: string): Router {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'process', component: CanvasStub, meta: { canvas: true } },
      { path: '/process', name: 'process-alt', component: CanvasStub, meta: { canvas: true } },
      { path: '/eval', name: 'eval', component: EvalStub },
    ],
  })
  router.push(start)
  return router
}

const mounted: VueWrapper[] = []

async function mountSurface(path: string) {
  const router = testRouter(path)
  await router.isReady()
  // attachTo, because the claim under test is about the live document: a detached mount would make
  // "no surface in the DOM" true whatever the component rendered.
  const wrapper = mount(PaneSurface, { attachTo: document.body, global: { plugins: [router, Quasar] } })
  mounted.push(wrapper)
  await flushPromises()
  return { wrapper, router }
}

/** Escape as the browser sends it: on the focused element, bubbling to the window. */
function escapeKey(target: EventTarget = window) {
  target.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
}

beforeEach(() => {
  state.selected = null
})

afterEach(() => {
  // The component listens on the window, so a surface left mounted by an earlier test would answer
  // Escape for whichever route its own router is parked on.
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  document.body.innerHTML = ''
})

describe('the pane surface', () => {
  it('puts no surface in the document on the canvas route', async () => {
    const { wrapper } = await mountSurface('/')

    expect(wrapper.find('.psurface').exists()).toBe(false)
    expect(document.querySelector('.psurface')).toBe(null)
  })

  it('renders the pane inside the surface on a pane route', async () => {
    const { wrapper } = await mountSurface('/eval')

    expect(wrapper.find('.psurface').exists()).toBe(true)
    expect(document.querySelector('.psurface')).not.toBe(null)
    expect(wrapper.find('.psurface').text()).toContain('Evaluate a spec')
    // The float vocabulary is what declares this surface as shell chrome rather than escaped page
    // furniture, so the layout contract's corner check reads it as designed-to-float.
    expect(wrapper.find('.psurface').classes()).toContain('float')
  })

  it('gives the canvas back from its own close control', async () => {
    const { wrapper, router } = await mountSurface('/eval')

    await wrapper.find('.psurface [aria-label="Close pane"]').trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.path).toBe('/')
    expect(document.querySelector('.psurface')).toBe(null)
  })

  it('gives the canvas back on Escape', async () => {
    const { router } = await mountSurface('/eval')

    escapeKey()
    await flushPromises()

    expect(router.currentRoute.value.path).toBe('/')
  })

  it('leaves Escape to the inspector while a node is selected, then closes on the next one', async () => {
    const { router } = await mountSurface('/eval')
    state.selected = 'agent:change'

    escapeKey()
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/eval')

    state.selected = null
    escapeKey()
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/')
  })

  it('leaves Escape to a focused field, so the pane keeps its own dismissal', async () => {
    const { router } = await mountSurface('/eval')
    const input = document.createElement('input')
    document.body.appendChild(input)
    input.focus()

    escapeKey(input)
    await flushPromises()

    expect(router.currentRoute.value.path).toBe('/eval')
  })

  it('takes the Escape listener with it on unmount', async () => {
    const { wrapper } = await mountSurface('/eval')
    const removed = vi.spyOn(window, 'removeEventListener')

    wrapper.unmount()

    // A detached tree must stop answering Escape. Unmounting a memory-history router resets that
    // router to its start, so the route cannot be the witness here — the listener teardown is.
    expect(removed.mock.calls.map((c) => c[0])).toContain('keydown')
  })

  it('marks only the canvas routes in the router the app actually installs', () => {
    expect(appRouter.resolve('/').meta.canvas).toBe(true)
    expect(appRouter.resolve('/process').meta.canvas).toBe(true)
    expect(appRouter.resolve('/eval').meta.canvas).toBeUndefined()
    expect(appRouter.resolve('/storage').meta.canvas).toBeUndefined()
  })
})
