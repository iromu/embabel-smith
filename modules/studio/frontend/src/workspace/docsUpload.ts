/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

// Every part is named `files` with its path relative to the picked folder, so a nested document
// keeps its place inside the upload and the backend keys it by that path.

import { relativePath } from './upload'

/** The body `POST /api/docs/upload` expects for files picked on the local computer. */
export function buildDocsUploadForm(files: File[]): FormData {
  const form = new FormData()
  for (const file of files) form.append('files', file, relativePath(file))
  return form
}
