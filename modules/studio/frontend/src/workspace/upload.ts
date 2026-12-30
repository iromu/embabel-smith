/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

// Every part is named `files` with its path relative to the picked folder — that path is what groups the files into specs.

/** The path a folder picker reports for a file; empty when the input was not a folder picker. */
export function relativePath(file: File): string {
  // `webkitRelativePath` is the only path the browser hands over, and it is empty on a plain file
  // input — the name is then all the backend gets, and it is enough for a single file.
  return file.webkitRelativePath || file.name
}

/** The picked folder's own name: the segment every relative path starts with, if any has one. */
export function folderPrefix(files: File[]): string {
  const path = files.map((f) => f.webkitRelativePath).find((p) => !!p) ?? ''
  const at = path.indexOf('/')
  return at > 0 ? path.slice(0, at) : ''
}

/** The body `POST /api/store/agent-specs/upload` expects for a folder picked on the local computer. */
export function buildUploadForm(files: File[]): FormData {
  const form = new FormData()
  for (const file of files) form.append('files', file, relativePath(file))
  const prefix = folderPrefix(files)
  if (prefix) form.append('prefix', prefix)
  return form
}
