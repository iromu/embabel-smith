// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { QLayout, QPageContainer, Quasar } from 'quasar'
import { defineComponent, h } from 'vue'
import type { Component } from 'vue'

import ProcessWorkspace from '../panes/ProcessWorkspace.vue'
import * as api from '../api/client'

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
    listStoredAgentSpecs: vi.fn(),
    listDiscoveries: vi.fn(),
    listSkills: vi.fn(),
    discover: vi.fn(),
    generate: vi.fn(),
    uploadDocs: vi.fn(),
  }
})

const listSources = api.listSources as Mock
const listModels = api.listModels as Mock
const listStoredAgentSpecs = api.listStoredAgentSpecs as Mock
const listDiscoveries = api.listDiscoveries as Mock
const listSkills = api.listSkills as Mock
const discover = api.discover as Mock
const generate = api.generate as Mock
const uploadDocs = api.uploadDocs as Mock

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

/** A file as the browser's picker hands it over: bytes and the path relative to the picked folder. */
function picked(path: string): File {
  const file = new File(['x'], path.split('/').pop() as string, { type: 'text/markdown' })
  Object.defineProperty(file, 'webkitRelativePath', { value: path, configurable: true })
  return file
}

/** Hands the hidden picker input the picked files and lets the change handler run. */
async function pickFiles(wrapper: ReturnType<typeof mountPane>, hook: string, files: File[]): Promise<void> {
  const input = wrapper.get(`[data-test="${hook}"]`)
  Object.defineProperty(input.element, 'files', { value: files, configurable: true })
  await input.trigger('change')
  await flushPromises()
}

async function selectSourceKind(wrapper: ReturnType<typeof mountPane>, value: string): Promise<void> {
  const select = wrapper.findAllComponents({ name: 'QSelect' }).find((s) => s.props('label') === 'Source')
  if (!select) throw new Error('no q-select with label="Source"')
  select.vm.$emit('update:modelValue', value)
  await flushPromises()
}

const UPLOADED = '/srv/embabel-smith-docs-1'

/** A button's disabled state, read off the native attribute a disabled QBtn renders. */
const isDisabled = (wrapper: ReturnType<typeof mount>, hook: string): boolean =>
  wrapper.get(`[data-test="${hook}"]`).attributes('disabled') !== undefined

beforeEach(() => {
  vi.clearAllMocks()
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  listStoredAgentSpecs.mockResolvedValue([])
  listDiscoveries.mockResolvedValue([])
  listSkills.mockResolvedValue([])
  discover.mockResolvedValue({
    sourceType: 'upload',
    location: UPLOADED,
    docs: { 'overview.md': 'The intake process.' },
    error: null,
  })
  generate.mockResolvedValue({ error: null, errorCode: null, spec: null })
  uploadDocs.mockResolvedValue({ ok: true, path: UPLOADED, docs: [], rejected: [], error: null })
})

describe('the upload source of the process workspace', () => {
  it('waits for the files, uploads them, and loads the docs the upload returned', async () => {
    const wrapper = mountPane(ProcessWorkspace)
    await flushPromises()

    await selectSourceKind(wrapper, 'upload')
    expect(wrapper.find('[data-test="pw-upload-zone"]').exists()).toBe(true)
    // Nothing has arrived yet, so the load and extract cannot read a docs dir.
    expect(isDisabled(wrapper, 'pw-load')).toBe(true)
    expect(isDisabled(wrapper, 'pw-extract')).toBe(true)

    await pickFiles(wrapper, 'pw-upload-files-input', [picked('docs/overview.md')])

    // The part keeps its path inside the picked folder: that is what keys it in the upload.
    expect(uploadDocs).toHaveBeenCalledTimes(1)
    const form = uploadDocs.mock.calls[0][0] as FormData
    expect([...(form.getAll('files') as File[])].map((f) => f.name)).toEqual(['docs/overview.md'])
    // The docs are on the server now, so the load reads the path the upload returned — the user
    // never types it.
    expect(discover).toHaveBeenCalledWith({ path: UPLOADED })
    expect(wrapper.find('[data-test="pw-docs"]').text()).toContain('overview.md')
    expect(isDisabled(wrapper, 'pw-load')).toBe(false)
  })

  it('shows what the upload set aside and lets the generation read the uploaded path', async () => {
    uploadDocs.mockResolvedValue({
      ok: true,
      path: UPLOADED,
      docs: [{ name: 'overview.md', chars: 21 }],
      rejected: [{ name: 'steps.py', reason: 'not a document' }],
      error: null,
    })
    const wrapper = mountPane(ProcessWorkspace)
    await flushPromises()

    await selectSourceKind(wrapper, 'upload')
    await pickFiles(wrapper, 'pw-upload-files-input', [picked('docs/overview.md'), picked('docs/steps.py')])

    expect(wrapper.find('[data-test="pw-upload-rejected"]').text()).toContain('steps.py')

    await wrapper.find('[data-test="pw-generate"]').trigger('click')
    await flushPromises()
    expect(generate).toHaveBeenCalledWith(expect.objectContaining({ path: UPLOADED }))
  })

  it('leaves the source unreadable when the upload brought no documents', async () => {
    uploadDocs.mockResolvedValue({
      ok: false,
      path: null,
      docs: [],
      rejected: [],
      error: 'No document files in the upload.',
    })
    const wrapper = mountPane(ProcessWorkspace)
    await flushPromises()

    await selectSourceKind(wrapper, 'upload')
    await pickFiles(wrapper, 'pw-upload-files-input', [picked('docs/overview.md')])

    expect(wrapper.find('[data-test="pw-load-error"]').text()).toContain('No document files in the upload.')
    expect(discover).not.toHaveBeenCalled()
    expect(isDisabled(wrapper, 'pw-load')).toBe(true)
  })
})
