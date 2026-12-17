/*
 * SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * The board under jsdom: the active count reads off the running runs of a mixed-status
 * listing.
 */

import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import RunBoard from '../components/RunBoard.vue'
import type { RunBoard as RunBoardModel } from '../api/types'

describe('RunBoard', () => {
  it('counts the running runs of a mixed-status listing as active', () => {
    const board: RunBoardModel = {
      runtime: 'rt-1',
      pulled: true,
      asOf: null,
      runs: [
        { runId: 'run-1', goal: 'briefDone', status: 'RUNNING', startedAt: null, refusalReason: null },
        { runId: 'run-2', goal: 'explainDone', status: 'RUNNING', startedAt: null, refusalReason: null },
        { runId: 'run-3', goal: 'cliDone', status: 'COMPLETED', startedAt: null, refusalReason: null },
        { runId: 'run-4', goal: 'sumDone', status: 'REFUSED', startedAt: null, refusalReason: 'blocked' },
      ],
    }
    const wrapper = mount(RunBoard, { props: { board, selectedRun: null } })

    expect(wrapper.find('[data-test="board-active"]').text()).toBe('2 active')
  })
})
