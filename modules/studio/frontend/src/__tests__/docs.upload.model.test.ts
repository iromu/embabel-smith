// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0

import { describe, expect, it } from 'vitest'

import { buildDocsUploadForm } from '../workspace/docsUpload'

function file(path: string, relative: string | null = path): File {
  const f = new File(['x'], path.split('/').pop() as string, { type: 'text/markdown' })
  Object.defineProperty(f, 'webkitRelativePath', { value: relative ?? '', configurable: true })
  return f
}

const names = (form: FormData): string[] => [...(form.getAll('files') as File[])].map((f) => f.name)

describe('the docs upload body a pick becomes', () => {
  it('names every part by its path inside the picked folder', () => {
    const form = buildDocsUploadForm([file('process/overview.md'), file('process/steps/intake.txt')])

    // The relative path is what keys the document inside the upload, so it must survive as the
    // filename — a part named `overview.md` would lose its place in the tree.
    expect(names(form)).toEqual(['process/overview.md', 'process/steps/intake.txt'])
  })

  it('sends a loose file under its own name', () => {
    const form = buildDocsUploadForm([file('notes.txt', '')])

    expect(names(form)).toEqual(['notes.txt'])
  })
})
