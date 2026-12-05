// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { describe, expect, it } from 'vitest'

import { buildUploadForm } from '../workspace/upload'

function file(path: string, relative: string | null = path): File {
  const f = new File(['x'], path.split('/').pop() as string, { type: 'text/yaml' })
  Object.defineProperty(f, 'webkitRelativePath', { value: relative ?? '', configurable: true })
  return f
}

const names = (form: FormData): string[] => [...(form.getAll('files') as File[])].map((f) => f.name)

describe('the upload body a picked folder becomes', () => {
  it('names every part by its path inside the folder, and names the folder once', () => {
    const form = buildUploadForm([file('ui-verify-pack/manifest.yml'), file('ui-verify-pack/steps/insight.yml')])

    // The relative path is what groups the files into packs, so it must survive as the filename —
    // a part named `manifest.yml` twice would be one file, not two agents' worth of files.
    expect(names(form)).toEqual(['ui-verify-pack/manifest.yml', 'ui-verify-pack/steps/insight.yml'])
    expect(form.get('prefix')).toBe('ui-verify-pack')
  })

  it('sends a loose file under its own name and no prefix at all', () => {
    const form = buildUploadForm([file('manifest.yml', '')])

    expect(names(form)).toEqual(['manifest.yml'])
    expect(form.has('prefix')).toBe(false)
  })
})
