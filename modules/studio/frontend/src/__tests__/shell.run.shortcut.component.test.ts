// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { flushPromises, mount } from '@vue/test-utils'
import type { VueWrapper } from '@vue/test-utils'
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
const listSources = api.listSources as Mock
const listSkills = api.listSkills as Mock
const listStoredAgentSpecs = api.listStoredAgentSpecs as Mock
const loadStoredAgentSpec = api.loadStoredAgentSpec as Mock
const traces = api.traces as Mock
const simulate = api.simulate as Mock
const run = api.run as Mock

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

/** The shell as the app runs it: one store spec loaded, so a run goes to /api/simulate. */
async function mountShell() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/', name: 'process', component: { render: () => null }, meta: { canvas: true } }],
  })
  router.push('/')
  await router.isReady()
  const wrapper = mount(App, { global: { plugins: [router, [Quasar, { plugins: { Notify } }]] } })
  // The shell answers keys on the window, so an instance left mounted by the previous test would
  // answer them too. afterEach is what makes "the shell is gone" mean gone.
  mounted.push(wrapper)
  await flushPromises()
  // The shell boots onto the start screen and opens nothing by itself, so the spec these runs go
  // through is opened the way the UI opens it.
  state.view = 'canvas'
  await openStoredAgentSpec('pipeline')
  await flushPromises()
  return wrapper
}

const mounted: VueWrapper[] = []

/** A key as the browser delivers it: window-level, no element in focus. */
function pressKey(key: string, modifiers: Record<string, boolean> = {}) {
  window.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, ...modifiers }))
}

/** A key typed into a field: the field is the target and the event bubbles to the window. */
function typeKey(selector: string, key: string) {
  const field = document.createElement(selector === 'contenteditable' ? 'div' : 'input')
  if (selector === 'contenteditable') field.setAttribute('contenteditable', 'true')
  document.body.appendChild(field)
  field.focus()
  field.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true }))
  field.remove()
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
  run.mockResolvedValue({ success: true, output: 'done', error: null, errorCode: null, steps: [] })
  state.running = false
  state.selected = null
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  document.body.innerHTML = ''
})

describe('the R shortcut the shortcuts menu advertises', () => {
  it('runs through the same entry point the Run buttons use', async () => {
    await mountShell()

    pressKey('r')
    await flushPromises()

    expect(simulate).toHaveBeenCalledTimes(1)
  })

  it('runs from the capital R the menu prints', async () => {
    await mountShell()

    pressKey('R')
    await flushPromises()

    expect(simulate).toHaveBeenCalledTimes(1)
  })

  it('does not run when the letter is typed into a field', async () => {
    await mountShell()

    typeKey('input', 'r')
    await flushPromises()

    expect(simulate).not.toHaveBeenCalled()
  })

  it('does not run when the letter is typed into a contenteditable', async () => {
    await mountShell()

    typeKey('contenteditable', 'r')
    await flushPromises()

    expect(simulate).not.toHaveBeenCalled()
  })

  it('does not run when a browser shortcut owns the key', async () => {
    await mountShell()

    pressKey('r', { ctrlKey: true })
    pressKey('r', { metaKey: true })
    pressKey('r', { altKey: true })
    await flushPromises()

    expect(simulate).not.toHaveBeenCalled()
  })

  it('does not stack a second run on top of one already in flight', async () => {
    await mountShell()
    state.running = true

    pressKey('r')
    await flushPromises()

    expect(simulate).not.toHaveBeenCalled()
  })

  it('stops answering R once the shell is gone', async () => {
    const wrapper = await mountShell()
    wrapper.unmount()

    pressKey('r')
    await flushPromises()

    expect(simulate).not.toHaveBeenCalled()
  })
})
