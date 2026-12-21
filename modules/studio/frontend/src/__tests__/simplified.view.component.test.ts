// SPDX-FileCopyrightText: Copyright (c) 2026 Ivan Rodriguez. All rights reserved.
// SPDX-License-Identifier: Apache-2.0
import { mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { QSelect, Quasar } from 'quasar'
import { nextTick } from 'vue'

import SimplifiedPanel from '../components/SimplifiedPanel.vue'
import { nodes, plannerValue, setPlanner, state } from '../composables/useWorkspace'
import type { Artifact, Run, TranscriptLine } from '../workspace/model'

vi.stubGlobal(
  'ResizeObserver',
  class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  },
)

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
  nodes.value.splice(0, nodes.value.length)
  state.request = ''
  state.agent = ''
  state.planner = 'GOAP'
  showRun()
})

describe('simplified panel renders the store it is given', () => {
  it('renders transcript lines with the shared .transcript/.tline classes', () => {
    showRun(
      aRun({
        id: 'r1',
        transcript: [
          { kind: 'plan', text: 'planned 2 steps', detail: 'locate → patch' } as TranscriptLine,
          { kind: 'tool', text: 'read_file', ms: 41 } as TranscriptLine,
          { kind: 'verdict', text: 'goal not reached' } as TranscriptLine,
        ],
      }),
    )
    const block = mountPanel().find('.transcript')

    expect(block.classes()).toContain('transcript')
    const lines = block.findAll('.tline')
    expect(lines).toHaveLength(3)
    expect(lines[0].classes()).toContain('tline--plan')
    expect(lines[1].classes()).toContain('tline--tool')
    expect(lines[2].classes()).toContain('tline--verdict')
    // The failure verdict must be distinguishable by styling, not only by its words.
    expect(lines[2].attributes('data-fail')).toBe('1')
    expect(lines[1].find('.tline__ms').text()).toBe('41 ms')
  })

  it('renders artifacts with the shared .art/.art__k/.art__l classes', () => {
    showRun(
      aRun({
        id: 'r1',
        artifacts: [{ name: 'map', typeName: 'RepoMap', summary: '31 files', lines: ['src/a.ts', 'src/b.ts'] } as Artifact],
      }),
    )
    const arts = mountPanel().find('.arts')

    expect(arts.classes()).toContain('arts')
    const art = arts.find('.art')
    expect(art.classes()).toContain('art')
    expect(art.find('.art__k').text()).toBe('RepoMap')
    expect(art.findAll('.art__l > *')).toHaveLength(2)
  })

  it('carries fail styling on a failed previous run', () => {
    showRun(
      aRun({ id: 'r1', tokens: 900, cost: 0.012 }),
      aRun({
        id: 'r2',
        at: new Date('2026-12-02T11:30:00Z'),
        verdict: 'fail',
        steps: ['locate', 'patch'],
        ms: 2400,
        tokens: 1500,
        cost: 0.024,
      }),
    )
    const rows = mountPanel().findAll('.runrow')

    expect(rows).toHaveLength(2)
    expect(rows[0].attributes('data-verdict')).toBe('pass')
    expect(rows[1].attributes('data-verdict')).toBe('fail')
    expect(rows[1].find('.runrow__v').exists()).toBe(true)
    expect(rows[1].find('.runrow__m').text()).toContain('$0.024')
  })
})

describe('simplified panel states an absence in words', () => {
  it('names each empty state instead of leaving a blank block', () => {
    const wrapper = mountPanel()
    const words = wrapper.text()

    expect(words).toContain('No run yet.')
    expect(words).toContain('Nothing emitted yet.')
    expect(wrapper.find('.arts').exists()).toBe(false)
  })

  it('prints neither a zero nor a NaN where cost and tokens are unknown', () => {
    showRun(aRun({ id: 'r1' }))
    const bar = mountPanel().find('.runbar').text()

    expect(bar).not.toMatch(/\$0\.000/)
    expect(bar).not.toMatch(/\b0 tok\b/)
    expect(bar).not.toMatch(/NaN|undefined/)
  })
})

describe('simplified panel drives the workspace through the store', () => {
  it('writes what was typed into the shared request', async () => {
    const wrapper = mountPanel()

    await wrapper.find('textarea').setValue('add a flag')
    await nextTick()

    expect(state.request).toBe('add a flag')
  })

  it('emits run from the Run button, and refuses while busy', async () => {
    const wrapper = mountPanel()
    const button = wrapper.find('button.cbtn--go')
    expect(button.attributes('disabled')).toBeUndefined()
    await button.trigger('click')
    expect(wrapper.emitted('run')).toHaveLength(1)

    state.running = true
    const busy = mountPanel()
    expect(busy.find('button.cbtn--go').attributes('disabled')).toBeDefined()
    await busy.find('button.cbtn--go').trigger('click')
    expect(busy.emitted('run')).toBeUndefined()
    state.running = false
  })
})

describe('simplified panel planner mirrors the selected agent', () => {
  function agentWithPlanner(planner: string): void {
    nodes.value.push({
      id: 'agent:survey',
      type: 'embabel-smith',
      position: { x: 0, y: 0 },
      data: {
        kind: 'agent',
        title: 'survey',
        desc: '',
        meta: [],
        in: [],
        out: [],
        fields: [{ key: 'planner', label: 'planner', kind: 'select', options: ['GOAP', 'UTILITY', 'HYBRID', 'SUPERVISOR'], value: planner }],
        state: 'idle',
        prog: 0,
        chips: planner ? [planner] : ['agent'],
      },
    })
    state.agent = 'survey'
  }

  function plannerSelect(wrapper: ReturnType<typeof mountPanel>) {
    return wrapper.findAllComponents(QSelect).find((s) => s.props('label') === 'planner')
  }

  it('shows the agent declared planner, not the workspace default', () => {
    agentWithPlanner('UTILITY')
    state.planner = 'GOAP'
    const wrapper = mountPanel()

    expect(plannerSelect(wrapper)?.props('modelValue')).toBe('UTILITY')
  })

  it('writes a chosen planner back to the node field, its badge and the workspace', async () => {
    agentWithPlanner('UTILITY')
    state.planner = 'GOAP'
    const wrapper = mountPanel()

    plannerSelect(wrapper)?.vm.$emit('update:modelValue', 'HYBRID')
    await nextTick()

    expect(nodes.value[0].data.fields.find((f) => f.key === 'planner')?.value).toBe('HYBRID')
    expect(nodes.value[0].data.chips).toEqual(['HYBRID'])
    expect(state.planner).toBe('HYBRID')
  })

  it('falls back to the workspace planner when no agent node is loaded', () => {
    expect(plannerValue()).toBe('GOAP')
    setPlanner('UTILITY')
    expect(state.planner).toBe('UTILITY')
    expect(plannerValue()).toBe('UTILITY')
  })
})
