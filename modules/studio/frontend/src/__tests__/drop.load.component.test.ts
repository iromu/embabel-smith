import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { QLayout, QPageContainer, Quasar } from 'quasar'
import { defineComponent, h, nextTick } from 'vue'
import type { Component } from 'vue'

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
    importAgentSpec: vi.fn(),
    listDiscoveries: vi.fn(),
    listSkills: vi.fn(),
    listStoredAgentSpecs: vi.fn(),
    loadStoredAgentSpec: vi.fn(),
    saveAgentSpec: vi.fn(),
    simulate: vi.fn(),
    uploadDocs: vi.fn(),
  }
})

const listSources = api.listSources as Mock
const listModels = api.listModels as Mock
const listSkills = api.listSkills as Mock
const listStoredAgentSpecs = api.listStoredAgentSpecs as Mock
const listDiscoveries = api.listDiscoveries as Mock
const discover = api.discover as Mock
const extract = api.extract as Mock
const uploadDocs = api.uploadDocs as Mock

beforeEach(() => {
  vi.clearAllMocks()
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listSkills.mockResolvedValue([])
  listStoredAgentSpecs.mockResolvedValue([])
  listDiscoveries.mockResolvedValue([])
  discover.mockResolvedValue({ docs: {}, sourceType: 'path', location: '' })
  extract.mockResolvedValue({ process: '', error: null })
  uploadDocs.mockResolvedValue({ ok: true, path: '/srv/docs-upload-1', docs: [], rejected: [], error: null })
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

// jsdom has neither DataTransfer nor File.text, so the drop payload is assembled by hand.
async function dropFiles(wrapper: ReturnType<typeof mount>, selector: string, files: File[]): Promise<void> {
  const target = wrapper.find(selector).element as HTMLElement
  const event = new Event('drop', { bubbles: true, cancelable: true })
  Object.defineProperty(event, 'dataTransfer', {
    value: {
      files,
      items: files.map((f) => ({ kind: 'file', getAsFile: () => f })),
      getData: () => '',
    },
  })
  Object.defineProperty(event, 'clientX', { value: 320 })
  Object.defineProperty(event, 'clientY', { value: 240 })
  target.dispatchEvent(event)
  // The handler reads the file asynchronously (File.text), so drain that promise before asserting.
  await flushPromises()
  await nextTick()
}

/** A dropped file whose contents are known, since jsdom gives a File no readable body of its own. */
function fileNamed(name: string, body = ''): File {
  const f = new File([body], name)
  Object.defineProperty(f, 'text', { value: () => Promise.resolve(body) })
  return f
}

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
    {
      stepType: 'action',
      name: 'review',
      description: '',
      inputTypeNames: ['Draft'],
      outputTypeName: 'Result',
      prompt: '',
    },
  ],
  types: [],
}

describe('dropping a blueprint document onto the process canvas', () => {
  it('uploads the dropped document and reads the docs dir the upload returned', async () => {
    const wrapper = mountPane(ProcessWorkspace)
    await flushPromises()

    await dropFiles(wrapper, '.pw-canvas', [fileNamed('specification.md')])

    // A dropped file arrives with its bytes, not a server path, so it is uploaded: the path the
    // upload returned is what the load reads, and the quiet affordance confirms the drop moved.
    expect(uploadDocs).toHaveBeenCalledTimes(1)
    const form = uploadDocs.mock.calls[0][0] as FormData
    expect([...(form.getAll('files') as File[])].map((f) => f.name)).toEqual(['specification.md'])
    expect(discover).toHaveBeenCalledWith({ path: '/srv/docs-upload-1' })
    expect(wrapper.find('[data-test="pw-drop-note"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="pw-drop-note"]').text()).toContain('specification.md')
    // The source switched to the upload: the path field is not the one reading the document.
    expect(wrapper.find('[data-test="pw-upload-zone"]').exists()).toBe(true)
  })

  it('routes a dropped entry that is not a blueprint document to the spec-import path', async () => {
    const wrapper = mountPane(ProcessWorkspace)
    await flushPromises()

    const pathField = wrapper.find('[data-test="pw-path"]')
    const before = (pathField.element as HTMLInputElement).value
    await dropFiles(wrapper, '.pw-canvas', [fileNamed('my-spec')])

    expect((wrapper.find('[data-test="pw-import-path"]').element as HTMLInputElement).value).toBe(
      'my-spec',
    )
    // The blueprint field is untouched — anything that is not a document is not a blueprint.
    expect((wrapper.find('[data-test="pw-path"]').element as HTMLInputElement).value).toBe(before)
  })

  it('takes a directory from the uri list when the drop carries no named file', async () => {
    const wrapper = mountPane(ProcessWorkspace)
    await flushPromises()
    const before = (wrapper.find('[data-test="pw-path"]').element as HTMLInputElement).value

    // A folder drop arrives as a uri-list line rather than a File — jsdom cannot fake a directory
    // entry in `files`, so this is the branch that covers it.
    const target = wrapper.find('.pw-canvas').element as HTMLElement
    const event = new Event('drop', { bubbles: true, cancelable: true })
    Object.defineProperty(event, 'dataTransfer', {
      value: {
        files: [],
        getData: (kind: string) =>
          kind === 'text/uri-list' ? 'file:///home/dev/specs/my-spec' : '',
      },
    })
    target.dispatchEvent(event)
    await flushPromises()

    expect((wrapper.find('[data-test="pw-import-path"]').element as HTMLInputElement).value).toBe(
      '/home/dev/specs/my-spec',
    )
    expect((wrapper.find('[data-test="pw-path"]').element as HTMLInputElement).value).toBe(before)
  })

  it('ignores a drop with nothing readable in it', async () => {
    const wrapper = mountPane(ProcessWorkspace)
    await flushPromises()
    const before = (wrapper.find('[data-test="pw-path"]').element as HTMLInputElement).value

    const target = wrapper.find('.pw-canvas').element as HTMLElement
    const event = new Event('drop', { bubbles: true, cancelable: true })
    Object.defineProperty(event, 'dataTransfer', { value: { files: [], getData: () => '' } })
    target.dispatchEvent(event)
    await flushPromises()

    expect((wrapper.find('[data-test="pw-path"]').element as HTMLInputElement).value).toBe(before)
    expect(wrapper.find('[data-test="pw-drop-note"]').exists()).toBe(false)
  })
})

describe('dropping a spec onto the compose canvas', () => {
  async function mountCompose() {
    const wrapper = mountPane(ComposePane)
    await flushPromises()
    return wrapper
  }

  it('loads the dropped spec JSON through the model reader, so the canvas gains its nodes', async () => {
    const wrapper = await mountCompose()
    const before = wrapper.findAll('.vue-flow__node').length

    await dropFiles(wrapper, '.compose-canvas', [fileNamed('pipeline.json', JSON.stringify(SPEC))])

    const after = wrapper.findAll('.vue-flow__node').length
    expect(after).toBeGreaterThan(before)
    // Two steps and their goal, named as the spec names them. Read off the node cards' own text
    // rather than an inner class, so this asserts what loaded rather than how a card is marked up.
    const cards = wrapper.findAll('.compose-node')
    expect(cards.length).toBe(after)
    const text = cards.map((c) => c.text()).join(' ')
    expect(text).toContain('draft')
    expect(text).toContain('review')
    expect(wrapper.find('[data-test="compose-drop-error"]').exists()).toBe(false)
  })

  it('keeps the canvas as it was on garbage JSON and reports it on the surface rather than throwing', async () => {
    const wrapper = await mountCompose()
    await wrapper.find('[data-test="compose-add-step"]').trigger('click')
    await flushPromises()
    const before = wrapper.findAll('.vue-flow__node').length
    expect(before).toBe(1)

    const unhandled = vi.fn()
    process.on('uncaughtException', unhandled)
    await dropFiles(wrapper, '.compose-canvas', [fileNamed('junk.json', '{not json at all')])
    process.off('uncaughtException', unhandled)

    expect(wrapper.findAll('.vue-flow__node').length).toBe(before)
    expect(unhandled).not.toHaveBeenCalled()
    expect(wrapper.find('[data-test="compose-drop-error"]').exists()).toBe(true)
    expect(wrapper.find('[data-test="compose-drop-error"]').text()).toContain('junk.json')
  })

  it('refuses JSON that parses but is not a spec, leaving the graph alone', async () => {
    const wrapper = await mountCompose()
    await wrapper.find('[data-test="compose-add-step"]').trigger('click')
    await flushPromises()
    const before = wrapper.findAll('.vue-flow__node').length

    await dropFiles(wrapper, '.compose-canvas', [fileNamed('other.json', '{"hello": "world"}')])

    expect(wrapper.findAll('.vue-flow__node').length).toBe(before)
    expect(wrapper.find('[data-test="compose-drop-error"]').text()).toContain('not a spec')
  })
})
