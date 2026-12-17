// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Mock } from 'vitest'
import { QLayout, QPageContainer, Quasar } from 'quasar'
import { defineComponent, h } from 'vue'
import type { Component } from 'vue'

import AuthorPane from '../panes/AuthorPane.vue'
import * as api from '../api/client'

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
    listSources: vi.fn(),
    listModels: vi.fn(),
    build: vi.fn(),
    uploadDocs: vi.fn(),
  }
})

const listSources = api.listSources as Mock
const listModels = api.listModels as Mock
const build = api.build as Mock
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
    packName: 'intake-skill',
    score: null,
    issues: [],
    scan: null,
    lifecycle: null,
    published: null,
    lift: 0.2,
    withPassRate: 0.8,
    withoutPassRate: 0.6,
    errorCode: null,
    error: null,
  }
}

/** A button's disabled state, read off the native attribute a disabled QBtn renders. */
const isDisabled = (wrapper: ReturnType<typeof mount>, hook: string): boolean =>
  wrapper.get(`[data-test="${hook}"]`).attributes('disabled') !== undefined

beforeEach(() => {
  vi.clearAllMocks()
  listSources.mockResolvedValue([{ uri: 'folder:/s', kind: 'folder' }])
  listModels.mockResolvedValue({ models: ['gpt-4.1'], defaultModel: 'gpt-4.1' })
  uploadDocs.mockResolvedValue({ ok: true, path: UPLOADED, docs: [], rejected: [], error: null })
})

describe('the Author pane build surface', () => {
  it('refuses both inputs at once, as the CLI demands', async () => {
    const wrapper = mountPane(AuthorPane)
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
    const wrapper = mountPane(AuthorPane)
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
    build.mockResolvedValue(skillReport())
    const wrapper = mountPane(AuthorPane)
    await flushPromises()

    await wrapper.find('[data-test="build-description"]').setValue('a skill that greets')
    await selectOption(wrapper, 'Target', 'skill')
    await wrapper.find('[data-test="build-btn"]').trigger('click')
    await flushPromises()

    expect(build).toHaveBeenCalledWith(
      expect.objectContaining({
        description: 'a skill that greets',
        target: 'skill',
        outputSource: 'folder:/s',
      }),
    )
    // A skill build carries the lift, not an eval score.
    const lift = wrapper.find('[data-test="build-lift"]')
    expect(lift.text()).toContain('+0.200')
    expect(lift.text()).toContain('with-skill 0.800')
    expect(lift.text()).toContain('no-skill 0.600')
    expect(wrapper.find('[data-test="build-result"]').text()).toContain('intake-skill')
  })

  it('names what the upload set aside instead of failing silently', async () => {
    uploadDocs.mockResolvedValue({
      ok: true,
      path: UPLOADED,
      docs: [{ name: 'overview.md', chars: 21 }],
      rejected: [{ name: 'steps.py', reason: 'not a document' }],
      error: null,
    })
    const wrapper = mountPane(AuthorPane)
    await flushPromises()

    await pickFiles(wrapper, 'build-files-input', [picked('docs/overview.md'), picked('docs/steps.py')])

    expect(wrapper.find('[data-test="build-upload-rejected"]').text()).toContain('steps.py')
  })
})
