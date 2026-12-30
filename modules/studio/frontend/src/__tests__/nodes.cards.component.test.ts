// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

// Node-card anatomy on both flow canvases: rows carry the type names, handles keep their in:/out:
// ids, and the simulation result drives the card state.
import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { QLayout, QPageContainer, Quasar } from 'quasar'
import { defineComponent, h } from 'vue'

import ComposePane from '../panes/ComposePane.vue'
import ProcessWorkspace from '../panes/ProcessWorkspace.vue'
import * as api from '../api/client'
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
    listSources: vi.fn(),
    listModels: vi.fn(),
    compose: vi.fn(),
    discover: vi.fn(),
    extract: vi.fn(),
    generate: vi.fn(),
    importAgentSpec: vi.fn(),
    listDiscoveries: vi.fn(),
    listStoredAgentSpecs: vi.fn(),
    loadStoredAgentSpec: vi.fn(),
    saveAgentSpec: vi.fn(),
    simulate: vi.fn(),
  }
})

const listSources = api.listSources as Mock
const listModels = api.listModels as Mock
const listStoredAgentSpecs = api.listStoredAgentSpecs as Mock
const listDiscoveries = api.listDiscoveries as Mock
const generate = api.generate as Mock
const simulate = api.simulate as Mock

/** draft -> polish -> goal: two distinct input types and two distinct output types. */
const SPEC: ComposeAgentSpec = {
  manifest: { name: 'pipeline', version: '1.0.0' },
  goal: {
    stepType: 'goal',
    name: 'pipeline',
    description: '',
    outputTypeName: 'Result',
    export: true,
  },
  steps: [
    {
      stepType: 'action',
      name: 'draft',
      description: '',
      inputTypeNames: ['UserInput'],
      outputTypeName: 'Draft',
      prompt: '',
      toolGroups: [],
    },
    {
      stepType: 'action',
      name: 'polish',
      description: '',
      inputTypeNames: ['Draft'],
      outputTypeName: 'Polished',
      prompt: '',
    },
  ],
  types: [],
}

// Panes are mounted attached and never unmounted between tests, so a document-wide query would also
// see an earlier test's mount.
let mounted: ReturnType<typeof mount>[] = []

beforeEach(() => {
  vi.clearAllMocks()
  // Tear down the previous mount properly rather than emptying document.body: these panes register
  // window listeners, and wiping the DOM out from under a live component leaves it half-dead.
  mounted.forEach((w) => w.unmount())
  mounted = []
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listStoredAgentSpecs.mockResolvedValue([])
  listDiscoveries.mockResolvedValue([])
})

// Attached to the body: these panes leave window listeners behind, so a detached mount would answer
// events for the rest of the file.
function mountPane(component: Parameters<typeof h>[0]) {
  const wrapper = mount(
    defineComponent({
      setup() {
        return () => h(QLayout, () => h(QPageContainer, () => h(component)))
      },
    }),
    { attachTo: document.body, global: { plugins: [Quasar] } },
  )
  mounted.push(wrapper)
  return wrapper
}

async function mountGeneratedWorkspace() {
  generate.mockResolvedValue({ spec: SPEC, error: null, errorCode: null })
  const wrapper = mountPane(ProcessWorkspace)
  await flushPromises()
  await wrapper.find('[data-test="pw-generate"]').trigger('click')
  await flushPromises()
  return wrapper
}

/** A compose canvas with one step and a goal, created through the pane's own controls. */
async function mountComposeWithGoal() {
  const wrapper = mountPane(ComposePane)
  await flushPromises()
  await wrapper.find('[data-test="compose-add-step"]').trigger('click')
  await flushPromises()
  return wrapper
}

/** The step editor is a v-show panel, so opening it is what makes its fields findable. */
async function openStepPanel(wrapper: ReturnType<typeof mount>) {
  await wrapper.find('[data-test="compose-tab-step"]').trigger('click')
  await flushPromises()
}

type Found = ReturnType<ReturnType<typeof mount>['findAll']>

function node(wrapper: ReturnType<typeof mount>, id: string) {
  return wrapper.find(`.vue-flow__node[data-id="${id}"]`)
}
function card(wrapper: ReturnType<typeof mount>, id: string) {
  return node(wrapper, id).find('.node')
}
/** The rail's fill. global.css reads it as `width: var(--prog)`, so the value lives on the card. */
function prog(cardEl: ReturnType<typeof card>): string {
  expect(cardEl.find('.node__prog i').exists()).toBe(true)
  return (cardEl.element as HTMLElement).style.getPropertyValue('--prog')
}
function texts(rows: Found): string[] {
  return rows.map((r) => r.text())
}

describe('process workspace node cards', () => {
  it('draws each step as a proto card: strip, glyph, kind word, and the title', async () => {
    const wrapper = await mountGeneratedWorkspace()
    const c = card(wrapper, 'step-0')
    expect(c.exists()).toBe(true)
    expect(c.classes()).toContain('compose-node--step')
    expect(c.attributes('data-kind')).toBe('step')
    expect((c.element as HTMLElement).style.getPropertyValue('--cat')).not.toBe('')

    expect(c.find('.node__top').exists()).toBe(true)
    expect(c.findAll('.node__glyph')).toHaveLength(1)
    expect(c.find('.node__head b').text()).toBe('draft')
    expect(c.find('.node__kind').text()).toBe('Step')
    expect(c.find('.node__glyph i').text()).not.toBe(
      card(wrapper, 'goal').find('.node__glyph i').text(),
    )
  })

  it('names every input type in its own labelled row carrying the in:<Type> handle', async () => {
    const wrapper = await mountGeneratedWorkspace()
    const rows = card(wrapper, 'step-1').findAll('.node__row')
    expect(texts(rows)).toEqual(['Draft'])
    const handle = rows[0].find('.vue-flow__handle-left')
    expect(handle.exists()).toBe(true)
    expect(handle.attributes('data-handleid')).toBe('in:Draft')
    // jsdom normalizes the pane's `50.00%` to `50%`; the two-input case below pins the exact values.
    expect((handle.element as HTMLElement).style.top).toBe('50%')
  })

  it('puts the produced type in an output row carrying the out:<Type> handle', async () => {
    const wrapper = await mountGeneratedWorkspace()
    const out = card(wrapper, 'step-0').find('.node__out')
    expect(out.text()).toBe('Draft')
    expect(out.find('.vue-flow__handle-right').attributes('data-handleid')).toBe('out:Draft')
  })

  it('renders the goal as a distinct card with a single consume row for its type', async () => {
    const wrapper = await mountGeneratedWorkspace()
    const c = card(wrapper, 'goal')
    expect(c.exists()).toBe(true)
    expect(c.classes()).toContain('compose-node--goal')
    expect(c.attributes('data-kind')).toBe('goal')
    expect(c.find('.node__head b').text()).toBe('pipeline')
    expect(c.find('.node__kind').text()).toBe('Goal')
    expect(c.find('.node__out').exists()).toBe(false)
    const rows = c.findAll('.node__row')
    expect(texts(rows)).toEqual(['Result'])
    expect(rows[0].find('.vue-flow__handle-left').attributes('data-handleid')).toBe('in:Result')
  })

  it('carries the simulated run onto the card: state, badge, progress fill', async () => {
    const wrapper = await mountGeneratedWorkspace()
    expect(card(wrapper, 'step-0').attributes('data-state')).toBeUndefined()

    simulate.mockResolvedValue({
      success: true,
      output: '',
      error: null,
      errorCode: null,
      steps: [
        { name: 'draft', status: 'completed', durationMs: 12, outputExcerpt: 'x' },
        { name: 'polish', status: 'failed', durationMs: 3, outputExcerpt: '' },
      ],
    })
    await wrapper.find('[data-test="pw-simulate"]').trigger('click')
    await flushPromises()

    expect(card(wrapper, 'step-0').attributes('data-state')).toBe('completed')
    expect(card(wrapper, 'step-0').classes()).toContain('compose-node--sim')
    expect(card(wrapper, 'step-0').find('.node__badge').text()).toBe('done')
    // The fill is driven off the same status: a step the run finished reads as full.
    expect(prog(card(wrapper, 'step-0'))).toBe('100%')
    expect(card(wrapper, 'step-1').attributes('data-state')).toBe('failed')
    expect(card(wrapper, 'step-1').find('.node__badge').text()).toBe('failed')
    expect(prog(card(wrapper, 'step-1'))).toBe('0%')
  })

  it('carries the step category as the shared k-step ramp, not a bare index', async () => {
    // --cat must be a var() reference into the --k-step-1..6 ramp: a bare index makes every consumer
    // invalid at computed-value time, so the strip and glyph render colorless.
    const wrapper = await mountGeneratedWorkspace()
    const cat0 = (card(wrapper, 'step-0').element as HTMLElement).style.getPropertyValue('--cat')
    const cat1 = (card(wrapper, 'step-1').element as HTMLElement).style.getPropertyValue('--cat')
    expect(cat0).toMatch(/^var\(--k-step-[1-6]\)$/)
    expect(cat1).toMatch(/^var\(--k-step-[1-6]\)$/)
    expect(cat0).not.toBe(cat1)
  })

  it('keeps the inspector contract: clicking a card opens it, closing leaves the card alone', async () => {
    const wrapper = await mountGeneratedWorkspace()
    expect(wrapper.find('[data-test="pw-inspector"]').exists()).toBe(false)

    await node(wrapper, 'step-0').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-test="pw-inspector"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="pw-inspector"]').text()).toContain('draft')

    await wrapper.find('[data-test="pw-inspector-close"]').trigger('click')
    await flushPromises()
    expect(wrapper.find('[data-test="pw-inspector"]').exists()).toBe(false)
    expect(card(wrapper, 'step-0').exists()).toBe(true)
  })
})

describe('compose node cards', () => {
  it('draws a new step as a proto card wired to the fields the editor holds', async () => {
    const wrapper = await mountComposeWithGoal()
    const c = card(wrapper, 'step-1')
    expect(c.exists()).toBe(true)
    expect(c.attributes('data-kind')).toBe('step')
    expect(c.find('.node__top').exists()).toBe(true)
    expect(c.findAll('.node__glyph')).toHaveLength(1)
    expect(c.find('.node__head b').text()).toBe('step1')
    expect(c.find('.node__kind').text()).toBe('Step')
    expect(c.find('.node__row label').text()).toBe('UserInput')
    expect(c.find('.node__out').text()).toBe('Step1Out')
  })

  it('follows an edited output type into the output row and its handle id', async () => {
    const wrapper = await mountComposeWithGoal()
    await openStepPanel(wrapper)
    await wrapper.find('[data-test="compose-step-output"]').setValue('Outcome')
    await flushPromises()

    const out = card(wrapper, 'step-1').find('.node__out')
    expect(out.text()).toBe('Outcome')
    expect(out.find('.vue-flow__handle-right').attributes('data-handleid')).toBe('out:Outcome')
  })

  it('spreads a multi-input step down its left edge, one labelled row per type', async () => {
    const wrapper = await mountComposeWithGoal()
    await openStepPanel(wrapper)
    await wrapper.find('[data-test="compose-step-input"]').setValue('MarketData')
    await wrapper.find('[data-test="compose-step-input-add"]').trigger('click')
    await flushPromises()

    const rows = card(wrapper, 'step-1').findAll('.node__row')
    expect(texts(rows)).toEqual(['UserInput', 'MarketData'])
    const handles = rows.map((r) => r.find('.vue-flow__handle-left'))
    expect(handles.map((h) => h.attributes('data-handleid'))).toEqual(['in:UserInput', 'in:MarketData'])
    // Two handles stacked at the same midpoint would be one grabbable port, not two.
    expect(handles.map((h) => (h.element as HTMLElement).style.top)).toEqual(['33.33%', '66.67%'])
  })

  it('renders the goal distinctly and keeps its single consume handle', async () => {
    const wrapper = await mountComposeWithGoal()
    await wrapper.find('[data-test="compose-add-goal"]').trigger('click')
    await flushPromises()
    const c = card(wrapper, 'goal')
    expect(c.classes()).toContain('compose-node--goal')
    expect(c.attributes('data-kind')).toBe('goal')
    expect(c.find('.node__head b').text()).toBe('goal')
    expect(c.find('.node__kind').text()).toBe('Goal')
    expect(c.find('.node__out').exists()).toBe(false)
    expect(c.find('.node__row .vue-flow__handle-left').attributes('data-handleid')).toBe('in:Result')
  })
})
