// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { Notify, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'

import App from '../App.vue'
import * as api from '../api/client'
import { state } from '../composables/useWorkspace'
import type { ComposeAgentSpec } from '../compose/model'
import type { Run } from '../workspace/model'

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
    getCostSettings: vi.fn(),
    saveCostSettings: vi.fn(),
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
const getCostSettings = api.getCostSettings as Mock
const saveCostSettings = api.saveCostSettings as Mock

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

/**
 * A run as the studio actually builds one: runFromTrace/runGoal omit tokens and cost because neither
 * TraceInfo nor RunResponse reports them, and the cast is how that omission crosses the type
 * boundary. The cast also keeps this honest if the fields become optional at the type.
 */
function unmeasuredRun(overrides: Partial<Run> = {}): Run {
  return {
    id: 'r1',
    at: new Date('2026-12-04T09:30:00'),
    agent: 'coding/change',
    request: 'Add a flag',
    verdict: 'pass',
    ms: 1200,
    steps: ['draft', 'check'],
    artifacts: [],
    transcript: [],
    ...overrides,
  } as unknown as Run
}

const mounted: ReturnType<typeof mount>[] = []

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
  state.view = 'canvas'
  await flushPromises()
  return wrapper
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
  // Nothing configured: the boot load of the price map succeeds and comes back empty, which is the
  // state the run rows must render as "no money" rather than $0.000.
  getCostSettings.mockResolvedValue({ prices: {} })
  saveCostSettings.mockResolvedValue({ ok: true })
  simulate.mockResolvedValue({ success: true, output: 'done', error: null, errorCode: null, steps: [] })
  state.queue = []
  state.running = false
  state.cancel = false
  state.selected = null
  state.panelOpen = true
  state.rail = 'runs'
})

afterEach(() => {
  for (const wrapper of mounted.splice(0).reverse()) wrapper.unmount()
  document.body.innerHTML = ''
})

describe('figures the shell does not have', () => {
  it('renders a run with no tokens and no cost instead of throwing on the missing cost', async () => {
    const wrapper = await mountShell()

    // Set after mounting: opening the stored spec calls loadRuns, which would replace this row.
    state.runs.splice(0, state.runs.length, unmeasuredRun())
    await flushPromises()

    // The row is on screen — the assertion below would also pass on an empty rail.
    const row = wrapper.find('.hist')
    expect(row.exists()).toBe(true)
    expect(row.text()).toContain('change')
    expect(row.text()).toContain('draft → check')
    expect(row.text()).toContain('1.2s')

    // The crash this guards: `r.cost.toFixed(2)` over a run whose cost was never written.
    expect(row.text()).not.toContain('undefined')
    expect(row.text()).not.toContain('NaN')
    // And the honest shape of the line: the two figures that exist, joined, with nothing in their place.
    expect(row.text()).not.toContain('tok')
  })

  it("keeps the run's own figures when a run does carry them", async () => {
    const wrapper = await mountShell()

    state.runs.splice(0, state.runs.length, unmeasuredRun({ tokens: 900, cost: 0.0123 }))
    await flushPromises()

    const text = wrapper.find('.hist').text()
    expect(text).toContain('900 tok')
    // The money format, pinned exactly and now shared by every rendering site: `$` plus three decimals.
    // A plain toContain('0.01') would pass on a rounded or sigil-less rendering too, so the cell is
    // matched as a whole join segment and the sigil is required by name. This is the assertion that
    // fails when a call site of runMeta starts formatting money its own way again.
    expect(text).toContain('· $0.012 ·')
    expect(text).toContain('$')
  })

  it('prints only the node and the percentage it has while a run is in flight', async () => {
    const wrapper = await mountShell()

    // The two fields the shell writes. step/total/tokens/cost keep the zeros the state starts with,
    // which is exactly what the HUD must not print as if they had been measured.
    state.progress.pct = 40
    state.progress.node = 'patching'
    state.running = true
    await flushPromises()

    const status = wrapper.find('.float--status')
    expect(status.exists()).toBe(true)
    expect(status.text()).toContain('patching')
    // The percentage the shell really has is on screen (the ring's slot is Quasar-rendered, so it is
    // read from the status bar rather than assumed from the float).
    expect(wrapper.text()).toContain('40%')

    expect(status.text()).not.toContain('step 0/0')
    expect(status.text()).not.toContain('0 tok')
    expect(status.text()).not.toContain('0.00')
  })

  it('offers the settings entry as a real control now that something is behind it', async () => {
    const wrapper = await mountShell()

    const settings = wrapper.findAll('.rail__b').find((b) => b.attributes('aria-label') === 'Settings')
    expect(settings).toBeDefined()
    // It used to be disabled and labelled as unavailable; the label now says what it is, and nothing
    // claims to be unavailable that the shell has wired up.
    expect(settings!.attributes('disabled')).toBeUndefined()
    expect(wrapper.text()).not.toContain('not available yet')

    await settings!.trigger('click')
    await flushPromises()
    // Same rail mechanism as the other three: one open panel, owned by the rail.
    expect(state.rail).toBe('settings')
    expect(state.panelOpen).toBe(true)
    expect(wrapper.find('.panel__h b').text()).toBe('Settings')
  })

  it('says which view tab is the selected one to a screen reader, not only to CSS', async () => {
    const wrapper = await mountShell()

    const tabs = wrapper.findAll('[role="tab"]')
    expect(tabs).toHaveLength(2)
    expect(tabs[0].attributes('aria-selected')).toBe('true')
    expect(tabs[1].attributes('aria-selected')).toBe('false')

    await tabs[1].trigger('click')
    expect(tabs[0].attributes('aria-selected')).toBe('false')
    expect(tabs[1].attributes('aria-selected')).toBe('true')
  })

  it('reaches a panel row from the keyboard, which is what a clickable div owes it', async () => {
    const wrapper = await mountShell()

    state.runs.splice(0, state.runs.length, unmeasuredRun())
    await flushPromises()

    const row = wrapper.find('.hist')
    expect(row.attributes('role')).toBe('button')
    expect(row.attributes('tabindex')).toBe('0')

    await row.trigger('keydown.enter')
    expect(state.activeRun).toBe('r1')
  })

  it('names the icon-only header buttons and says whether their popup is open', async () => {
    const wrapper = await mountShell()

    const queue = wrapper.get('button[aria-label="Run queue"]')
    expect(queue.attributes('aria-expanded')).toBe('false')
    await queue.trigger('click')
    expect(queue.attributes('aria-expanded')).toBe('true')

    // The shortcuts trigger owns its menu now, so what it advertises is what it has.
    const help = wrapper.get('button[aria-label="Keyboard shortcuts"]')
    expect(help.attributes('aria-expanded')).toBe('false')
    await help.trigger('click')
    await flushPromises()
    expect(help.attributes('aria-expanded')).toBe('true')
  })
})
