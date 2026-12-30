// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { QLayout, QPageContainer, Quasar } from 'quasar'
import { defineComponent, h } from 'vue'

import ProcessWorkspace from '../panes/ProcessWorkspace.vue'
// The pane's own source, so the test can assert the anchor contract its scoped CSS declares.
import paneSource from '../panes/ProcessWorkspace.vue?raw'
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

// draft -> polish -> goal: each step consumes what the previous one produces, so the inspector can
// name a real producer for every input and a real consumer for every output.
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
      outputTypeName: 'Result',
      prompt: '',
      toolGroups: ['file'],
    },
  ],
  types: [],
}

// Panes are never unmounted between tests in this repo's pattern, so document-wide queries would
// also see earlier mounts; everything resolves through `q`, against the last pane mounted.
let mounted: ReturnType<typeof mount>[] = []

async function mountGenerated() {
  generate.mockResolvedValue({ spec: SPEC, error: null, errorCode: null })
  const wrapper = mount(
    defineComponent({
      setup() {
        return () => h(QLayout, () => h(QPageContainer, () => h(ProcessWorkspace)))
      },
    }),
    // Attached to the document so a `document.querySelector` after unmount really proves a dead
    // pane left nothing behind — detached mounts live in a fragment outside `document`.
    { attachTo: document.body, global: { plugins: [Quasar] } },
  )
  mounted.push(wrapper)
  await flushPromises()
  await wrapper.find('[data-test="pw-generate"]').trigger('click')
  await flushPromises()
}

function q(selector: string) {
  return mounted[mounted.length - 1].find(selector)
}

async function focusNode(id: string) {
  await q(`.vue-flow__node[data-id="${id}"]`).trigger('click')
  await flushPromises()
}

async function click(selector: string) {
  await q(selector).trigger('click')
  await flushPromises()
}

async function typeInto(selector: string, value: string) {
  await q(selector).setValue(value)
  await flushPromises()
}

function escapeKey() {
  window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
  return flushPromises()
}

/**
 * jsdom lays nothing out, so layout height is not decidable here; DOM order is, and the CSS contract
 * (absolute inside the clipped canvas, its own scroll area) carries the rest.
 */
function hooksAfterCanvas(): string[] {
  const host = q('[data-test="pw-canvas"]').element
  let el: Element | null = host
  while (el && !el.parentElement?.classList.contains('section-card__body')) el = el.parentElement
  const body = el?.parentElement
  if (!body) return ['<canvas host not found>']
  const seen: string[] = []
  for (let sib = body.nextElementSibling; sib; sib = sib.nextElementSibling) {
    sib.querySelectorAll('[data-test]').forEach((n) => seen.push(n.getAttribute('data-test')!))
  }
  return seen
}

beforeEach(() => {
  vi.clearAllMocks()
  mounted = []
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listStoredAgentSpecs.mockResolvedValue([])
  listDiscoveries.mockResolvedValue([])
})

describe('process workspace inspector', () => {
  it('opens the editor over the canvas instead of appending a section below it', async () => {
    await mountGenerated()
    const host = q('[data-test="pw-canvas"]')
    expect(host.exists()).toBe(true)

    await focusNode('step-1')
    const insp = q('[data-test="pw-inspector"]')
    expect(insp.exists()).toBe(true)
    expect(host.element.contains(insp.element)).toBe(true)
    expect(
      host.element.compareDocumentPosition(insp.element) & Node.DOCUMENT_POSITION_CONTAINED_BY,
    ).toBeTruthy()
    expect(q('[data-test="pw-editor-wrap"]').exists()).toBe(false)
    expect(hooksAfterCanvas()).toEqual([])
  })

  it('rides the top-right corner beside the work instead of centring across the middle row', async () => {
    // jsdom lays nothing out, so a rect comparison would be vacuous; what is decidable here is the
    // anchor contract in the pane's own scoped block. Chrome holds the painted proof.
    const css = paneSource
    const block = css.match(/\.pw-inspector\s*\{([^}]*)\}/)?.[1] ?? ''

    await mountGenerated()
    await focusNode('step-1')
    const insp = q('[data-test="pw-inspector"]')
    expect(insp.exists()).toBe(true)
    // Still the canvas's own descendant — the anchor moved, the containment did not.
    expect(q('[data-test="pw-canvas"]').element.contains(insp.element)).toBe(true)

    expect(block).toMatch(/top:\s*52px/) // clears the canvas's corner tools on that edge
    expect(block).not.toMatch(/translateY\(-50%\)/) // no vertical centring: that sat over the cards
    expect(block).toMatch(/animation:\s*pw-inslide/) // enters from the edge rather than blinking in
    expect(css).toMatch(/@media \(prefers-reduced-motion: reduce\)[\s\S]*?\.pw-inspector\s*\{\s*animation:\s*none/)
  })

  it('closes with Escape, leaving the canvas where it was', async () => {
    await mountGenerated()
    const canvas = q('[data-test="pw-canvas"]').element
    await focusNode('step-1')
    expect(q('[data-test="pw-inspector"]').exists()).toBe(true)

    await escapeKey()
    expect(q('[data-test="pw-inspector"]').exists()).toBe(false)
    expect(q('[data-test="pw-no-selection"]').exists()).toBe(true)
    expect(q('[data-test="pw-canvas"]').element).toBe(canvas)

    // Unmounting takes the listener with it, or a dead pane still answers Escape. Query the live
    // wrapper before tearing it down — after unmount its own DOM queries go stale.
    const live = mounted[mounted.length - 1]
    await focusNode('step-0')
    expect(live.find('[data-test="pw-inspector"]').exists()).toBe(true)
    live.unmount()
    escapeKey()
    await flushPromises()
    expect(document.querySelector('[data-test="pw-inspector"]')).toBeNull()
  })

  it('closes from its header control, and another node click swaps the content', async () => {
    await mountGenerated()
    await focusNode('step-0')
    expect(q('[data-test="pw-inspector"]').text()).toContain('draft')

    await click('[data-test="pw-inspector-close"]')
    expect(q('[data-test="pw-inspector"]').exists()).toBe(false)

    await focusNode('step-1')
    expect(q('[data-test="pw-inspector"]').text()).toContain('polish')
    expect(hooksAfterCanvas()).toEqual([])
  })

  it('names the wiring on both sides: which step feeds each input, which consume the output', async () => {
    await mountGenerated()
    await focusNode('step-1')
    const text = q('[data-test="pw-inspector"]').text()
    expect(text).toContain('Consumes')
    expect(text).toContain('Produces')
    expect(text).toContain('Draft') // the input type polish consumes
    expect(text).toContain('draft') // the step that produces it
    expect(text).toContain('pipeline (goal)') // who consumes Result
  })

  it('keeps the edit affordances bound to the focused step record', async () => {
    await mountGenerated()
    await focusNode('step-0')
    await typeInto('[data-test="pw-step-name"]', 'renamed')
    await typeInto('[data-test="pw-step-prompt"]', 'a prompt')

    // The write path is the node data itself, so a run started from anywhere carries the edits.
    simulate.mockResolvedValue({ success: true, output: '', error: null, errorCode: null, steps: [] })
    await click('[data-test="pw-inspector-simulate"]')
    expect(simulate).toHaveBeenCalled()
    const sent = simulate.mock.calls[0][0].spec
    expect(sent.steps.map((s: { name: string }) => s.name)).toContain('renamed')
    expect(sent.steps[0].prompt).toBe('a prompt')
  })

  it('edits tool groups as chips through the same model', async () => {
    await mountGenerated()
    await focusNode('step-1') // polish ships with the `file` group
    expect(q('[data-test="pw-inspector"]').text()).toContain('Tool groups')
    expect(q('[data-test="pw-inspector"]').text()).toContain('file')

    await typeInto('[data-test="pw-step-toolgroup"]', 'math')
    await click('[data-test="pw-step-toolgroup-add"]')
    expect(q('[data-test="pw-inspector"]').text()).toContain('math')

    simulate.mockResolvedValue({ success: true, output: '', error: null, errorCode: null, steps: [] })
    await click('[data-test="pw-inspector-simulate"]')
    expect(simulate.mock.calls[0][0].spec.steps[1].toolGroups).toEqual(['file', 'math'])
  })

  it('adds an input type chip and removes it again', async () => {
    await mountGenerated()
    await focusNode('step-0')
    await typeInto('[data-test="pw-step-input"]', 'MarketData')
    await click('[data-test="pw-step-input-add"]')
    expect(q('[data-test="pw-inspector"]').text()).toContain('MarketData')

    // Removing goes through the chip's own remove control, not a hand-rolled button beside it.
    const chip = q('[data-test="pw-inspector"]')
      .findAll('.chipset__c')
      .find((c) => c.text().includes('MarketData'))
    expect(chip).toBeDefined()
    const removeBtn = chip!.find('button[aria-label="Remove the MarketData input"]')
    expect(removeBtn.exists()).toBe(true)
    await removeBtn.trigger('click')
    await flushPromises()
    expect(q('[data-test="pw-inspector"]').text()).not.toContain('MarketData')
  })

  it('shows the hint only while nothing is selected, and pane-click clears the selection', async () => {
    await mountGenerated()
    expect(q('[data-test="pw-no-selection"]').exists()).toBe(true)

    await focusNode('step-0')
    expect(q('[data-test="pw-no-selection"]').exists()).toBe(false)

    await click('.vue-flow__pane')
    expect(q('[data-test="pw-inspector"]').exists()).toBe(false)
    expect(q('[data-test="pw-no-selection"]').exists()).toBe(true)
  })

  it('runs the whole spec from the Run section using the pane simulate path', async () => {
    await mountGenerated()
    simulate.mockResolvedValue({
      success: true,
      output: 'done',
      error: null,
      errorCode: null,
      steps: [{ name: 'draft', status: 'completed', durationMs: 12, outputExcerpt: 'x' }],
    })
    await focusNode('step-0')
    await click('[data-test="pw-inspector-simulate"]')
    expect(simulate).toHaveBeenCalledTimes(1)
    expect(simulate.mock.calls[0][0].spec.goal.name).toBe('pipeline')
    // The focused step reports its own result back in the inspector.
    expect(q('[data-test="pw-inspector"]').text()).toContain('completed')
  })

  it('opens the inspector for the goal as well, without the step-only editor sections', async () => {
    await mountGenerated()
    expect(q('[data-test="pw-inspector"]').exists()).toBe(false)

    await focusNode('goal')
    const insp = q('[data-test="pw-inspector"]')
    expect(insp.exists()).toBe(true)
    expect(insp.find('.pw-inspector__kind').text()).toBe('Goal')
    expect(insp.find('.pw-inspector__title').text()).toBe('pipeline')
    // The prompt editor and the Run section belong to a step; a goal carries neither.
    expect(insp.find('[data-test="pw-step-prompt"]').exists()).toBe(false)
    expect(insp.find('[data-test="pw-inspector-simulate"]').exists()).toBe(false)
    expect(hooksAfterCanvas()).toEqual([])

    await click('.vue-flow__pane')
    expect(q('[data-test="pw-inspector"]').exists()).toBe(false)
    expect(q('[data-test="pw-no-selection"]').exists()).toBe(true)
  })
})
