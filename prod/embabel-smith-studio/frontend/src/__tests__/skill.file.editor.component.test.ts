// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { Quasar } from 'quasar'

import * as api from '../api/client'
import SkillFileEditor from '../components/SkillFileEditor.vue'

vi.mock('../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/client')>()
  return { ...actual, getSkillFiles: vi.fn(), saveSkillFile: vi.fn() }
})

const getSkillFiles = vi.mocked(api.getSkillFiles)
const saveSkillFile = vi.mocked(api.saveSkillFile)

// A CodeEditor stand-in: it exposes the content and language it was handed and lets the test type
// into it, so CodeMirror's own lifecycle stays out of a logic test.
const CodeEditorStub = {
  name: 'CodeEditor',
  props: { content: { type: String, default: '' }, lang: { type: String, default: 'text' } },
  emits: ['update:content'],
  template: `<div :data-lang="lang" :data-content="content">
    <textarea data-test="code-editor-stub" :value="content" @input="$emit('update:content', $event.target.value)" />
  </div>`,
}

const REPO_MAP = 'skills/repo-map/'

function mountEditor(overrides: Partial<{ modelValue: boolean; pack: string; skill: string }> = {}) {
  return mount(SkillFileEditor, {
    attachTo: document.body,
    props: { modelValue: true, pack: 'coding-agent', skill: 'repo-map', ...overrides },
    global: { plugins: [Quasar], stubs: { CodeEditor: CodeEditorStub } },
  })
}

/** The file-list rows, in render order, by their displayed name. */
function fileListNames(): string[] {
  const list = document.body.querySelector('[data-test="skill-file-list"]')
  return list ? [...list.querySelectorAll('.skill-editor__file-name')].map((n) => n.textContent ?? '') : []
}

function editorStub(): HTMLElement | null {
  return document.body.querySelector('[data-test="code-editor-stub"]')?.parentElement ?? null
}

function saveButton(): HTMLButtonElement | undefined {
  return [...document.body.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Save') as
    | HTMLButtonElement
    | undefined
}

beforeEach(() => {
  vi.clearAllMocks()
})

afterEach(() => {
  document.body.innerHTML = ''
})

describe('SkillFileEditor', () => {
  it('loads the pack files, keeps only the selected skill, and lists SKILL.md first', async () => {
    getSkillFiles.mockResolvedValue({
      ok: true,
      files: [
        { path: `${REPO_MAP}NOTES.md`, content: '# Notes' },
        { path: `${REPO_MAP}SKILL.md`, content: '# Repo map' },
        { path: `${REPO_MAP}scripts/lookup.js`, content: 'export default 1' },
        { path: 'skills/patch-notes/SKILL.md', content: '# A different skill' },
      ],
      error: null,
    })
    mountEditor()
    await flushPromises()

    expect(getSkillFiles).toHaveBeenCalledWith('coding-agent')
    const names = fileListNames()
    expect(names[0]).toBe('SKILL.md')
    expect(names).toContain('NOTES.md')
    expect(names).toContain('scripts/lookup.js')
    // Another skill's files are not this skill's to edit.
    expect(names).not.toContain('# A different skill')
    expect(document.body.textContent).not.toContain('A different skill')
  })

  it('opens on SKILL.md with the markdown editor, and switches language per file', async () => {
    getSkillFiles.mockResolvedValue({
      ok: true,
      files: [
        { path: `${REPO_MAP}SKILL.md`, content: '# Repo map' },
        { path: `${REPO_MAP}scripts/lookup.js`, content: 'export default 1' },
      ],
      error: null,
    })
    mountEditor()
    await flushPromises()

    expect(editorStub()?.getAttribute('data-lang')).toBe('markdown')
    expect(editorStub()?.getAttribute('data-content')).toBe('# Repo map')

    const jsRow = [...document.body.querySelectorAll('.skill-editor__file')].find((b) =>
      b.textContent?.includes('lookup.js'),
    ) as HTMLElement
    jsRow.click()
    await flushPromises()

    expect(editorStub()?.getAttribute('data-lang')).toBe('javascript')
    expect(editorStub()?.getAttribute('data-content')).toBe('export default 1')
  })

  it('marks the file unsaved on edit and writes it back on save', async () => {
    getSkillFiles.mockResolvedValue({
      ok: true,
      files: [{ path: `${REPO_MAP}SKILL.md`, content: '# Repo map' }],
      error: null,
    })
    saveSkillFile.mockResolvedValue({ ok: true, error: null })
    mountEditor()
    await flushPromises()

    expect(saveButton()?.disabled).toBe(true)

    const textarea = document.body.querySelector('textarea[data-test="code-editor-stub"]') as HTMLTextAreaElement
    textarea.value = '# Repo map, edited'
    textarea.dispatchEvent(new Event('input', { bubbles: true }))
    await flushPromises()

    expect(document.body.textContent).toContain('unsaved')
    expect(saveButton()?.disabled).toBe(false)

    saveButton()!.click()
    await flushPromises()

    expect(saveSkillFile).toHaveBeenCalledWith('coding-agent', `${REPO_MAP}SKILL.md`, '# Repo map, edited')
  })

  it('shows an honest empty state when the pack carries no captured files', async () => {
    getSkillFiles.mockResolvedValue({ ok: true, files: [], error: null })
    mountEditor()
    await flushPromises()

    expect(document.body.textContent).toContain('No files stored')
    expect(editorStub()).toBeNull()
  })

  it('surfaces the backend error when the pack files cannot be read', async () => {
    getSkillFiles.mockResolvedValue({ ok: false, files: [], error: "No saved pack named 'coding-agent'." })
    mountEditor()
    await flushPromises()

    expect(document.body.textContent).toContain("No saved pack named 'coding-agent'.")
  })
})
