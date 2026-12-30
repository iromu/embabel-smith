// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The canvas's domain-type toggle: what the press contracts a loaded graph into — the types off, the
 * paths through them reconnected, the remainder reflowed — what it gives back, and the places the
 * state must outlive the click: the selection and a spec switch.
 */

import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { forgetInstalledGraph, loadedSpec, loadSpecGraph } from '../workspace/graph'
import { edges, nodes, state } from '../composables/useWorkspace'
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
const loadStoredAgentSpec = api.loadStoredAgentSpec as Mock

const mounted: VueWrapper[] = []

/**
 * The spec the canvas draws for these tests: two steps handing a Draft type over, a framework entry
 * the first step reads, and a skill the first step references — one node of every kind the
 * projection cares about.
 */
const PIPELINE: ComposeAgentSpec = {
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
      references: ['web-search'],
    },
    {
      stepType: 'action',
      name: 'finish',
      description: '',
      inputTypeNames: ['Draft'],
      outputTypeName: 'Result',
      prompt: '',
    },
  ],
  types: [{ name: 'Draft', description: '' }],
}

/** The shell as the app runs it, over the graph the store just supplied. */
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

/** The store answers with the pipeline spec and the canvas draws it. */
async function loadPipeline(): Promise<void> {
  loadStoredAgentSpec.mockResolvedValue({ spec: PIPELINE, error: null })
  expect(await loadSpecGraph('pipeline')).toBe(true)
}

const typesToggle = (wrapper: VueWrapper) => wrapper.find('[data-test="canvas-types"]')

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true })
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listStoredAgentSpecs.mockResolvedValue([])
  // The workspace state is module-level and outlives one mount; every test starts from the boot —
  // an empty canvas, no spec named, no install standing.
  state.hideTypes = false
  state.selected = null
  state.rail = 'spec'
  state.panelOpen = false
  state.spec = ''
  state.agent = ''
  forgetInstalledGraph()
  loadedSpec.value = null
  nodes.value.splice(0, nodes.value.length)
  edges.value.splice(0, edges.value.length)
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  document.body.innerHTML = ''
})

describe('the domain-type toggle on the workspace canvas', () => {
  it('sits in the corner tools and says what the press will do', async () => {
    const wrapper = await mountShell()
    const toggle = typesToggle(wrapper)
    expect(toggle.exists()).toBe(true)
    expect(wrapper.find('.float--tools [data-test="canvas-types"]').exists()).toBe(true)
    expect(toggle.attributes('aria-pressed')).toBe('false')
    expect(toggle.attributes('aria-label')).toBe('Hide domain type nodes')

    await toggle.trigger('click')
    await flushPromises()
    expect(toggle.attributes('aria-pressed')).toBe('true')
    expect(toggle.attributes('aria-label')).toBe('Show domain type nodes')
  })

  it('contracts the graph: types off, their paths reconnected, the remainder kept', async () => {
    await loadPipeline()
    const wrapper = await mountShell()
    // The edges that run through the spec's own types, named outright — the entry type's edges are
    // not among them, because the entry type is not a domain type and stays on the canvas.
    const throughTypes = [
      'step:draft.out:Draft->type:Draft.in:Draft',
      'type:Draft.out:Draft->step:finish.in:Draft',
      'step:finish.out:Result->type:Result.in:Result',
    ]
    for (const id of throughTypes) {
      expect(wrapper.find(`.vue-flow__edge[data-id="${id}"]`).exists(), id).toBe(true)
    }
    const draftBefore = nodes.value.find((n) => n.id === 'step:draft')!.position
    const finishBefore = nodes.value.find((n) => n.id === 'step:finish')!.position

    await typesToggle(wrapper).trigger('click')
    await flushPromises()

    // The domain types are off the canvas...
    expect(wrapper.find('.vue-flow__node[data-id="type:Draft"]').exists()).toBe(false)
    expect(wrapper.find('.vue-flow__node[data-id="type:Result"]').exists()).toBe(false)
    for (const id of throughTypes) {
      expect(wrapper.find(`.vue-flow__edge[data-id="${id}"]`).exists(), id).toBe(false)
    }
    // ...and the paths the types carried are reconnected: draft feeds finish, finish achieves the
    // goal through the type it used to run through.
    expect(wrapper.find('.vue-flow__edge[data-id="step:draft.out:Draft->step:finish.in:Draft"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__edge[data-id="step:finish.out:Result->goal:pipeline.in:Result"]').exists()).toBe(true)
    // What is not a domain type stays: steps, skills, goals — and the entry type with its lines.
    expect(wrapper.find('.vue-flow__node[data-id="step:finish"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__node[data-id="skill:web-search"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__node[data-id="goal:pipeline"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__node[data-id="type:UserInput"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__edge[data-id="type:UserInput.out:UserInput->step:draft.in:UserInput"]').exists()).toBe(true)

    await typesToggle(wrapper).trigger('click')
    await flushPromises()
    expect(wrapper.find('.vue-flow__node[data-id="type:Draft"]').exists()).toBe(true)
    for (const id of throughTypes) {
      expect(wrapper.find(`.vue-flow__edge[data-id="${id}"]`).exists(), id).toBe(true)
    }
    expect(wrapper.find('.vue-flow__edge[data-id="step:draft.out:Draft->step:finish.in:Draft"]').exists()).toBe(false)
    // Showing gives the layout back: the nodes are where the contraction found them.
    expect(nodes.value.find((n) => n.id === 'step:draft')!.position).toEqual(draftBefore)
    expect(nodes.value.find((n) => n.id === 'step:finish')!.position).toEqual(finishBefore)
  })

  it('drops the focus when the selected node is one it hides', async () => {
    await loadPipeline()
    const wrapper = await mountShell()
    await wrapper.find('.vue-flow__node[data-id="type:Draft"]').trigger('click')
    await flushPromises()
    expect(state.selected).toBe('type:Draft')

    await typesToggle(wrapper).trigger('click')
    await flushPromises()
    expect(state.selected).toBe(null)
  })

  it('lifts the toggle when the spec panel focuses a type the projection took off', async () => {
    await loadPipeline()
    const wrapper = await mountShell()
    state.rail = 'spec'
    state.panelOpen = true
    await flushPromises()
    await typesToggle(wrapper).trigger('click')
    await flushPromises()
    expect(wrapper.find('.vue-flow__node[data-id="type:Draft"]').exists()).toBe(false)

    // The panel lists the loaded spec's types even while the toggle hides them; picking one must
    // bring the graph back rather than centre a node that is not there. The title is the type's own
    // word — a step's note can name the same type without being the type.
    const entry = wrapper.findAll('.entry').find((e) => e.find('b').text() === 'Draft')
    expect(entry).toBeDefined()
    await entry!.trigger('click')
    await flushPromises()

    expect(state.hideTypes).toBe(false)
    expect(wrapper.find('.vue-flow__node[data-id="type:Draft"]').exists()).toBe(true)
    expect(state.selected).toBe('type:Draft')
  })

  it('lets a spec loaded under the toggle arrive with its types already contracted out', async () => {
    const wrapper = await mountShell()
    await typesToggle(wrapper).trigger('click')
    await flushPromises()

    await loadPipeline()
    await flushPromises()

    // The spec's own domain types are contracted out; the framework entry type is not a domain
    // type and stays.
    expect(wrapper.find('.vue-flow__node[data-id="type:Draft"]').exists()).toBe(false)
    expect(wrapper.find('.vue-flow__node[data-id="type:Result"]').exists()).toBe(false)
    expect(wrapper.find('.vue-flow__node[data-id="type:UserInput"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__node[data-id="step:draft"]').exists()).toBe(true)
    expect(nodes.value.some((n) => n.data.kind === 'type')).toBe(false)
    // The paths the types carried are reconnected: draft feeds finish, finish achieves the goal.
    expect(wrapper.find('.vue-flow__edge[data-id="step:draft.out:Draft->step:finish.in:Draft"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__edge[data-id="step:finish.out:Result->goal:pipeline.in:Result"]').exists()).toBe(true)
    // The skill line runs through no type, so it renders — proof the store took the loaded graph
    // whole, nodes and edges alike, and not only the nodes.
    expect(wrapper.find('.vue-flow__node[data-id="skill:web-search"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__edge[data-id="skill:web-search.out:ref->step:draft.in:refs"]').exists()).toBe(true)
  })
})
