// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'
import { VueFlow } from '@vue-flow/core'

import App from '../App.vue'
import * as api from '../api/client'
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
    listSpecs: vi.fn(),
    listGoals: vi.fn(),
    listSkills: vi.fn(),
    listStoredAgentSpecs: vi.fn(),
    loadStoredAgentSpec: vi.fn(),
    traces: vi.fn(),
    simulate: vi.fn(),
    run: vi.fn(),
    checkTrust: vi.fn(),
  }
})

const getStatus = api.getStatus as Mock
const listModels = api.listModels as Mock
const listStoredAgentSpecs = api.listStoredAgentSpecs as Mock

// The library's wheel handler takes the pan branch whenever panOnScroll is set, so both flags together pan and never scale.
function wheelFlags(wrapper: VueWrapper) {
  const flow = wrapper.findComponent(VueFlow)
  expect(flow.exists(), 'the shell renders its canvas').toBe(true)
  const flags = {
    boundPanOnScroll: flow.props('panOnScroll') as boolean | undefined,
    boundZoomOnScroll: flow.props('zoomOnScroll') as boolean | undefined,
  }
  const provides = (flow.vm as unknown as { $: { provides: Record<symbol, unknown> } }).$.provides
  const key = Object.getOwnPropertySymbols(provides).find((k) => String(k) === 'Symbol(vueFlow)')
  expect(key, 'the canvas provides its Vue Flow store').toBeDefined()
  const store = provides[key as symbol] as { panOnScroll: { value: boolean }; zoomOnScroll: { value: boolean } }
  return { ...flags, panOnScroll: store.panOnScroll.value, zoomOnScroll: store.zoomOnScroll.value }
}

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
  // The shell now boots onto the start screen; these tests are about the canvas, so they say so.
  state.view = 'canvas'
  await flushPromises()
  return wrapper
}

const mounted: VueWrapper[] = []

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true })
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listStoredAgentSpecs.mockResolvedValue([])
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  document.body.innerHTML = ''
})

describe('the wheel over the shell canvas', () => {
  it('binds the wheel to zoom and keeps pan-off-scroll off, because the two cannot both be on', async () => {
    const wrapper = await mountShell()
    const flags = wheelFlags(wrapper)

    expect(flags.boundZoomOnScroll).toBe(true)
    expect(flags.boundPanOnScroll).toBeFalsy()
    // The store is what the wheel handler reads, so the resolved pair is the load-bearing assertion.
    expect(flags.zoomOnScroll).toBe(true)
    expect(flags.panOnScroll).toBe(false)
  })

  it('tells the user the wheel zooms, which is the claim the binding has to keep true', async () => {
    const wrapper = await mountShell()
    expect(wrapper.text()).toContain('wheel to zoom')
  })
})
