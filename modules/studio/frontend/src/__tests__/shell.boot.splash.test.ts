// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

/**
 * The boot curtain. The studio boots onto the splash, which checks what the user is about to rely
 * on — the model endpoint enabled, the database answering — counts the agents the store holds, and
 * then hands off to the welcome screen without waiting for a click. A failed check names itself on
 * its line but never blocks the door; the shell's own reporting carries the reason forward.
 */

import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { loadedSpec } from '../workspace/graph'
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
    listStoredMultiAgentSpecs: vi.fn(),
    loadStoredAgentSpec: vi.fn(),
    traces: vi.fn(),
    simulate: vi.fn(),
    run: vi.fn(),
    checkTrust: vi.fn(),
    getStorageStatus: vi.fn(),
  }
})

const getStatus = api.getStatus as Mock
const listModels = api.listModels as Mock
const listSources = api.listSources as Mock
const listSkills = api.listSkills as Mock
const listStoredAgentSpecs = api.listStoredAgentSpecs as Mock
const listStoredMultiAgentSpecs = api.listStoredMultiAgentSpecs as Mock
const traces = api.traces as Mock
const getStorageStatus = api.getStorageStatus as Mock

const mounted: Array<ReturnType<typeof mount>> = []

/** The shell as the app runs it; the view is left at its boot default so the splash is what shows. */
async function mountShell() {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/', name: 'home', component: { render: () => null }, meta: { canvas: true } }],
  })
  router.push('/')
  await router.isReady()
  const wrapper = mount(App, { global: { plugins: [router, [Quasar, { plugins: { Notify } }]] } })
  mounted.push(wrapper)
  await flushPromises()
  return wrapper
}

/** One check line's rendered state and detail. The mount is detached, so the line is read from the
 * wrapper's element, not the document — only teleported content (Notify, dialogs) lives there. */
function line(wrapper: ReturnType<typeof mount>, testId: string): { state: string | undefined; text: string } {
  const el = wrapper.element.querySelector(`[data-test="${testId}"]`)
  if (!el) throw new Error(`the splash does not show the ${testId} line`)
  return { state: el.getAttribute('data-state') ?? undefined, text: el.textContent ?? '' }
}

/** The curtain waits its display beat before the fade; the hand-off is the assertion that closes it. */
async function handedOff(): Promise<void> {
  await vi.waitFor(() => expect(state.view).toBe('welcome'), { timeout: 5000 })
}

beforeEach(() => {
  vi.clearAllMocks()
  getStatus.mockResolvedValue({ configured: true, model: 'gpt-4.1', error: null })
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listSkills.mockResolvedValue([])
  listStoredAgentSpecs.mockResolvedValue([{ name: 'pipeline', goal: 'Ship it', steps: 2 }])
  listStoredMultiAgentSpecs.mockResolvedValue([])
  traces.mockResolvedValue([])
  getStorageStatus.mockResolvedValue({ mode: 'external', endpoint: null, error: null })
  loadedSpec.value = null
  state.queue = []
  state.running = false
  state.view = 'splash'
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  document.querySelectorAll('#q-notify .q-notifications__list').forEach((n) => {
    n.innerHTML = ''
  })
})

describe('the boot curtain', () => {
  it('stands in for the welcome screen at boot and reports the model it checked', async () => {
    const wrapper = await mountShell()
    expect(wrapper.find('[data-test="splash-screen"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="welcome-screen"]').exists()).toBe(false)

    // Wait for all checks to settle (agents settles last due to the stagger).
    await vi.waitFor(() => expect(line(wrapper, 'splash-agents').state).toBe('ok'), { timeout: 2000 })
    expect(line(wrapper, 'splash-model').text).toContain('gpt-4.1')
    expect(line(wrapper, 'splash-database').text).toContain('connected')
  })

  it('counts the agents the store holds, specs and multi-agent-specs together', async () => {
    listStoredMultiAgentSpecs.mockResolvedValue([{ name: 'fleet', agentCount: 3 }])
    const wrapper = await mountShell()

    await vi.waitFor(() => expect(line(wrapper, 'splash-agents').state).toBe('ok'))
    expect(line(wrapper, 'splash-agents').text).toContain('4 agents')
  })

  it('names a model that is not configured on its line and still hands off', async () => {
    getStatus.mockResolvedValue({ configured: false, model: null, error: 'no endpoint set' })
    const wrapper = await mountShell()

    await vi.waitFor(() => expect(line(wrapper, 'splash-model').state).toBe('fail'))
    expect(line(wrapper, 'splash-model').text).toContain('no endpoint set')
    await handedOff()
  })

  it('reports an unreachable database on both lines and never holds the door', async () => {
    listStoredAgentSpecs.mockRejectedValue(new Error('connection refused'))
    const wrapper = await mountShell()

    // Wait for all checks to settle (agents settles last due to the stagger).
    await vi.waitFor(() => expect(line(wrapper, 'splash-agents').state).toBe('fail'), { timeout: 2000 })
    expect(line(wrapper, 'splash-database').text).toContain('unreachable')
    await handedOff()
  })

  it('names the H2 fallback on the database line instead of claiming a plain connection', async () => {
    getStorageStatus.mockResolvedValue({ mode: 'fallback-h2', endpoint: 'jdbc:h2:/fallback', error: 'Cannot connect' })
    const wrapper = await mountShell()

    await vi.waitFor(() => expect(line(wrapper, 'splash-agents').state).toBe('ok'), { timeout: 2000 })
    expect(line(wrapper, 'splash-database').text).toContain('H2 fallback')
    await handedOff()
  })

  it('hands off to the welcome screen once the checks settle', async () => {
    await mountShell()
    await handedOff()
  })
})
