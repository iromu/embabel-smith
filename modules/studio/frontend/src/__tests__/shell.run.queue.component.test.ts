// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { openStoredAgentSpec } from '../composables/useSpecFiles'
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
const listSources = api.listSources as Mock
const listSkills = api.listSkills as Mock
const listStoredAgentSpecs = api.listStoredAgentSpecs as Mock
const loadStoredAgentSpec = api.loadStoredAgentSpec as Mock
const traces = api.traces as Mock
const simulate = api.simulate as Mock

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

const mounted: ReturnType<typeof mount>[] = []

/** The shell as the app runs it, with the canvas in view so its run controls are on screen. */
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
  // The shell boots onto the start screen and opens nothing by itself; a run goes through a loaded
  // spec, so the shell holds one the way the UI would put it there.
  state.view = 'canvas'
  await openStoredAgentSpec('pipeline')
  await flushPromises()
  return wrapper
}

/** A run that stays in flight until the test resolves it, so the queue is observable mid-run. */
function pendingRun() {
  let resolveFn: (v: unknown) => void = () => undefined
  const promise = new Promise((resolve) => {
    resolveFn = resolve
  })
  simulate.mockReturnValue(promise)
  return { settle: () => resolveFn({ success: true, output: 'done', error: null, errorCode: null, steps: [] }) }
}

function buttonNamed(wrapper: ReturnType<typeof mount>, label: string) {
  return wrapper.findAll('button.cbtn').find((b) => b.text().includes(label))
}

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true })
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listSkills.mockResolvedValue([])
  listStoredAgentSpecs.mockResolvedValue([{ name: 'pipeline', goal: 'Ship it', steps: [] }])
  loadStoredAgentSpec.mockResolvedValue({ spec: SPEC, error: null })
  traces.mockResolvedValue([])
  simulate.mockResolvedValue({ success: true, output: 'done', error: null, errorCode: null, steps: [] })
  state.queue = []
  state.running = false
  state.cancel = false
  state.selected = null
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  document.body.innerHTML = ''
})

describe('the canvas run controls', () => {
  it('puts a queue entry on screen when the Queue button is used', async () => {
    const wrapper = await mountShell()
    const run = pendingRun()

    await buttonNamed(wrapper, 'Queue')!.trigger('click')
    await flushPromises()

    // The count the header and status bar print is the one that changed, and the entry is labelled
    // by the button that made it.
    expect(state.queue).toHaveLength(1)
    expect(state.queue[0].source).toBe('queue')
    expect(wrapper.text()).toContain('queue 1')
    run.settle()
    await flushPromises()
  })

  it('labels the entry by the button that made it, so Queue is not a second Run button', async () => {
    const wrapper = await mountShell()
    const run = pendingRun()

    await buttonNamed(wrapper, 'Run')!.trigger('click')
    await flushPromises()
    expect(state.queue[0].source).toBe('canvas')

    run.settle()
    await flushPromises()
  })

  it('queues behind a run in flight and drains it when that run closes', async () => {
    const wrapper = await mountShell()
    const run = pendingRun()

    await buttonNamed(wrapper, 'Run')!.trigger('click')
    await flushPromises()
    // Run is the disabled-while-running affordance; Queue is the one that stays clickable, and that
    // is the whole difference between the two buttons.
    expect(buttonNamed(wrapper, 'Run')!.attributes('disabled')).toBeDefined()
    expect(buttonNamed(wrapper, 'Queue')!.attributes('disabled')).toBeUndefined()

    await buttonNamed(wrapper, 'Queue')!.trigger('click')
    await flushPromises()
    expect(state.queue).toHaveLength(2)
    expect(simulate).toHaveBeenCalledTimes(1)

    run.settle()
    await vi.waitFor(() => expect(simulate).toHaveBeenCalledTimes(2))
    expect(state.queue).toHaveLength(0)
    expect(state.running).toBe(false)
  })

  it('stops draining once the queue says cancel', async () => {
    const wrapper = await mountShell()
    const run = pendingRun()

    await buttonNamed(wrapper, 'Run')!.trigger('click')
    await flushPromises()
    await buttonNamed(wrapper, 'Queue')!.trigger('click')
    await flushPromises()

    state.cancel = true
    run.settle()
    await flushPromises()
    await vi.waitFor(() => expect(state.running).toBe(false))

    expect(simulate).toHaveBeenCalledTimes(1)
    expect(state.queue).toHaveLength(1)
  })
})
