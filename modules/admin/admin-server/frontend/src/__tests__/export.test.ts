/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The runs export: the filtered rows as CSV — the header, one row per run, absent values
 * empty, and a cell carrying a comma or a quote quoted with its quotes doubled.
 */

import { describe, expect, it } from 'vitest'

import { runsToCsv } from '../export'
import { fleetRun } from './fixtures'

describe('runsToCsv', () => {
  it('heads the document with the column names', () => {
    expect(runsToCsv([])).toBe('runtime,runId,goal,status,startedAt,refusalReason')
  })

  it('writes one row per run', () => {
    const csv = runsToCsv([
      fleetRun({
        runtime: 'rt-1',
        runId: 'run-1',
        goal: 'briefDone',
        status: 'RUNNING',
        startedAt: '2026-12-21T10:00:00Z',
      }),
    ])

    const lines = csv.split('\n')
    expect(lines).toHaveLength(2)
    expect(lines[1]).toBe('rt-1,run-1,briefDone,RUNNING,2026-12-21T10:00:00Z,')
  })

  it('quotes a cell carrying a comma and doubles its quotes', () => {
    const csv = runsToCsv([fleetRun({ goal: 'brief, done', refusalReason: 'say "no"' })])

    expect(csv).toContain('"brief, done"')
    expect(csv).toContain('"say ""no"""')
  })

  it('leaves absent values empty', () => {
    const csv = runsToCsv([fleetRun({ goal: null, startedAt: null, refusalReason: null })])

    expect(csv.split('\n')[1]).toBe('rt-1,run-1,,RUNNING,,')
  })
})
