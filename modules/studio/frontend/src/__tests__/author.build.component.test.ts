// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { QLayout, QPageContainer, Quasar } from 'quasar'
import { createMemoryHistory, createRouter } from 'vue-router'
import { defineComponent, h } from 'vue'
import type { Component } from 'vue'

import AuthorPane from '../panes/AuthorPane.vue'
import * as api from '../api/client'
import type { BuildStreamHandlers } from '../api/client'
import { openStoredMultiAgentSpec, openStoredAgentSpec } from '../composables/useSpecFiles'
import type { ComposeMultiAgentSpec, ComposeAgentSpec } from '../compose/model'
import { state } from '../composables/useWorkspace'

// jsdom has no ResizeObserver; Quasar's QResizeObserver needs it to render.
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
    listModels: vi.fn(),
    buildStream: vi.fn(),
    uploadDocs: vi.fn(),
    saveAgentSpec: vi.fn(),
    saveMultiAgentSpec: vi.fn(),
  }
})

// The open-the-canvas door is mocked whole: the pane's claim is the save-then-open sequence and
// the navigation, not the store's own load path.
vi.mock('../composables/useSpecFiles', () => ({
  openStoredAgentSpec: vi.fn(),
  openStoredMultiAgentSpec: vi.fn(),
}))

const listModels = api.listModels as Mock
const buildStream = api.buildStream as Mock
const uploadDocs = api.uploadDocs as Mock
const saveAgentSpec = api.saveAgentSpec as Mock
const saveMultiAgentSpec = api.saveMultiAgentSpec as Mock

const openSpec = openStoredAgentSpec as Mock
const openMultiAgentSpec = openStoredMultiAgentSpec as Mock

async function mountPane(component: Component) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'process', component: { render: () => null }, meta: { canvas: true } },
      { path: '/author', name: 'author', component: { render: () => null } },
    ],
  })
  const wrapper = mount(
    defineComponent({
      setup() {
        return () => h(QLayout, () => h(QPageContainer, () => h(component)))
      },
    }),
    { global: { plugins: [Quasar, router] } },
  )
  await router.push('/author')
  await flushPromises()
  return { wrapper, router }
}

/** A file as the browser's picker hands it over: bytes and the path relative to the picked folder. */
function picked(path: string): File {
  const file = new File(['x'], path.split('/').pop() as string, { type: 'text/markdown' })
  Object.defineProperty(file, 'webkitRelativePath', { value: path, configurable: true })
  return file
}

async function pickFiles(wrapper: ReturnType<typeof mount>, hook: string, files: File[]): Promise<void> {
  const input = wrapper.get(`[data-test="${hook}"]`)
  Object.defineProperty(input.element, 'files', { value: files, configurable: true })
  await input.trigger('change')
  await flushPromises()
}

async function selectOption(wrapper: ReturnType<typeof mount>, label: string, value: string) {
  const select = wrapper.findAllComponents({ name: 'QSelect' }).find((s) => s.props('label') === label)
  if (!select) throw new Error(`no q-select with label="${label}"`)
  select.vm.$emit('update:modelValue', value)
  await flushPromises()
}

const UPLOADED = '/srv/embabel-smith-docs-1'

function skillReport(): Record<string, unknown> {
  return {
    status: 'BUILT',
    stage: 'publish',
    specName: 'intake-skill',
    score: null,
    issues: [],
    scan: null,
    lifecycle: null,
    published: null,
    lift: 0.2,
    withPassRate: 0.8,
    withoutPassRate: 0.6,
    spec: null,
    multiAgentSpec: null,
    recommended: null,
    skill: null,
    errorCode: null,
    error: null,
  }
}

/** A skill build that carried a spec: the SKILL.md and one script beside it. */
function skillReportWithFiles(): Record<string, unknown> {
  return {
    ...skillReport(),
    skill: {
      name: 'intake-skill',
      description: 'Receives an intake and checks it.',
      skillMd: '---\nname: intake-skill\n---\n\n## Workflow\n1. run scripts/check.js and quote what it printed\n',
      scripts: [{ path: 'scripts/check.js', content: "const n = JSON.parse(stdin);\nprint(n.total);\n" }],
    },
  }
}

const BUILT_SPEC: ComposeAgentSpec = {
  manifest: { name: 'summarizer', version: '1.0.0' },
  goal: {
    stepType: 'goal',
    name: 'summarize',
    description: 'Summarize the input',
    outputTypeName: 'String',
    export: true,
  },
  steps: [
    {
      stepType: 'action',
      name: 'read',
      description: 'Read the input',
      inputTypeNames: ['UserInput'],
      outputTypeName: 'Text',
      prompt: 'Read it.',
    },
    {
      stepType: 'action',
      name: 'condense',
      description: 'Condense the text',
      inputTypeNames: ['Text'],
      outputTypeName: 'String',
      prompt: 'Condense it.',
    },
  ],
  types: [],
}

const BUILT_MULTI_AGENT_SPEC: ComposeMultiAgentSpec = {
  manifest: { process: 'intake-process', version: '1.0.0', agents: ['intake', 'review'] },
  agents: [
    {
      manifest: { name: 'intake', version: '1.0.0' },
      goal: { stepType: 'goal', name: 'collect', description: 'Collect the input', outputTypeName: 'Raw', export: false },
      steps: [
        {
          stepType: 'action',
          name: 'gather',
          description: 'Gather the raw input',
          inputTypeNames: ['UserInput'],
          outputTypeName: 'Raw',
          prompt: 'Gather.',
        },
      ],
      types: [],
    },
    {
      manifest: { name: 'review', version: '1.0.0' },
      goal: { stepType: 'goal', name: 'review', description: 'Review what was gathered', outputTypeName: 'String', export: true },
      steps: [
        {
          stepType: 'action',
          name: 'check',
          description: 'Check the raw input',
          inputTypeNames: ['Raw'],
          outputTypeName: 'String',
          prompt: 'Check.',
        },
      ],
      types: [],
    },
  ],
}

function specReport(): Record<string, unknown> {
  return { ...skillReport(), specName: 'summarizer', score: 1.0, lift: null, withPassRate: null, withoutPassRate: null, spec: BUILT_SPEC, recommended: 'spec' }
}

function multiAgentSpecReport(): Record<string, unknown> {
  return { ...skillReport(), specName: 'intake-process', score: 1.0, lift: null, withPassRate: null, withoutPassRate: null, spec: null, multiAgentSpec: BUILT_MULTI_AGENT_SPEC, recommended: 'multi-agent-spec' }
}

/** The dual build's report: both candidates produced, the multi-agent-spec the one recommended. */
function dualReport(): Record<string, unknown> {
  return { ...skillReport(), specName: 'intake-process', score: 1.0, lift: null, withPassRate: null, withoutPassRate: null, spec: BUILT_SPEC, multiAgentSpec: BUILT_MULTI_AGENT_SPEC, recommended: 'multi-agent-spec' }
}

/** A button's disabled state, read off the native attribute a disabled QBtn renders. */
const isDisabled = (wrapper: ReturnType<typeof mount>, hook: string): boolean =>
  wrapper.get(`[data-test="${hook}"]`).attributes('disabled') !== undefined

beforeEach(() => {
  vi.clearAllMocks()
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  uploadDocs.mockResolvedValue({ ok: true, path: UPLOADED, docs: [], rejected: [], error: null })
  saveAgentSpec.mockResolvedValue({ ok: true, name: 'summarizer', error: null })
  saveMultiAgentSpec.mockResolvedValue({ ok: true, name: 'intake-process', error: null })
  openSpec.mockResolvedValue({ tone: 'positive', message: 'Opened from the database', caption: 'summarizer' })
  openMultiAgentSpec.mockResolvedValue({ tone: 'positive', message: 'Opened multi-agent-spec from the database', caption: 'intake-process' })
  state.view = 'welcome'
})

describe('the Author pane build surface', () => {
  it('refuses both inputs at once, as the CLI demands', async () => {
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    expect(isDisabled(wrapper, 'build-btn')).toBe(true)
    expect(wrapper.find('[data-test="build-input-hint"]').text()).toContain('Describe the spec')

    await wrapper.find('[data-test="build-description"]').setValue('an intake agent')
    await wrapper.find('[data-test="build-docs-path"]').setValue('/docs/process')
    await flushPromises()

    expect(isDisabled(wrapper, 'build-btn')).toBe(true)
    expect(wrapper.find('[data-test="build-input-hint"]').text()).toContain('not both')
  })

  it('uploads picked docs and lets the returned path become the build input', async () => {
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await pickFiles(wrapper, 'build-files-input', [picked('docs/overview.md')])

    expect(uploadDocs).toHaveBeenCalledTimes(1)
    const form = uploadDocs.mock.calls[0][0] as FormData
    expect([...(form.getAll('files') as File[])].map((f) => f.name)).toEqual(['docs/overview.md'])
    // The path the upload returned is what the build reads; the user never types a server path.
    expect((wrapper.find('[data-test="build-docs-path"]').element as HTMLInputElement).value).toBe(UPLOADED)
    expect(isDisabled(wrapper, 'build-btn')).toBe(false)
  })

  it('builds a skill with the chosen target and renders its lift', async () => {
    buildStream.mockImplementation(async (_req: unknown, handlers: BuildStreamHandlers) => {
      handlers.onDelta?.('{"goal": "intake"}')
      return skillReport()
    })
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('a skill that greets')
    await selectOption(wrapper, 'Target', 'skill')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    expect(buildStream).toHaveBeenCalledWith(
      expect.objectContaining({
        description: 'a skill that greets',
        target: 'skill',
      }),
      expect.any(Object),
      expect.any(Object),
    )
    // The model's output lands in the stream console as it arrives.
    expect(wrapper.find('[data-test="build-stream"]').text()).toBe('{"goal": "intake"}')
    // A skill build carries the lift, not an eval score.
    const lift = wrapper.find('[data-test="build-lift"]')
    expect(lift.text()).toContain('+0.200')
    expect(lift.text()).toContain('with-skill 0.800')
    expect(lift.text()).toContain('no-skill 0.600')
    expect(wrapper.find('[data-test="build-result"]').text()).toContain('intake-skill')
    // A skill build stands behind no canvas unit, so no nodes block and no canvas door.
    expect(wrapper.find('[data-test="build-nodes"]').exists()).toBe(false)
  })

  it('shows the built skill — the SKILL.md and every script beside it', async () => {
    buildStream.mockImplementation(async () => skillReportWithFiles())
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('an intake that checks')
    await selectOption(wrapper, 'Target', 'skill')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    // The spec's files are listed with the count, SKILL.md leading and open by default.
    const spec = wrapper.get('[data-test="build-skill-spec"]')
    expect(spec.get('[data-test="build-skill-spec-count"]').text()).toBe('1 script')
    const files = spec.get('[data-test="build-skill-spec-files"]')
    expect(files.text()).toContain('SKILL.md')
    expect(files.text()).toContain('scripts/check.js')
    expect(spec.get('[data-test="build-skill-spec-file"]').text()).toContain('## Workflow')
    // Picking the script opens its source in place.
    await wrapper.get('[data-test="skill-spec-file:scripts/check.js"]').trigger('click')
    await flushPromises()
    expect(spec.get('[data-test="build-skill-spec-file"]').text()).toContain('JSON.parse(stdin)')
  })

  it('the target picker emits the kind the backend reads, not the option object', async () => {
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    // A q-select over { label, value } options emits the whole option object unless emit-value
    // is set, and BuildRequest.target is a String — an object in the body is a deserialization
    // 400 before the build starts.
    const select = wrapper
      .findAllComponents({ name: 'QSelect' })
      .find((s) => s.props('label') === 'Target')
    expect(select?.props('emitValue')).toBe(true)
  })

  it('types the model output into the stream console while the build runs', async () => {
    let settle: ((res: unknown) => void) | undefined
    buildStream.mockImplementation((_req: unknown, handlers: BuildStreamHandlers) => {
      handlers.onDelta?.('The model starts writing…')
      return new Promise((resolve) => {
        settle = resolve
      })
    })
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('an intake agent')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="build-stream"]').text()).toBe('The model starts writing…')
    expect(wrapper.find('[data-test="build-result"]').exists()).toBe(false)

    settle?.(skillReport())
    await flushPromises()
    expect(wrapper.find('[data-test="build-result"]').text()).toContain('intake-skill')
  })

  it('shows the build progress — the stage timeline and the detail lines — as it runs', async () => {
    let settle: ((res: unknown) => void) | undefined
    buildStream.mockImplementation((_req: unknown, handlers: BuildStreamHandlers) => {
      handlers.onStage?.('prepare', 'started', 0)
      handlers.onStage?.('prepare', 'done', 150)
      handlers.onStage?.('compile', 'started', 0)
      handlers.onEvent?.('draft', "draft 'summarizer': goal 'explain' → String")
      handlers.onEvent?.('eval', 'round 1: score 0.400 — failing: explain')
      handlers.onStage?.('compile', 'done', 4200)
      return new Promise((resolve) => {
        settle = resolve
      })
    })
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('a summarizer')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    // The progress bar: the pipeline's shape, how far along, and the stage now running.
    const progress = wrapper.get('[data-test="build-progress"]')
    expect(progress.text()).toContain('compile')
    expect(progress.text()).toContain('2 of 10 stages')
    expect((wrapper.get('[data-test="build-progress-fill"]').element as HTMLElement).style.width).toBe('20%')
    // The stage timeline: both stages, the wire's hyphen as prose's space, and the runtime.
    const stages = wrapper.get('[data-test="build-stages"]')
    expect(stages.text()).toContain('prepare')
    expect(stages.text()).toContain('compile')
    expect(stages.text()).toContain('4.2s')
    // The detail log: what the stages are doing, one line per detail.
    const events = wrapper.get('[data-test="build-events"]')
    expect(events.text()).toContain("draft 'summarizer'")
    expect(events.text()).toContain('round 1: score 0.400')

    settle?.(skillReport())
    await flushPromises()
    expect(wrapper.find('[data-test="build-result"]').text()).toContain('intake-skill')
  })

  it('previews the model stream as the flow, the canvas graph or the raw JSON', async () => {
    let settle: ((res: unknown) => void) | undefined
    buildStream.mockImplementation((_req: unknown, handlers: BuildStreamHandlers) => {
      // The model writes the spec in pieces; the flow assembles as its parts close.
      handlers.onDelta?.('{"manifest":{"name":"summarizer","version":"1.0.0"},')
      handlers.onDelta?.('"goal":{"stepType":"goal","name":"explain","outputTypeName":"String","export":true},')
      handlers.onDelta?.('"steps":[{"stepType":"action","name":"read","description":"Reads the input.","outputTypeName":"Text"}],')
      handlers.onDelta?.('"types":[]}')
      return new Promise((resolve) => {
        settle = resolve
      })
    })
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('a summarizer')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    // The graph is the view the build opens with: the draft drawn the way the canvas would.
    const graph = wrapper.get('[data-test="build-graph"]')
    expect(graph.text()).toContain('summarizer')
    expect(graph.text()).toContain('read')
    expect(graph.findAll('.vue-flow__node').length).toBe(5)
    // Neither the flow nor the raw JSON shows until asked for.
    expect(wrapper.find('[data-test="build-flow"]').exists()).toBe(false)
    expect(wrapper.find('[data-test="build-stream"]').exists()).toBe(false)

    // The flow is one button away: the chain at a glance.
    await wrapper.get('[data-test="build-stream-view-flow"]').trigger('click')
    await flushPromises()
    const flow = wrapper.get('[data-test="build-flow"]')
    expect(flow.text()).toContain('summarizer')
    expect(flow.text()).toContain('read')
    expect(flow.text()).toContain('explain')
    expect(wrapper.find('[data-test="build-graph"]').exists()).toBe(false)

    // The raw JSON is one button away for when the answer needs reading against what produced it.
    await wrapper.get('[data-test="build-stream-view-raw"]').trigger('click')
    await flushPromises()
    expect(wrapper.get('[data-test="build-stream"]').text()).toContain('"name":"summarizer"')

    settle?.(specReport())
    await flushPromises()
    expect(wrapper.find('[data-test="build-result"]').text()).toContain('summarizer')
  })

  it('waits on the console while the build runs and no output has landed', async () => {
    let settle: ((res: unknown) => void) | undefined
    buildStream.mockImplementation(() => new Promise((resolve) => {
      settle = resolve
    }))
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('an intake agent')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('[data-test="build-stream-waiting"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="build-stream"]').exists()).toBe(false)

    settle?.(skillReport())
    await flushPromises()
    expect(wrapper.find('[data-test="build-stream-waiting"]').exists()).toBe(false)
  })

  it('unmounting mid-build aborts the in-flight stream so nothing outlives the pane', async () => {
    // The mock rejects on abort the way the real streamBuild does: the pane's contract is
    // that navigating away mid-build aborts, and the build's own cleanup then runs.
    let captured: AbortSignal | undefined
    buildStream.mockImplementation((_req: unknown, _handlers: BuildStreamHandlers, signal?: AbortSignal) =>
      new Promise((_resolve, reject) => {
        captured = signal
        signal?.addEventListener('abort', () => reject(signal.reason))
      }))
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('a spec that never answers')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    wrapper.unmount()

    expect(captured?.aborted).toBe(true)
  })

  it('names what the upload set aside instead of failing silently', async () => {
    uploadDocs.mockResolvedValue({
      ok: true,
      path: UPLOADED,
      docs: [{ name: 'overview.md', chars: 21 }],
      rejected: [{ name: 'steps.py', reason: 'not a document' }],
      error: null,
    })
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await pickFiles(wrapper, 'build-files-input', [picked('docs/overview.md'), picked('docs/steps.py')])

    expect(wrapper.find('[data-test="build-upload-rejected"]').text()).toContain('steps.py')
  })

  it('shows the built spec nodes read-only, with the door to the canvas', async () => {
    buildStream.mockImplementation(async () => specReport())
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('a summarizer')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    const nodes = wrapper.get('[data-test="build-nodes"]')
    // The agent, its steps in order, and the goal — the nodes the canvas would draw.
    expect(nodes.text()).toContain('summarizer')
    expect(nodes.text()).toContain('read')
    expect(nodes.text()).toContain('condense')
    expect(nodes.text()).toContain('summarize')
    expect(wrapper.find('[data-test="build-edit-canvas"]').exists()).toBe(true)
    // A single candidate builds no picker: the recommendation is all there is to show.
    expect(wrapper.find('[data-test="build-candidates"]').exists()).toBe(false)
  })

  it('offers both candidates and lets the user pick, starting on the recommendation', async () => {
    buildStream.mockImplementation(async () => dualReport())
    const { wrapper } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('an intake process')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    // Both candidates are offered, the build's recommendation named beside it.
    const candidates = wrapper.get('[data-test="build-candidates"]')
    expect(candidates.text()).toContain('agent · summarizer')
    expect(candidates.text()).toContain('multi-agent · intake-process · recommended')

    // The pane starts on the recommended candidate: the multi-agent-spec's nodes.
    const nodes = wrapper.get('[data-test="build-nodes"]')
    expect(nodes.text()).toContain('intake')
    expect(nodes.text()).toContain('member 1 of 2')

    // Picking the other candidate swaps the nodes and the door onto it.
    const group = wrapper.findAllComponents({ name: 'QOptionGroup' })[0]
    group.vm.$emit('update:modelValue', 'spec')
    await flushPromises()
    const swapped = wrapper.get('[data-test="build-nodes"]')
    expect(swapped.text()).toContain('summarizer')
    expect(swapped.text()).not.toContain('member 1 of 2')

    await wrapper.find('[data-test="build-edit-canvas"]').trigger('click')
    await flushPromises()
    expect(saveAgentSpec).toHaveBeenCalledWith({ spec: BUILT_SPEC })
    expect(openSpec).toHaveBeenCalledWith('summarizer')
  })

  it('saves the built spec and opens it on the canvas', async () => {
    buildStream.mockImplementation(async () => specReport())
    const { wrapper, router } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('a summarizer')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()
    await wrapper.find('[data-test="build-edit-canvas"]').trigger('click')
    await flushPromises()

    expect(saveAgentSpec).toHaveBeenCalledWith({ spec: BUILT_SPEC })
    expect(openSpec).toHaveBeenCalledWith('summarizer')
    expect(router.currentRoute.value.path).toBe('/')
    expect(state.view).toBe('canvas')
  })

  it('opens the built multi-agent-spec through the multi-agent-spec door', async () => {
    buildStream.mockImplementation(async () => multiAgentSpecReport())
    const { wrapper, router } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('an intake process')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    const nodes = wrapper.get('[data-test="build-nodes"]')
    expect(nodes.text()).toContain('intake')
    expect(nodes.text()).toContain('member 1 of 2')
    expect(nodes.text()).toContain('review')
    expect(nodes.text()).toContain('member 2 of 2')

    await wrapper.find('[data-test="build-edit-canvas"]').trigger('click')
    await flushPromises()

    expect(saveMultiAgentSpec).toHaveBeenCalledWith({ spec: BUILT_MULTI_AGENT_SPEC })
    expect(openMultiAgentSpec).toHaveBeenCalledWith('intake-process')
    expect(router.currentRoute.value.path).toBe('/')
  })

  it('stays on the pane when the store refuses the save', async () => {
    buildStream.mockImplementation(async () => specReport())
    saveAgentSpec.mockResolvedValue({ ok: false, name: null, error: 'the goal outputs nothing the runtime returns' })
    const { wrapper, router } = await mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('a summarizer')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()
    await wrapper.find('[data-test="build-edit-canvas"]').trigger('click')
    await flushPromises()

    expect(openSpec).not.toHaveBeenCalled()
    expect(router.currentRoute.value.path).toBe('/author')
    expect(wrapper.find('[data-test="build-canvas-error"]').text()).toContain('the goal outputs nothing')
  })
})
