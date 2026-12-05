import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { QLayout, QPageContainer, Quasar } from 'quasar'
import { VueFlow } from '@vue-flow/core'
import { defineComponent, h, nextTick } from 'vue'
import type { Component } from 'vue'

import ComposePane from '../panes/ComposePane.vue'
import ProcessWorkspace from '../panes/ProcessWorkspace.vue'
import * as api from '../api/client'
import type { ComposePack } from '../compose/model'

// jsdom has no ResizeObserver; Quasar's QResizeObserver and Vue Flow both need it to render.
vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

// Stub the fetch-based calls the two flow editors make; keep the pure helpers real.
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
    importPack: vi.fn(),
    listDiscoveries: vi.fn(),
    listSkills: vi.fn(),
    listStoredPacks: vi.fn(),
    loadStoredPack: vi.fn(),
    savePack: vi.fn(),
    simulate: vi.fn(),
  }
})

const listSources = api.listSources as Mock
const listModels = api.listModels as Mock
const listSkills = api.listSkills as Mock
const listStoredPacks = api.listStoredPacks as Mock
const listDiscoveries = api.listDiscoveries as Mock
const generate = api.generate as Mock

beforeEach(() => {
  vi.clearAllMocks()
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listSkills.mockResolvedValue([])
  listStoredPacks.mockResolvedValue([])
  listDiscoveries.mockResolvedValue([])
})

function mountPane(component: Component) {
  return mount(
    defineComponent({
      setup() {
        return () => h(QLayout, () => h(QPageContainer, () => h(component)))
      },
    }),
    { global: { plugins: [Quasar] } },
  )
}

/**
 * The chrome is only chrome if it sits on the surface rather than under it — a control appended after
 * the canvas would grow the document and break the frame contract the shell is judged on. So every
 * new control is asserted to be a descendant of the canvas element itself.
 */
function onTheSurface(wrapper: ReturnType<typeof mount>, canvasSelector: string, control: string): boolean {
  const canvas = wrapper.find(canvasSelector).element as HTMLElement
  const el = wrapper.find(control).element as HTMLElement
  return canvas.contains(el)
}

/**
 * The zoom readout after a click, as a number. Vue Flow's zoom animation runs on requestAnimationFrame,
 * which jsdom fires asynchronously against vitest's promise queue — so a readout taken straight after
 * the click may still show the pre-click zoom. Poll until it moves off `from`, then read it.
 */
async function settledReadout(wrapper: ReturnType<typeof mount>, control: string, from: number): Promise<number> {
  for (let i = 0; i < 50 && readoutOf(wrapper, control) === from; i++) {
    await new Promise((r) => setTimeout(r, 10))
    await nextTick()
  }
  return readoutOf(wrapper, control)
}

function readoutOf(wrapper: ReturnType<typeof mount>, control: string): number {
  const text = wrapper.find(`${control} b`).text()
  expect(text).toMatch(/^\d+%$/)
  return Number(text.slice(0, -1))
}

/**
 * The ground's inline style, read off the pane component's own bound value. jsdom's CSSOM silently
 * drops a multi-layer background-position (the serialised attribute keeps only background-size), so
 * reading the element would test jsdom's parser rather than the app; the bound value is exactly what
 * Vue hands the browser. The painted pan itself is a browser fact, which the layout contract measures
 * in Chrome.
 */
function groundStyleOf(wrapper: ReturnType<typeof mount>): Record<string, string> {
  const pane = wrapper.findComponent(ProcessWorkspace).exists()
    ? wrapper.findComponent(ProcessWorkspace)
    : wrapper.findComponent(ComposePane)
  const style = (pane.vm as unknown as { groundStyle?: Record<string, string> }).groundStyle
  expect(style, 'the pane binds a ground style from the viewport').toBeDefined()
  // Two layers: the wash pinned to the box, the grain offset by the viewport pan.
  expect(style!.backgroundPosition).toMatch(/^0 0, -?\d+(\.\d+)?px -?\d+(\.\d+)?px$/)
  // One pitch that scales with zoom — a constant would tile without moving.
  expect(style!.backgroundSize).toMatch(/^100% 100%, \d+px \d+px$/)
  return style!
}

const PACK: ComposePack = {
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

async function mountGeneratedWorkspace() {
  generate.mockResolvedValue({ pack: PACK, error: null, errorCode: null })
  const wrapper = mountPane(ProcessWorkspace)
  await flushPromises()
  await wrapper.find('[data-test="pw-generate"]').trigger('click')
  await flushPromises()
  return wrapper
}

async function mountComposeWithStep() {
  const wrapper = mountPane(ComposePane)
  await flushPromises()
  await wrapper.find('[data-test="compose-add-step"]').trigger('click')
  await flushPromises()
  return wrapper
}

describe('process workspace canvas chrome', () => {
  it('floats the zoom control, legend and ground inside the canvas rather than below it', async () => {
    const wrapper = await mountGeneratedWorkspace()
    // The legend shares its corner with the no-selection hint and yields to it, so it appears once
    // a node owns the inspector — click one the way the canvas's own @node-click wiring does.
    wrapper.findComponent(VueFlow).vm.$emit('node-click', { node: { id: 'step-0' } })
    await flushPromises()
    for (const control of ['[data-test="pw-zoom"]', '[data-test="pw-legend"]', '[data-test="pw-ground"]']) {
      expect(wrapper.find(control).exists(), control).toBe(true)
      expect(onTheSurface(wrapper, '.pw-canvas', control), control).toBe(true)
    }
  })

  it('zooms through the flow library in both directions and reads the zoom back off the viewport', async () => {
    const wrapper = await mountGeneratedWorkspace()
    // The pane's fit runs on a timer after generation; an early click would land inside that refit
    // and get overwritten, so let the canvas settle before driving the zoom.
    await new Promise((r) => setTimeout(r, 250))
    const flow = wrapper.findComponent(VueFlow)

    const before = await readoutOf(wrapper, '[data-test="pw-zoom"]')
    await wrapper.get('[aria-label="Zoom out"]').trigger('click')
    const out = await settledReadout(wrapper, '[data-test="pw-zoom"]', before)
    expect(out).toBeLessThan(before)

    const mid = out
    await wrapper.get('[aria-label="Zoom in"]').trigger('click')
    const back = await settledReadout(wrapper, '[data-test="pw-zoom"]', mid)
    expect(back).toBeGreaterThan(mid)

    // The readout is the live viewport zoom, not a counter of what was clicked.
    expect(Math.round(((flow.vm.viewport as unknown as Array<{ zoom: number }>)[0]?.zoom ?? 1) * 100)).toBe(back)
  })

  it('swaps the ground between dots and ruled grid with the toggle', async () => {
    const wrapper = await mountGeneratedWorkspace()
    const ground = wrapper.find('[data-test="pw-ground"]')
    const toggle = wrapper.find('[data-test="pw-grid"]')

    expect(ground.attributes('data-grain')).toBe('0')
    expect(toggle.attributes('aria-pressed')).toBe('false')
    expect(toggle.attributes('aria-label')).toBe('Toggle grid')

    await toggle.trigger('click')
    await flushPromises()
    expect(ground.attributes('data-grain')).toBe('1')
    expect(toggle.attributes('aria-pressed')).toBe('true')

    await toggle.trigger('click')
    await flushPromises()
    expect(ground.attributes('data-grain')).toBe('0')
  })

  it('drives the ground from the viewport so it pans and scales with the graph', async () => {
    const wrapper = await mountGeneratedWorkspace()
    const style = groundStyleOf(wrapper)
    // Two layers: the wash pinned to the box, the grain offset by the viewport pan.
    expect(style.backgroundPosition).toMatch(/^0 0, -?\d+(\.\d+)?px -?\d+(\.\d+)?px$/)
    // One pitch that scales with zoom — a constant here would tile without moving.
    expect(style.backgroundSize).toMatch(/^100% 100%, \d+px \d+px$/)
    expect(Number(style.backgroundSize.match(/, (\d+)px \1px$/)?.[1] ?? style.backgroundSize.match(/(\d+)px/)![1])).toBeGreaterThan(0)
  })

  it('keeps the maximise beside the new grid toggle in the same corner cluster', async () => {
    const wrapper = await mountGeneratedWorkspace()
    const tools = wrapper.find('.pw-canvas .studio-canvas-tools')
    expect(tools.find('[data-test="pw-grid"]').exists()).toBe(true)
    expect(tools.find('[data-test="pw-maximise"]').exists()).toBe(true)
  })
})

describe('compose canvas chrome', () => {
  it('floats the zoom control, legend and ground inside the canvas rather than below it', async () => {
    const wrapper = await mountComposeWithStep()
    for (const control of ['[data-test="compose-zoom"]', '[data-test="compose-legend"]', '[data-test="compose-ground"]']) {
      expect(wrapper.find(control).exists(), control).toBe(true)
      expect(onTheSurface(wrapper, '.compose-canvas', control), control).toBe(true)
    }
  })

  it('zooms through the flow library in both directions and reads the zoom back off the viewport', async () => {
    const wrapper = await mountComposeWithStep()
    const flow = wrapper.findComponent(VueFlow)

    const before = await readoutOf(wrapper, '[data-test="compose-zoom"]')
    await wrapper.get('[aria-label="Zoom out"]').trigger('click')
    const out = await settledReadout(wrapper, '[data-test="compose-zoom"]', before)
    expect(out).toBeLessThan(before)

    const mid = out
    await wrapper.get('[aria-label="Zoom in"]').trigger('click')
    const back = await settledReadout(wrapper, '[data-test="compose-zoom"]', mid)
    expect(back).toBeGreaterThan(mid)

    expect(Math.round(((flow.vm.viewport as unknown as Array<{ zoom: number }>)[0]?.zoom ?? 1) * 100)).toBe(back)
  })

  it('swaps the ground between dots and ruled grid with the toggle', async () => {
    const wrapper = await mountComposeWithStep()
    const ground = wrapper.find('[data-test="compose-ground"]')
    const toggle = wrapper.find('[data-test="compose-grid"]')

    expect(ground.attributes('data-grain')).toBe('0')
    expect(toggle.attributes('aria-pressed')).toBe('false')

    await toggle.trigger('click')
    await flushPromises()
    expect(ground.attributes('data-grain')).toBe('1')
    expect(toggle.attributes('aria-pressed')).toBe('true')
  })

  it('drives the ground from the viewport so it pans and scales with the graph', async () => {
    const wrapper = await mountComposeWithStep()
    const style = groundStyleOf(wrapper)
    expect(style.backgroundPosition).toMatch(/^0 0, -?\d+(\.\d+)?px -?\d+(\.\d+)?px$/)
    expect(style.backgroundSize).toMatch(/^100% 100%, \d+px \d+px$/)
  })

  it('keeps the maximise beside the new grid toggle in the same corner cluster', async () => {
    const wrapper = await mountComposeWithStep()
    const tools = wrapper.find('.compose-canvas .studio-canvas-tools')
    expect(tools.find('[data-test="compose-grid"]').exists()).toBe(true)
    expect(tools.find('[data-test="compose-maximise"]').exists()).toBe(true)
  })
})

describe('canvas chrome stays put when nothing is selected', () => {
  it('the empty process canvas carries its chrome, and the hint owns the legend\'s corner until a node is picked', async () => {
    const wrapper = mountPane(ProcessWorkspace)
    await flushPromises()
    await nextTick()
    expect(wrapper.find('[data-test="pw-zoom"]').exists()).toBe(true)
    // One bottom-left line of text at a time: the hint shows, so the legend does not.
    expect(wrapper.find('[data-test="pw-no-selection"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="pw-legend"]').exists()).toBe(false)
    wrapper.findComponent(VueFlow).vm.$emit('node-click', { node: { id: 'step-0' } })
    await flushPromises()
    expect(wrapper.find('[data-test="pw-legend"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="pw-no-selection"]').exists()).toBe(false)
  })
})
