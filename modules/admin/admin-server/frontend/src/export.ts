/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

// The runs table's export: the filtered rows as CSV, the shape an operator's spreadsheet
// reads. A cell carrying a comma, a quote or a newline is quoted, its quotes doubled.

import type { FleetRun } from './api/types'

const HEADER = ['runtime', 'runId', 'goal', 'status', 'startedAt', 'refusalReason']

export function runsToCsv(runs: FleetRun[]): string {
  const rows = runs.map((run) =>
    [run.runtime, run.runId, run.goal, run.status, run.startedAt, run.refusalReason].map(cell).join(','),
  )
  return [HEADER.join(','), ...rows].join('\n')
}

function cell(value: string | null): string {
  const text = value ?? ''
  return /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text
}
