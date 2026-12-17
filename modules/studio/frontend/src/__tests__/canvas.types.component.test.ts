// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The canvas's domain-type toggle: what the press contracts the graph into — the types off, the
 * paths through them reconnected, the remainder reflowed — what it gives back, and the places the
 * state must outlive the click: the selection and a pack switch.
 */

import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { forgetInstalledGraph, loadPackGraph } from '../workspace/graph'
import { edges, nodes, state } from '../composables/useWorkspace'
import type { ComposePack } from '../compose/model'
import type { EmbabelSmithEdge, EmbabelSmithNode } from '../workspace/model'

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
    loadStoredPack: vi.fn(),
    traces: vi.fn(),
    simulate: vi.fn(),
    run: vi.fn(),
    checkTrust: vi.fn(),
  }
})

const getStatus = api.getStatus as Mock
const listModels = api.listModels as Mock
const listStoredPacks = api.listStoredPacks as Mock
const loadStoredPack = api.loadStoredPack as Mock

const mounted: VueWrapper[] = []

/** The demo graph as the workspace boots with, cloned by value so each test restores it cleanly. */
const demoNodes = JSON.parse(JSON.stringify(nodes.value)) as EmbabelSmithNode[]
const demoEdges = JSON.parse(JSON.stringify(edges.value)) as EmbabelSmithEdge[]

/** The shell as the app runs it, with the demo graph the workspace boots with on the canvas. */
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

const typesToggle = (wrapper: VueWrapper) => wrapper.find('[data-test="canvas-types"]')

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true })
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listStoredPacks.mockResolvedValue([])
  // The workspace state is module-level and outlives one mount; every test starts from the boot.
  // The graph module's install outlives it too, so a test that loaded a pack forgets it here, and
  // the demo graph is restored by value so a replaced canvas leaves no trace.
  state.hideTypes = false
  state.selected = null
  state.rail = 'pack'
  state.panelOpen = false
  forgetInstalledGraph()
  nodes.value.splice(0, nodes.value.length, ...JSON.parse(JSON.stringify(demoNodes)))
  edges.value.splice(0, edges.value.length, ...JSON.parse(JSON.stringify(demoEdges)))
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

  it('contracts the graph: types off, their paths reconnected, the remainder reflowed', async () => {
    const wrapper = await mountShell()
    // The edges that run through the pack's own types, named outright — the entry type's edges are
    // not among them, because the entry type is not a domain type and stays on the canvas.
    const throughTypes = [
      'step:locate.out:RepoMap->type:RepoMap.in:data',
      'type:RepoMap.out:data->step:patch.in:RepoMap',
      'step:patch.out:ChangeSet->type:ChangeSet.in:data',
      'step:check.out:BuildReport->type:BuildReport.in:data',
    ]
    for (const id of throughTypes) {
      expect(wrapper.find(`.vue-flow__edge[data-id="${id}"]`).exists(), id).toBe(true)
    }
    // The demo's rows stack locate and patch in one column; the reflow must break that.
    const locateBefore = nodes.value.find((n) => n.id === 'step:locate')!.position
    const patchBefore = nodes.value.find((n) => n.id === 'step:patch')!.position
    expect(patchBefore.x).toBe(locateBefore.x)

    await typesToggle(wrapper).trigger('click')
    await flushPromises()

    // The domain types are off the canvas...
    expect(wrapper.find('.vue-flow__node[data-id="type:RepoMap"]').exists()).toBe(false)
    expect(wrapper.find('.vue-flow__node[data-id="type:ChangeSet"]').exists()).toBe(false)
    for (const id of throughTypes) {
      expect(wrapper.find(`.vue-flow__edge[data-id="${id}"]`).exists(), id).toBe(false)
    }
    // ...and the path RepoMap carried is reconnected: locate feeds patch directly. ChangeSet and
    // BuildReport fed no step, so their lines simply end.
    expect(wrapper.find('.vue-flow__edge[data-id="step:locate.out:RepoMap->step:patch.in:RepoMap"]').exists()).toBe(true)
    // What is not a domain type stays: steps, skills, agents, goals — and the entry type with its lines.
    expect(wrapper.find('.vue-flow__node[data-id="step:patch"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__node[data-id="skill:repo-map"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__node[data-id="goal:codeChangeApplied"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__node[data-id="type:UserInput"]').exists()).toBe(true)
    expect(wrapper.find('.vue-flow__edge[data-id="type:UserInput.out:data->step:locate.in:UserInput"]').exists()).toBe(true)
    // The reflow: the reconnecting edge ranks patch after locate, so the column gap closes.
    const locateAfter = nodes.value.find((n) => n.id === 'step:locate')!.position
    const patchAfter = nodes.value.find((n) => n.id === 'step:patch')!.position
    expect(patchAfter.x).toBeGreaterThan(locateAfter.x)

    await typesToggle(wrapper).trigger('click')
    await flushPromises()
    expect(wrapper.find('.vue-flow__node[data-id="type:RepoMap"]').exists()).toBe(true)
    for (const id of throughTypes) {
      expect(wrapper.find(`.vue-flow__edge[data-id="${id}"]`).exists(), id).toBe(true)
    }
    expect(wrapper.find('.vue-flow__edge[data-id="step:locate.out:RepoMap->step:patch.in:RepoMap"]').exists()).toBe(false)
    // Showing gives the layout back: the rows are as they were before the contraction.
    expect(nodes.value.find((n) => n.id === 'step:locate')!.position).toEqual(locateBefore)
    expect(nodes.value.find((n) => n.id === 'step:patch')!.position).toEqual(patchBefore)
  })

  it('drops the focus when the selected node is one it hides', async () => {
    const wrapper = await mountShell()
    await wrapper.find('.vue-flow__node[data-id="type:RepoMap"]').trigger('click')
    await flushPromises()
    expect(state.selected).toBe('type:RepoMap')

    await typesToggle(wrapper).trigger('click')
    await flushPromises()
    expect(state.selected).toBe(null)
  })

  it('lifts the toggle when the pack panel focuses a type the projection took off', async () => {
    const wrapper = await mountShell()
    state.rail = 'pack'
    state.panelOpen = true
    await flushPromises()
    await typesToggle(wrapper).trigger('click')
    await flushPromises()
    expect(wrapper.find('.vue-flow__node[data-id="type:RepoMap"]').exists()).toBe(false)

    // The panel lists the demo vocabulary's types even while the toggle hides them; picking one
    // must bring the graph back rather than centre a node that is not there. The title is the
    // entry's own word — a step's note can name the same type without being the type.
    const entry = wrapper.findAll('.entry').find((e) => e.find('b').text() === 'RepoMap')
    expect(entry).toBeDefined()
    await entry!.trigger('click')
    await flushPromises()

    expect(state.hideTypes).toBe(false)
    expect(wrapper.find('.vue-flow__node[data-id="type:RepoMap"]').exists()).toBe(true)
    expect(state.selected).toBe('type:RepoMap')
  })

  it('lets a pack loaded under the toggle arrive with its types already contracted out', async () => {
    const pack: ComposePack = {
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
    loadStoredPack.mockResolvedValue({ pack, error: null })
    const wrapper = await mountShell()
    await typesToggle(wrapper).trigger('click')
    await flushPromises()

    expect(await loadPackGraph('pipeline')).toBe(true)
    await flushPromises()

    // The pack's own domain types are contracted out; the framework entry type is not a domain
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
