// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { Quasar } from 'quasar'

import SimplifiedPanel from '../components/SimplifiedPanel.vue'
import { platformModel, prices } from '../composables/useStudioData'
import { state } from '../composables/useWorkspace'
import type { Run } from '../workspace/model'

vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

/**
 * No backend DTO carries a token or cost figure — RunResponse, SimulateResponse and TraceInfo report
 * steps, status and duration only (src/api/types.ts), and useStudioData omits both fields when it maps
 * them into a Run. So a run that supplies neither must show neither: a rendered `0 tok` or `$NaN`
 * would be read as a measured free run, which is the one claim this panel has no evidence to make.
 */
function aRun(overrides: Partial<Run> & { id: string }): Run {
  return {
    at: new Date('2026-12-02T10:00:00Z'),
    agent: 'coding-agent/change',
    request: 'add a flag',
    verdict: 'pass',
    ms: 1200,
    steps: ['locate'],
    artifacts: [],
    transcript: [],
    ...overrides,
  } as Run
}

function showRun(...runs: Run[]): void {
  state.running = false
  state.activeRun = null
  state.runs.splice(0, state.runs.length, ...runs)
}

function mountPanel() {
  return mount(SimplifiedPanel, { global: { plugins: [Quasar] } })
}

beforeEach(() => {
  showRun()
  // The price map and the attributed model are module singletons the panel reads directly, so each
  // case states them rather than inheriting whatever an earlier case configured.
  prices.value = {}
  platformModel.value = null
  state.budget = 0.5
})

describe('simplified panel unreported metrics', () => {
  it('omits token and cost from the run bar when the run carries neither', () => {
    showRun(aRun({ id: 'r1' }))
    const bar = mountPanel().find('.runbar')

    expect(bar.exists()).toBe(true)
    expect(bar.text()).not.toMatch(/tok/)
    expect(bar.text()).not.toMatch(/\$/)
    expect(bar.text()).not.toMatch(/NaN|undefined/)
  })

  it('omits them from a previous-runs row too, keeping the duration it does know', () => {
    showRun(aRun({ id: 'r1' }))
    const meta = mountPanel().find('.runrow__m').text()

    expect(meta).toContain('1.2s')
    expect(meta).not.toMatch(/tok|\$|NaN|undefined/)
  })

  it('shows both once a run really has the figures', () => {
    showRun(aRun({ id: 'r1', tokens: 4200, cost: 0.0312 }))
    const bar = mountPanel().find('.runbar').text()

    expect(bar).toContain('4,200 tok')
    expect(bar).toContain('$0.031')
  })

  it('prints the same money in the previous-runs row as in the bar — one formatter, two sites', () => {
    showRun(aRun({ id: 'r1', cost: 0.0312 }))
    const wrapper = mountPanel()

    expect(wrapper.find('.runbar').text()).toContain('$0.031')
    // The runMeta call site is pinned by the same figure. Were it to grow its own formatter again, the
    // same cost would read two ways on one screen — `$0.03`, or a sigil-less 0.031 beside the bar's
    // `$0.031`.
    expect(wrapper.find('.runrow__m').text()).toContain('$0.031')
  })
})

describe('the cost-per-step hint under the budget slider', () => {
  /**
   * The panel used to print a hardcoded $0.012 and a step count derived from it — a figure no backend
   * DTO, and no user setting, stood behind. It now comes from the configured price of the model runs
   * are attributed to, which means the line has three honest states and one forbidden one: nothing at
   * all when nothing is priced, the configured figure when it is, and never the old constant.
   */
  it('is absent entirely when the attributed model has no price', () => {
    platformModel.value = 'gpt-4o'
    prices.value = { 'other-model': 0.01 }
    const text = mountPanel().text()

    expect(text).not.toContain('cost per step')
    // The forbidden state is the fabrication itself, and a $0.000 would be its cousin.
    expect(text).not.toContain('0.012')
    expect(text).not.toContain('$0.000')
  })

  it('is absent when no default model is even known', () => {
    platformModel.value = null
    prices.value = { 'gpt-4o': 0.004 }

    expect(mountPanel().text()).not.toContain('cost per step')
  })

  it('shows the configured price and the steps the budget buys at it', () => {
    platformModel.value = 'gpt-4o'
    prices.value = { 'gpt-4o': 0.004 }
    state.budget = 0.5

    const text = mountPanel().text()
    // 0.5 / 0.004 = 125 steps — derived, and the same money format as every other figure.
    expect(text).toContain('$0.004')
    expect(text).toContain('125 steps')
    expect(text).not.toContain('0.012')
  })

  it('prices a free model at zero without claiming an infinite number of steps', () => {
    platformModel.value = 'gpt-4o'
    prices.value = { 'gpt-4o': 0 }

    const text = mountPanel().text()
    expect(text).toContain('cost per step')
    expect(text).toContain('$0.000')
    expect(text).not.toContain('Infinity')
    expect(text).not.toMatch(/\d+ steps/)
  })
})

describe('the run bar while a run is in flight', () => {
  /**
   * Nothing in the studio writes a token or cost figure into `state.progress` — no endpoint streams a
   * mid-run number — so both slots still hold their 0 initialisers for the whole run. An unguarded bar
   * therefore prints `0 tok · $0.000` for every run in flight: a measured free run that was never
   * measured, on a priced model no less than an unpriced one.
   */
  it('shows neither tokens nor money, because nothing has reported either yet', () => {
    showRun(aRun({ id: 'r1', cost: 0.156, steps: ['a', 'b', 'c'] }))
    state.running = true
    state.progress = { pct: 0, node: 'running', step: 0, total: 0, tokens: 0, cost: 0 }

    const bar = mountPanel().find('.runbar')
    expect(bar.text()).toContain('running')
    expect(bar.text()).not.toMatch(/tok/)
    expect(bar.text()).not.toMatch(/\$/)
  })

  it('keeps the step counter it does have while the unmeasured figures stay out', () => {
    showRun()
    state.running = true
    state.progress = { pct: 0, node: 'patching', step: 3, total: 9, tokens: 0, cost: 0 }

    const bar = mountPanel().find('.runbar').text()
    expect(bar).toContain('step 3/9')
    expect(bar).not.toMatch(/tok/)
    expect(bar).not.toMatch(/\$/)
  })
})
